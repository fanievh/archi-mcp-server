package net.vheerden.archi.mcp.model;

import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.stream.Stream;

import org.eclipse.emf.common.util.URI;
import org.eclipse.emf.ecore.resource.Resource;
import org.eclipse.gef.commands.CommandStack;
import org.eclipse.gef.commands.CommandStackEventListener;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.archimatetool.editor.model.IEditorModelManager;
import com.archimatetool.model.FolderType;
import com.archimatetool.model.IArchimateDiagramModel;
import com.archimatetool.model.IArchimateFactory;
import com.archimatetool.model.IArchimateModel;
import com.archimatetool.model.util.ArchimateResourceFactory;

import net.vheerden.archi.mcp.response.ErrorCode;
import net.vheerden.archi.mcp.response.dto.OpenModelDto;
import net.vheerden.archi.mcp.response.dto.SavedModelDto;

/**
 * Creates a model in Archi and saves a model to its file on an agent's behalf.
 *
 * <p>Neither is a change on a model's undo history, so neither goes through a command. An approved one runs from
 * its card as a {@link DirectAction}.</p>
 *
 * <p><strong>Who decides.</strong> A create follows approval mode, like any change. A save also asks a person
 * when approval mode is off, unless they turned the separate setting off, because it cannot be undone and it
 * writes every unsaved change in the model, a person's included. Until {@link #configure} is called, every save
 * asks and none may leave the models folder.</p>
 *
 * <p><strong>The write is Archi's own.</strong> Archi writes straight into the target, so a failure can leave
 * it cut short. One piece of work on the UI thread therefore makes every check, tries the model against an empty
 * stream, keeps the copies, calls Archi's save, and puts everything back if it failed. Nobody can save or edit in
 * between. Everything Archi's save would ask in a dialog is checked first and refused here.</p>
 */
public final class ModelFiles {

    private static final Logger logger = LoggerFactory.getLogger(ModelFiles.class);

    static final String CREATE = "create-model";
    static final String SAVE = "save-model";

    /** How many integrity problems a refusal lists, and how long each may be. */
    private static final int LISTED_PROBLEMS = 10;
    private static final int PROBLEM_LENGTH = 200;

    private final MutationDispatcher dispatcher;
    private volatile ArchiModels archi;
    private volatile Consumer<Runnable> uiThread = SwtUiThreadDispatcher::runOnUiThread;

    private volatile BooleanSupplier alwaysAsk = () -> true;
    private volatile Supplier<String> modelsFolder = () -> "";
    private volatile boolean refuseOutsideFolder = true;
    private volatile KeptCopies copies = new KeptCopies(() -> null);

    ModelFiles(MutationDispatcher dispatcher) {
        this.dispatcher = dispatcher;
    }

    /**
     * Sets what a person decides about saves. The two suppliers are read at every save and every approval, so a
     * change in the preferences takes effect at once.
     *
     * @param alwaysAsk           whether a save waits for approval even with approval mode off
     * @param modelsFolder        the folder new files may go into; blank when none is set
     * @param stateFolder         where the server keeps its copies of replaced files
     * @param refuseOutsideFolder whether a model whose file is outside that folder is refused, as it is when
     *                            other machines can reach the server
     */
    public void configure(BooleanSupplier alwaysAsk, Supplier<String> modelsFolder, Supplier<Path> stateFolder,
            boolean refuseOutsideFolder) {
        this.alwaysAsk = Objects.requireNonNull(alwaysAsk, "alwaysAsk must not be null");
        this.modelsFolder = Objects.requireNonNull(modelsFolder, "modelsFolder must not be null");
        this.copies = new KeptCopies(Objects.requireNonNull(stateFolder, "stateFolder must not be null"));
        this.refuseOutsideFolder = refuseOutsideFolder;
    }

    void setArchi(IEditorModelManager manager) {
        this.archi = ArchiModels.of(manager);
    }

    /** Replaces Archi, for tests. */
    void setArchi(ArchiModels archi) {
        this.archi = archi;
    }

    ArchiModels archi() {
        return archi;
    }

    /** Replaces how work reaches the UI thread, for tests that have none. */
    void setUiThread(Consumer<Runnable> uiThread) {
        this.uiThread = uiThread;
    }

    private <T> T onUiThread(Supplier<T> work) {
        List<T> result = new ArrayList<>(1);
        uiThread.accept(() -> result.add(work.get()));
        return result.get(0);
    }

    // ---- create -----------------------------------------------------------------------------------------------

