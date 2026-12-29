package net.vheerden.archi.mcp.model;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * The copies the server keeps of model files an agent's save replaces, and of image files it deletes.
 *
 * <p>A file is copied when the version on disk is not the one an agent saved last, so a person's version always
 * survives a run of agent saves, while a run of agent saves makes only one copy. That is decided by the content's
 * hash, kept beside the copies, so it holds across a restart of Archi. Each file has its own folder here, named
 * after its real path, and keeps its newest {@value #KEEP}. These copies are the server's own: Archi's
 * {@code .bak} is a different file and is not touched.</p>
 *
 * <p>A copy is written under a temporary name and then renamed, so a copy that failed part-way never looks like
 * one that can be used.</p>
 */
final class KeptCopies {

    /** How many versions of one file, and separately how many sets of its deleted images, are kept. */
    static final int KEEP = 3;

    private static final String LAST_AGENT_SAVE = "last-agent-save";
    private static final String EXTENSION = ModelFilePath.EXTENSION;
    private static final String TEMPORARY = ".part-";
    private static final Pattern COPY = Pattern.compile("(\\d{6,})_\\d{8}-\\d{6}(?:_.+)?");
    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss");
    private static final int NAME_LENGTH = 60;

    private final Supplier<Path> stateFolder;
    private final Supplier<LocalDateTime> clock;

    KeptCopies(Supplier<Path> stateFolder) {
        this(stateFolder, LocalDateTime::now);
    }

    KeptCopies(Supplier<Path> stateFolder, Supplier<LocalDateTime> clock) {
        this.stateFolder = stateFolder;
        this.clock = clock;
    }

    /**
     * Keeps a copy of {@code file}, which exists, unless an agent saved that very version. A newest copy that
     * already holds it is used again, so that repeated failing saves cannot push older versions out.
     *
     * @return the copy that holds the file's current version, or null when none was due
     */
    Path keepModel(Path file) throws IOException {
        String current = hash(file);
        Path folder = folderOf(file);
        if (current.equals(lastAgentSave(folder))) {
            return null;
        }
        Path models = Files.createDirectories(folder.resolve("models"));
        List<Path> kept = kept(models);
        if (!kept.isEmpty() && current.equals(hash(kept.get(kept.size() - 1)))) {
            return kept.get(kept.size() - 1);
        }
        Path temporary = temporary(models);
        try {
            Files.copy(file, temporary, StandardCopyOption.COPY_ATTRIBUTES, StandardCopyOption.REPLACE_EXISTING);
            if (!current.equals(hash(temporary))) {
                throw new IOException("the copy differs from the file");
            }
            return rename(temporary, models, kept, "_" + safeName(file));
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    /**
     * Keeps a copy of {@code images}, the image files the save of {@code file} is about to delete.
     *
     * @return the folder that holds them, or null when there are none
     */
    Path keepImages(Path file, Collection<Path> images) throws IOException {
        if (images.isEmpty()) {
            return null;
        }
        Path sets = Files.createDirectories(folderOf(file).resolve("images"));
        List<Path> kept = kept(sets);
        if (!kept.isEmpty() && holds(kept.get(kept.size() - 1), images)) {
            return kept.get(kept.size() - 1);
        }
        Path temporary = temporary(sets);
        try {
            Files.createDirectory(temporary);
            for (Path image : images) {
                Files.copy(image, temporary.resolve(image.getFileName()), StandardCopyOption.COPY_ATTRIBUTES);
            }
            if (!holds(temporary, images)) {
                throw new IOException("the copied images differ from the files");
            }
            return rename(temporary, sets, kept, "");
        } finally {
            deleteTree(temporary);
        }
    }

    /** A copy of {@code file} to put back if the save fails, for when no kept copy holds that version. */
    Path snapshot(Path file) throws IOException {
        Path folder = Files.createDirectories(folderOf(file));
        // Named apart from a half-written copy: it outlives the call when the file cannot be put back.
        Path snapshot = folder.resolve("before-failed-save-" + java.util.UUID.randomUUID() + EXTENSION);
        try {
            return Files.copy(file, snapshot, StandardCopyOption.COPY_ATTRIBUTES, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException | RuntimeException e) {
            Files.deleteIfExists(snapshot);
            throw e;
        }
    }

    /**
     * Writes {@code snapshot} back into {@code file}, in place so a link and the file's own permissions stay,
     * and checks that it arrived. A file that still holds it is not touched.
     */
    static void restore(Path snapshot, Path file) throws IOException {
        String wanted = hash(snapshot);
        if (Files.exists(file) && wanted.equals(hash(file))) {
            return;
        }
        try (OutputStream out = Files.newOutputStream(file)) {
            Files.copy(snapshot, out);
        }
        if (!wanted.equals(hash(file))) {
            throw new IOException("the file differs from its snapshot after it was written back");
        }
    }

    /** Records that an agent wrote the version of {@code file} now on disk, then drops all but the newest copies. */
    void savedByAgent(Path file) throws IOException {
        Path folder = Files.createDirectories(folderOf(file));
        Path temporary = temporary(folder);
        try {
            Files.writeString(temporary, hash(file), StandardCharsets.US_ASCII);
            Files.move(temporary, folder.resolve(LAST_AGENT_SAVE), StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(temporary);
        }
        for (String kind : List.of("models", "images")) {
            List<Path> kept = kept(folder.resolve(kind));
            for (Path old : kept.subList(0, Math.max(0, kept.size() - KEEP))) {
                deleteTree(old);
            }
        }
    }

    // ---- the folder of one file -------------------------------------------------------------------------

    private Path folderOf(Path file) throws IOException {
        Path state = stateFolder.get();
        if (state == null) {
            throw new IOException("there is no folder to keep copies in");
        }
        // A model whose file was deleted on disk still has images here to keep.
        Path real = Files.exists(file) ? file.toRealPath()
                : file.toAbsolutePath().getParent().toRealPath().resolve(file.getFileName());
        return state.resolve("kept-copies").resolve(safeName(real) + "-"
                + HexFormat.of().formatHex(sha256().digest(real.toString().getBytes(StandardCharsets.UTF_8)), 0, 8));
    }

    private static String lastAgentSave(Path folder) {
        try {
            return Files.readString(folder.resolve(LAST_AGENT_SAVE), StandardCharsets.US_ASCII).strip();
        } catch (IOException e) {
            return null; // none recorded, or unreadable: a copy is then due
        }
    }

    /** The finished copies in {@code folder}, oldest first. The rising number orders them, not the clock. */
    private static List<Path> kept(Path folder) throws IOException {
        if (!Files.isDirectory(folder)) {
            return List.of();
        }
        try (Stream<Path> entries = Files.list(folder)) {
            return entries.filter(entry -> number(entry) >= 0)
                    .sorted(Comparator.comparingLong(KeptCopies::number)).toList();
        }
    }

    private static long number(Path copy) {
        Matcher name = COPY.matcher(copy.getFileName().toString());
        return name.matches() ? Long.parseLong(name.group(1)) : -1L;
    }

    private Path rename(Path temporary, Path folder, List<Path> kept, String suffix) throws IOException {
        long next = kept.isEmpty() ? 1L : number(kept.get(kept.size() - 1)) + 1L;
        Path copy = folder.resolve(String.format(java.util.Locale.ROOT, "%06d_%s%s", next, STAMP.format(clock.get()),
                suffix));
        if (Files.exists(copy)) {
            throw new FileAlreadyExistsException(copy.toString());
        }
        return Files.move(temporary, copy);
    }

    private static Path temporary(Path folder) {
        return folder.resolve(TEMPORARY + java.util.UUID.randomUUID());
    }

    /** The file's name with anything but letters, digits, dots and dashes replaced, and cut to a safe length. */
    private static String safeName(Path file) {
        String name = file.getFileName().toString().replaceAll("[^A-Za-z0-9.-]", "_");
        return name.length() <= NAME_LENGTH ? name : name.substring(name.length() - NAME_LENGTH);
    }

    private static boolean holds(Path set, Collection<Path> images) throws IOException {
        try (Stream<Path> entries = Files.list(set)) {
            if (entries.count() != images.size()) {
                return false;
            }
        }
        for (Path image : images) {
            Path copy = set.resolve(image.getFileName());
            if (!Files.isRegularFile(copy) || Files.mismatch(copy, image) != -1L) {
                return false;
            }
        }
        return true;
    }

    private static void deleteTree(Path path) throws IOException {
        if (!Files.exists(path, java.nio.file.LinkOption.NOFOLLOW_LINKS)) {
            return;
        }
        List<Path> all = new ArrayList<>();
        try (Stream<Path> walk = Files.walk(path)) {
            walk.forEach(all::add);
        }
        for (int i = all.size() - 1; i >= 0; i--) {
            Files.delete(all.get(i));
        }
    }

    static String hash(Path file) throws IOException {
        MessageDigest digest = sha256();
        try (InputStream in = new DigestInputStream(Files.newInputStream(file), digest)) {
            in.transferTo(OutputStream.nullOutputStream());
        }
        return HexFormat.of().formatHex(digest.digest());
    }

    private static MessageDigest sha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e); // every Java platform has it
        }
    }
}
