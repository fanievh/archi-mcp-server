package net.vheerden.archi.mcp.model;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.Collection;

import net.vheerden.archi.mcp.response.ErrorCode;

/**
 * Decides which file an agent's save may write, before anything is written.
 *
 * <p>A model that has never been saved goes only into the models folder a person chose in the preferences,
 * under a relative name, and never over anything that is already there. A model that has a file is saved to that
 * file. When the server can be reached from other machines, that file must be in the models folder too.</p>
 *
 * <p><strong>Every check follows links to where a write would land.</strong> A linked folder, a link as the file
 * itself (a broken one included, which a plain existence check reports as free), a linked {@code .bak} and a
 * linked {@code images/} folder each lead a write out of the folder although the path spells one inside it.</p>
 *
 * <p>Archi creates missing folders when it saves, so a missing one is refused here. Free of SWT and EMF.</p>
 */
final class ModelFilePath {

    /** The label of the setting that names the folder, as the preference page and every refusal spell it. */
    static final String FOLDER_SETTING = "Models folder";

    static final String EXTENSION = ".archimate";

    private static final String WHERE = "Archi's preferences for the MCP Server";

    private ModelFilePath() {
    }

    /**
     * The file a model that has never been saved is to be written to.
     *
     * @param requested the caller's name for it, relative to the models folder
     * @param folder    the models folder as set in the preferences; blank when none is
     * @throws ModelAccessException if that file may not be written
     */
    static Path forNewModel(String requested, String folder) {
        Path root = modelsFolder(folder, "A model that has never been saved can be saved only into the folder a "
                + "person chooses with the '" + FOLDER_SETTING + "' setting");
        if (requested == null || requested.isBlank()) {
            throw invalid("This model has never been saved, so the save needs a file name.",
                    "Pass file with a name such as my-model" + EXTENSION + ".");
        }
        String shown = CallerText.quoted(requested);
        if (!CallerText.loggedMessage(requested).equals(requested)) {
            throw invalid("The file name " + shown + " holds a control or invisible character.",
                    "Use visible characters only.");
        }
        Path name;
        try {
            name = Path.of(requested);
        } catch (InvalidPathException e) {
            throw invalid(shown + " is not a valid file name on this machine.", relativeNameRemedy());
        }
        if (name.isAbsolute() || name.getRoot() != null) {
            throw invalid("The file name " + shown + " is not relative to the models folder.", relativeNameRemedy());
        }
        for (Path part : name) {
            if ("..".equals(part.toString())) {
                throw invalid("The file name " + shown + " steps out of a folder with '..'.", relativeNameRemedy());
            }
        }
        String last = name.getFileName().toString();
        if (!last.endsWith(EXTENSION) || last.length() == EXTENSION.length()) {
            throw invalid("The file name " + shown + " does not end in " + EXTENSION + ", or has nothing before it.",
                    relativeNameRemedy());
        }
        Path parent = realFolder(root.resolve(name).getParent());
        if (parent == null) {
            throw invalid("The folder in " + shown + " does not exist in the models folder. The server does not "
                    + "create folders.", "Leave the folder out, or create the folder first.");
        }
        if (!parent.startsWith(root)) {
            throw invalid("The file name " + shown + " leads outside the models folder through a link.",
                    relativeNameRemedy());
        }
        Path target = parent.resolve(last);
        // Not following links: a broken link is reported as absent otherwise, and a write goes through it.
        if (Files.exists(target, LinkOption.NOFOLLOW_LINKS)) {
            throw invalid("The file " + target + " already exists, and a first save never replaces a file.",
                    "Choose another file name.");
        }
        requireImagesInside(target, root);
        return target;
    }

    /**
     * The file a model that has one is to be written to: that file, as Archi spells it.
     *
     * @param current       the model's file
     * @param requested     the caller's name, which must be absent: this is not a "save as"
     * @param folder        the models folder as set in the preferences; blank when none is
     * @param refuseOutside whether the file must be in the models folder, as it must when the server can be
     *                      reached from other machines
     * @throws ModelAccessException if that file may not be written
     */
    static Path forExistingFile(Path current, String requested, String folder, boolean refuseOutside) {
        Path file = current.toAbsolutePath();
        if (requested != null) {
            throw invalid("This model already has a file, " + file + ", and a save writes only to that file.",
                    "Leave file out to save to it.");
        }
        Path parent = realFolder(file.getParent());
        if (parent == null) {
            throw failed("The folder of the model's file " + file + " no longer exists.",
                    "Save the model in Archi itself, to another file.");
        }
        Path real = parent.resolve(file.getFileName());
        if (Files.exists(file, LinkOption.NOFOLLOW_LINKS)) {
            real = realPath(file);
            if (real == null) {
                throw failed("The model's file " + file + " is a broken link.",
                        "Save the model in Archi itself, to another file.");
            }
            if (!Files.isRegularFile(real)) {
                throw failed("The model's file " + file + " is not a regular file.",
                        "Save the model in Archi itself, to another file.");
            }
            if (!Files.isWritable(real)) {
                throw failed("The model's file " + file + " is read-only.",
                        "The person using Archi decides whether to make it writable.");
            }
        }
        if (refuseOutside) {
            Path root = modelsFolder(folder, "This server can be reached from other machines, so it saves only "
                    + "models whose file is in the folder a person chooses with the '" + FOLDER_SETTING + "' setting");
            if (!real.startsWith(root) || !parent.startsWith(root)) {
                throw failed("The model's file " + file + " is outside the models folder, and this server can be "
                        + "reached from other machines, so it saves only files in that folder.",
                        "The person using Archi can save the model there, or move its file into the models folder and open it again.");
            }
            // Archi can write a copy of the old file beside the path it was given, following a link there.
            Path backup = file.resolveSibling(file.getFileName() + ".bak");
            if (Files.exists(backup, LinkOption.NOFOLLOW_LINKS) && !isInside(backup, root)) {
                throw failed("The backup file " + backup + " leads outside the models folder through a link.",
                        "The person using Archi decides whether to remove that link.");
            }
            requireImagesInside(file, root);
        }
        return file;
    }