    /**
     * Creates a model with Archi's default folders and one empty view, and opens it in Archi. It has no file.
     *
     * @return the open model, read back; or, when a person must approve it first, the proposal
     */
    public MutationResult<Object> create(String sessionId, String name) {
        if (name == null || name.isBlank()) {
            throw new ModelAccessException("A model needs a name that is not blank. Nothing was created.",
                    ErrorCode.INVALID_PARAMETER, null, "Pass name with the new model's name.", null);
        }
        InputValidation.reject(name, "name");
        refuseInBatch(sessionId, CREATE);
        if (!dispatcher.isApprovalRequired(sessionId)) {
            return new MutationResult<>(createNow(sessionId, name), null);
        }
        Map<String, Object> changes = new LinkedHashMap<>();
        changes.put("name", name);
        return propose(sessionId, PendingProposal.direct(CREATE, "Create model: " + CallerText.quoted(name),
                () -> createNow(sessionId, name), true, changes, null, changes, "The name is valid.", Instant.now(),
                "Opens a new, empty model in Archi, named " + CallerText.quoted(name)
                        + ". It has no file until it is saved. No open model changes."));
    }

    private Object createNow(String sessionId, String name) {
        return onUiThread(() -> {
            IArchimateModel model = IArchimateFactory.eINSTANCE.createArchimateModel();
            model.setName(name);
            model.setDefaults();
            IArchimateDiagramModel view = IArchimateFactory.eINSTANCE.createArchimateDiagramModel();
            view.setName("Default View");
            model.getFolder(FolderType.DIAGRAMS).getElements().add(view);
            Throwable failure = null;
            try {
                archi.register(model);
            } catch (Exception | LinkageError e) {
                failure = e;
            }
            for (OpenModelDto open : dispatcher.selection().listModels(sessionId)) {
                if (Objects.equals(open.id(), model.getId()) && isOpen(model)) {
                    if (failure != null) {
                        logger.warn("Model '{}' was opened, but something reacting to it failed",
                                CallerText.logged(name), failure);
                    }
                    return open;
                }
            }
            logger.error("Archi did not open the new model '{}'", CallerText.logged(name), failure);
            throw new ModelAccessException("Archi did not open the new model. Nothing was created.",
                    ErrorCode.MUTATION_FAILED, null, "Try again; Archi's log has the details.", null);
        });
    }

    // ---- save ------------------------------------------------------------------------------------------------

    /** Where a save would write, as it stood when it was checked. A card is approved only while this is unchanged. */
    private record Target(Path file, boolean exists, boolean firstSave) {
    }

    /**
     * Saves the model this call acts on to its file, or a model that has none to a new file in the models folder.
     *
     * @param file the new file's name relative to the models folder; null for a model that has a file
     * @return the model and its file, read back; or, when a person must approve the save first, the proposal
     */
    public MutationResult<Object> save(String sessionId, String file) {
        refuseInBatch(sessionId, SAVE);
        dispatcher.selection().requireUnambiguous(SAVE);
        IArchimateModel model = dispatcher.selection().modelForCall(null);
        if (model == null) {
            throw new NoModelLoadedException();
        }
        if (!dispatcher.isApprovalRequired(sessionId) && !alwaysAsk.getAsBoolean()) {
            return new MutationResult<>(onUiThread(() -> write(model, file, null)), null);
        }
        Target target = onUiThread(() -> check(model, file));
        long epoch = dispatcher.epochOf(model);
        String name = CallerText.quoted(model.getName());
        String path = CallerText.loggedMessage(target.file().toString());
        Map<String, Object> changes = new LinkedHashMap<>();
        changes.put("file", target.file().toString());
        changes.put("fileExists", target.exists());
        changes.put("includes", "every unsaved change in the model, yours too");
        Map<String, Object> preview = new LinkedHashMap<>();
        preview.put("id", model.getId());
        preview.put("name", model.getName());
        preview.putAll(changes);
        PendingProposal card = PendingProposal.direct(SAVE, "Save to " + path + ", model " + name,
                () -> onUiThread(() -> write(requireStillOpen(epoch, name), file, target)), false, preview, null,
                changes, "Archi's integrity check passed.", Instant.now(),
                // The path comes first, so that no text from the model can push it out of sight.
                "Saves to " + path + ".\nThe model is " + name + ".\n"
                        + (target.exists() ? "The file exists and is replaced.\n"
                                : "The file does not exist yet and is created.\n")
                        + "The save includes every unsaved change in the model, yours too.\n"
                        + (ModelFilePath.keepsImagesInFolder(target.file()) ? "Images are kept in the images folder "
                                + "beside the file, and those no longer used are deleted after a copy is kept.\n" : "")
                        + "It cannot be undone.");
        return propose(sessionId, card.withModel(model.getId(), model.getName(), epoch, true));
    }

    private MutationResult<Object> propose(String sessionId, PendingProposal card) {
        String id = dispatcher.storeProposal(sessionId, card);
        return new MutationResult<>(card.entity(), null,
                new ProposalContext(id, card.description(), card.createdAt()));
    }

    private void refuseInBatch(String sessionId, String tool) {
        if (dispatcher.getMode(sessionId) == OperationalMode.BATCH) {
            throw new ModelAccessException("'" + tool + "' cannot be part of a batch, and this session has one open. "
                    + "Nothing was written.", ErrorCode.BATCH_ALREADY_ACTIVE, null,
                    "Commit or discard the batch with end-batch, then call " + tool + " again.", null);
        }
    }

    private boolean isOpen(IArchimateModel model) {
        return archi.open().stream().anyMatch(open -> open == model);
    }

    private IArchimateModel requireStillOpen(long epoch, String name) {
        IArchimateModel model = dispatcher.openInstance(epoch);
        if (model == null || !isOpen(model)) {
            throw refusal("The model " + name + " was closed in Archi after this save was proposed.",
                    "Reject this proposal. If the model is open again, ask the agent to save it again.");
        }
        return model;
    }

    /** Every check a save must pass. Writes nothing and opens no dialog. */
    private Target check(IArchimateModel model, String requested) {
        if (!isOpen(model)) { // closing it may have discarded the very changes a save would write
            throw refusal("The model " + CallerText.quoted(model.getName()) + " was closed in Archi before it could "
                    + "be saved.", "Open the model in Archi first if it is to be saved.");
        }
        File current = model.getFile();
        Path file = current == null ? ModelFilePath.forNewModel(requested, modelsFolder.get())
                : ModelFilePath.forExistingFile(current.toPath(), requested, modelsFolder.get(), refuseOutsideFolder);
        for (IArchimateModel other : archi.open()) {
            if (other != model && other.getFile() != null && ModelFilePath.sameFile(other.getFile().toPath(), file)) {
                throw refusal("Another open model, '" + CallerText.loggedMessage(String.valueOf(other.getName()))
                        + "', uses the file " + file + ".", "Choose another file, or close that model in Archi.");
            }
        }
        List<String> problems = archi.problems(model);
        if (!problems.isEmpty()) {
            throw refusal("Archi's integrity check found " + problems.size() + " problem(s) in the model: "
                    + listed(problems), "Correct them, then save again. A person can see them all with Archi's "
                    + "own save.");
        }
        if (ModelFilePath.keepsImagesInFolder(file)) {
            ModelFilePath.requireImageTargetsInFolder(file, imagesToWrite(model, file));
        }
        requireWritableContent(model);
        return new Target(file, Files.exists(file), current == null);
    }

    private static String listed(List<String> problems) {
        StringBuilder text = new StringBuilder();
        for (String problem : problems.subList(0, Math.min(LISTED_PROBLEMS, problems.size()))) {
            String line = CallerText.loggedMessage(problem.strip());
            text.append(text.isEmpty() ? "" : "; ")
                    .append(line.length() <= PROBLEM_LENGTH ? line : line.substring(0, PROBLEM_LENGTH) + "...");
        }
        if (problems.size() > LISTED_PROBLEMS) {
            text.append("; and ").append(problems.size() - LISTED_PROBLEMS).append(" more");
        }
        return text.append('.').toString();
    }

    /** Writes the model to nowhere, so that content Archi cannot write is found before the file is touched. */
    private static void requireWritableContent(IArchimateModel model) {
        Resource resource = model.eResource();
        boolean borrowed = resource == null;
        try {
            if (borrowed) {
                resource = ArchimateResourceFactory.createNewResource(new File("trial" + ModelFilePath.EXTENSION));
                resource.getContents().add(model);
            }
            resource.save(OutputStream.nullOutputStream(), null);
        } catch (IOException | RuntimeException e) {
            logger.warn("The model cannot be written", e);
            throw refusal("The model holds content that cannot be written to a file.",
                    "Archi's log names it. Correct it, then save again.");
        } finally {
            if (borrowed && resource != null) {
                resource.getContents().remove(model);
            }
        }
    }