    /** Whether Archi keeps this file's images in a folder beside it: its own rule, a {@code .git} folder there. */
    static boolean keepsImagesInFolder(Path file) {
        return Files.isDirectory(file.resolveSibling(".git"));
    }

    static Path imagesFolder(Path file) {
        return file.resolveSibling("images");
    }

    /**
     * Refuses a save that would write one of {@code toWrite}, image paths taken from the model's content,
     * anywhere but directly into the images folder.
     */
    static void requireImageTargetsInFolder(Path file, Collection<String> toWrite) {
        Path images = imagesFolder(file);
        for (String imagePath : toWrite) {
            boolean direct;
            try {
                Path image = file.resolveSibling(imagePath);
                direct = images.equals(image.getParent()) && image.equals(image.normalize())
                        && !Files.isSymbolicLink(image);
            } catch (InvalidPathException e) {
                direct = false;
            }
            if (!direct) {
                throw failed("The model holds an image whose path leads outside its images folder: "
                        + CallerText.quoted(imagePath) + ".", "Check the model's images in Archi.");
            }
        }
    }

    /** Whether both paths name one file, whether or not it exists yet. */
    static boolean sameFile(Path a, Path b) {
        try {
            if (Files.exists(a) && Files.exists(b)) {
                return Files.isSameFile(a, b);
            }
        } catch (IOException e) {
            // Fall through to the spelling: two paths that cannot be compared are the same only if spelled so.
        }
        return a.toAbsolutePath().normalize().toString()
                .equalsIgnoreCase(b.toAbsolutePath().normalize().toString());
    }

    /** The real path, or null when nothing is there or a link on the way is broken. */
    static Path realPath(Path path) {
        try {
            return path.toRealPath();
        } catch (IOException e) {
            return null;
        }
    }

    private static Path modelsFolder(String folder, String why) {
        if (folder == null || folder.isBlank()) {
            throw failed(why + ", and none is set.", "The person using Archi can set '" + FOLDER_SETTING + "' in " + WHERE
                    + ", or save the model in Archi itself.");
        }
        Path root = null;
        try {
            Path set = Path.of(folder.strip());
            root = set.isAbsolute() ? realFolder(set) : null;
        } catch (InvalidPathException e) {
            // Answered below like any other folder that cannot be used.
        }
        if (root == null) {
            throw failed("The '" + FOLDER_SETTING + "' setting does not name an existing folder by its full path.",
                    "The person using Archi can correct it in " + WHERE + ".");
        }
        return root;
    }

    private static void requireImagesInside(Path file, Path root) {
        Path images = imagesFolder(file);
        if (keepsImagesInFolder(file) && Files.exists(images, LinkOption.NOFOLLOW_LINKS) && !isInside(images, root)) {
            throw failed("The images folder " + images + " leads outside the models folder through a link.",
                    "The person using Archi decides whether to remove that link.");
        }
    }

    private static boolean isInside(Path path, Path root) {
        Path real = realPath(path);
        return real != null && real.startsWith(root);
    }

    private static Path realFolder(Path folder) {
        Path real = folder == null ? null : realPath(folder);
        return real != null && Files.isDirectory(real) ? real : null;
    }

    private static String relativeNameRemedy() {
        return "Pass a name relative to the models folder, such as my-model" + EXTENSION + ".";
    }

    /** A refusal the caller can answer by changing the call. */
    private static ModelAccessException invalid(String reason, String remedy) {
        return new ModelAccessException(reason + " Nothing was written.", ErrorCode.INVALID_PARAMETER, null, remedy,
                null);
    }

    /** A refusal whose remedy lies with a person, not in the call. */
    private static ModelAccessException failed(String reason, String remedy) {
        return new ModelAccessException(reason + " Nothing was written.", ErrorCode.MUTATION_FAILED, null, remedy,
                null);
    }
}