    /**
     * The whole save. Runs on the UI thread, where a person's own save and edits run too, so nothing changes
     * between the checks and the write.
     *
     * @param expected the target the approved card describes, or null for a save nobody had to approve
     */
    private SavedModelDto write(IArchimateModel model, String requested, Target expected) {
        Target target = check(model, requested);
        if (expected != null && !expected.equals(target)) {
            throw refusal("This save was proposed to " + describe(expected) + ", but it would now go to "
                    + describe(target) + ".", "Reject this proposal and ask the agent to save again.");
        }
        Path file = target.file();
        Path keptCopy = null;
        Path keptImages = null;
        Path snapshot = null;
        List<Path> deleted = List.of();
        List<Path> written = List.of();
        boolean hadImagesFolder = Files.exists(ModelFilePath.imagesFolder(file), LinkOption.NOFOLLOW_LINKS);
        try {
            if (ModelFilePath.keepsImagesInFolder(file)) {
                deleted = imagesToDelete(model, file);
                written = imagesToWrite(model, file).stream().map(file::resolveSibling).toList();
            }
            keptImages = copies.keepImages(file, deleted);
            if (target.exists()) {
                keptCopy = copies.keepModel(file);
                snapshot = keptCopy != null ? keptCopy : copies.snapshot(file);
            }
        } catch (IOException | RuntimeException e) {
            logger.warn("The version a save would replace could not be copied: {}", logged(file), e);
            throw refusal("The current version of " + file + " or its images could not be copied first, so the save "
                    + "was not made.", "Check that Archi's workspace folder is writable and has space, then save again.");
        }
        boolean keepSnapshot = false;
        try {
            Before before = new Before(model);
            Throwable failure = saveInArchi(model, target);
            if (failure != null) {
                try {
                    putBack(file, snapshot, deleted, keptImages, written, hadImagesFolder);
                } catch (IOException | RuntimeException e) {
                    keepSnapshot = true;
                    failure.addSuppressed(e);
                    logger.error("A failed save of {} could not be put back", logged(file), failure);
                    throw new DirectAction.LeftTraces("Archi failed to save the model to " + file + ", and what was "
                            + "there before could not be put back completely."
                            + (snapshot == null ? "" : " The version before the save is kept at " + snapshot + ".")
                            + (keptImages == null ? "" : " Its deleted images are kept in " + keptImages + "."),
                            "Do not close the model: it is still open in Archi with its unsaved changes. Check the file on disk "
                                    + "before saving again.",
                            failure);
                } finally {
                    before.restore();
                }
                logger.warn("Archi failed to save the model to {}; what was there was put back", logged(file), failure);
                throw new ModelAccessException("Archi failed to save the model to " + file + ". The model file and its "
                        + "images are as they were before, and the model is still open with its unsaved changes.",
                        ErrorCode.MUTATION_FAILED, null, "Check that the disk has space and the file can be "
                                + "written, then save again. Archi's log has the details.", null);
            }
        } finally {
            if (snapshot != null && !snapshot.equals(keptCopy) && !keepSnapshot) {
                deleteQuietly(snapshot);
            }
        }
        try {
            copies.savedByAgent(file);
        } catch (IOException | RuntimeException e) {
            logger.warn("The save of {} succeeded, but its record could not be written", logged(file), e);
        }
        logger.info("Saved a model to {}; copy of the version it replaced: {}; copies of the images it deleted: {}",
                logged(file), logged(keptCopy), logged(keptImages));
        return readBack(model, keptCopy, keptImages);
    }

    /**
     * Runs Archi's save. It has succeeded once Archi marks the save on the model's undo history, which it does
     * after the last byte is written: what fails later is only something that reacts to the save.
     *
     * @return why the save failed, or null when the file is good
     */
    private Throwable saveInArchi(IArchimateModel model, Target target) {
        CommandStack stack = (CommandStack) model.getAdapter(CommandStack.class);
        boolean[] marked = new boolean[1];
        CommandStackEventListener listener = event -> marked[0] |= event.getDetail() == CommandStack.PRE_MARK_SAVE;
        if (stack != null) {
            stack.addCommandStackEventListener(listener);
        }
        try {
            if (target.firstSave()) {
                model.setFile(target.file().toFile());
            }
            return archi.save(model) || marked[0] ? null : new IOException("Archi reported that it did not save");
        } catch (Throwable e) { // anything at all may have left the file cut short
            if (marked[0]) {
                logger.warn("The save of {} succeeded, but something reacting to it failed", logged(target.file()), e);
                return null;
            }
            return e;
        } finally {
            if (stack != null) {
                stack.removeCommandStackEventListener(listener);
            }
        }
    }

    /** What Archi's save changes on the model itself before it has written anything. */
    private static final class Before {
        private final IArchimateModel model;
        private final File file;
        private final String version;
        private final Resource resource;
        private final URI uri;

        Before(IArchimateModel model) {
            this.model = model;
            this.file = model.getFile();
            this.version = model.getVersion();
            this.resource = model.eResource();
            this.uri = resource == null ? null : resource.getURI();
        }

        void restore() {
            try {
                if (!Objects.equals(version, model.getVersion())) {
                    model.setVersion(version);
                }
                if (resource != null) {
                    resource.setURI(uri);
                } else if (model.eResource() != null) {
                    model.eResource().getContents().remove(model);
                }
                if (!Objects.equals(file, model.getFile())) {
                    model.setFile(file);
                }
            } catch (RuntimeException e) {
                logger.warn("Something reacting to a failed save's clean-up failed", e);
            }
        }
    }

    private static void putBack(Path file, Path snapshot, List<Path> deleted, Path keptImages, List<Path> written,
            boolean hadImagesFolder) throws IOException {
        if (snapshot != null) {
            KeptCopies.restore(snapshot, file);
        } else {
            Files.deleteIfExists(file);
        }
        for (Path image : deleted) {
            if (!Files.exists(image, LinkOption.NOFOLLOW_LINKS)) {
                Files.copy(keptImages.resolve(image.getFileName()), image,
                        java.nio.file.StandardCopyOption.COPY_ATTRIBUTES);
            }
        }
        for (Path image : written) {
            Files.deleteIfExists(image);
        }
        Path images = ModelFilePath.imagesFolder(file);
        if (!hadImagesFolder && !written.isEmpty() && Files.isDirectory(images)) {
            Files.delete(images);
        }
    }

    private static void deleteQuietly(Path path) {
        try {
            Files.deleteIfExists(path);
        } catch (IOException e) {
            logger.warn("A temporary copy could not be deleted: {}", logged(path), e);
        }
    }

    private static String logged(Path path) {
        return path == null ? "none" : CallerText.logged(path.toString());
    }

    // ---- a Git folder's images ----------------------------------------------------------------------------------

    /** The files Archi's save deletes: images it has loaded that no view uses any more. */
    private List<Path> imagesToDelete(IArchimateModel model, Path file) throws IOException {
        Path folder = ModelFilePath.imagesFolder(file);
        if (!Files.isDirectory(folder)) {
            return List.of();
        }
        Set<String> loaded = archi.loadedImages(model);
        Set<String> used = archi.usedImages(model);
        try (Stream<Path> entries = Files.list(folder)) {
            return entries.filter(entry -> !Files.isDirectory(entry)).filter(entry -> {
                String imagePath = "images/" + entry.getFileName();
                return loaded.contains(imagePath) && !used.contains(imagePath);
            }).sorted().toList();
        }
    }

    /** The images Archi's save writes: those a view uses and Archi has loaded that are not there yet. */
    private Set<String> imagesToWrite(IArchimateModel model, Path file) {
        Set<String> paths = new TreeSet<>(archi.usedImages(model));
        paths.retainAll(archi.loadedImages(model));
        // Asked of java.io.File, as Archi asks: it answers for any spelling, where a Path may not parse.
        paths.removeIf(path -> new File(file.getParent().toFile(), path).exists());
        return paths;
    }

    // ---- replies --------------------------------------------------------------------------------------------------

    private SavedModelDto readBack(IArchimateModel model, Path keptCopy, Path keptImages) {
        File file = model.getFile();
        Long size = null;
        try {
            size = Files.size(file.toPath());
        } catch (IOException | RuntimeException e) {
            logger.warn("The saved file's size could not be read", e);
        }
        return new SavedModelDto(model.getId(), model.getName(), file == null ? null : file.getPath(), size,
                archi.isDirty(model), keptCopy == null ? null : keptCopy.toString(),
                keptImages == null ? null : keptImages.toString());
    }

    private static String describe(Target target) {
        return target.file() + (target.exists() ? ", which exists" : ", which does not exist")
                + (target.firstSave() ? ", as the model's first save" : "");
    }

    private static ModelAccessException refusal(String reason, String remedy) {
        return new ModelAccessException(reason + " Nothing was written.", ErrorCode.MUTATION_FAILED, null, remedy,
                null);
    }
}
