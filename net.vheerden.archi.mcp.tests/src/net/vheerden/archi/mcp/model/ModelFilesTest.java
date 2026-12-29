package net.vheerden.archi.mcp.model;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.beans.PropertyChangeEvent;
import java.beans.PropertyChangeListener;
import java.io.IOException;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

import org.eclipse.gef.commands.Command;
import org.eclipse.gef.commands.CommandStack;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import com.archimatetool.editor.model.IArchiveManager;
import com.archimatetool.editor.model.IEditorModelManager;
import com.archimatetool.model.FolderType;
import com.archimatetool.model.IArchimateDiagramModel;
import com.archimatetool.model.IArchimateFactory;
import com.archimatetool.model.IArchimateModel;
import com.archimatetool.model.IDiagramModelImage;
import com.fasterxml.jackson.databind.ObjectMapper;

import io.modelcontextprotocol.server.McpSyncServerExchange;
import io.modelcontextprotocol.spec.McpSchema;

import net.vheerden.archi.mcp.handlers.HandlerRegistrar;
import net.vheerden.archi.mcp.handlers.SearchHandler;
import net.vheerden.archi.mcp.model.exceptions.MutationException;
import net.vheerden.archi.mcp.registry.CommandRegistry;
import net.vheerden.archi.mcp.response.ResponseFormatter;
import net.vheerden.archi.mcp.response.dto.ProposalDto;
import net.vheerden.archi.mcp.response.dto.SavedModelDto;
import net.vheerden.archi.mcp.session.SessionManager;

/**
 * Pins {@code create-model} and {@code save-model} through the registered tools and the approval queue.
 *
 * <p>Archi is a stand-in that writes files with Archi's own archive manager, so the format, the images folder and
 * the images it deletes are the real ones. It can be told to fail as a full disk does: after the target has
 * already been cut short.</p>
 */
public class ModelFilesTest {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String SESSION = "session-one";

    @Rule
    public TemporaryFolder temp = new TemporaryFolder();

    private Path folder;
    private Path elsewhere;
    private Path state;
    private Archi archi;
    private ArchiModelAccessorImpl accessor;
    private MutationDispatcher dispatcher;
    private CommandRegistry registry;
    private boolean approvalMode;
    private boolean alwaysAsk;
    private String modelsFolder;

    /** Archi's model manager as far as these tools reach it. */
    static final class Archi implements ArchiModels {
        final List<IArchimateModel> open = new ArrayList<>();
        final List<PropertyChangeListener> listeners = new ArrayList<>();
        final List<String> problems = new ArrayList<>();
        int saves;
        /** Runs instead of Archi's write. */
        FailingWrite failure;
        boolean listenerFails;

        interface FailingWrite {
            void run(IArchimateModel model) throws IOException;
        }

        final IEditorModelManager manager = (IEditorModelManager) Proxy.newProxyInstance(
                getClass().getClassLoader(), new Class<?>[] { IEditorModelManager.class }, (proxy, method, args) ->
                switch (method.getName()) {
                    case "getModels" -> open;
                    case "isModelDirty" -> isDirty((IArchimateModel) args[0]);
                    case "addPropertyChangeListener" -> listeners.add((PropertyChangeListener) args[0]) ? null : null;
                    case "removePropertyChangeListener" -> listeners.remove(args[0]) ? null : null;
                    case "hashCode" -> System.identityHashCode(proxy);
                    case "equals" -> proxy == args[0];
                    default -> throw new AssertionError("Archi's " + method.getName() + " must not be called");
                });

        void fire(String property, IArchimateModel model) {
            for (PropertyChangeListener listener : List.copyOf(listeners)) {
                listener.propertyChange(new PropertyChangeEvent(this, property, null, model));
            }
        }

        @Override
        public List<IArchimateModel> open() {
            return List.copyOf(open);
        }

        @Override
        public boolean isDirty(IArchimateModel model) {
            return stack(model).isDirty();
        }

        @Override
        public void register(IArchimateModel model) {
            open.add(model);
            model.setAdapter(CommandStack.class, new CommandStack());
            model.setAdapter(IArchiveManager.class, IArchiveManager.FACTORY.createArchiveManager(model));
            fire(IEditorModelManager.PROPERTY_MODEL_CREATED, model);
            if (listenerFails) {
                throw new IllegalStateException("a listener failed");
            }
        }

        @Override
        public boolean save(IArchimateModel model) throws IOException {
            saves++;
            model.setVersion("9.9.9");
            if (failure != null) {
                failure.run(model);
                return false;
            }
            ((IArchiveManager) model.getAdapter(IArchiveManager.class)).saveModel();
            stack(model).markSaveLocation();
            if (listenerFails) {
                throw new IllegalStateException("a listener failed");
            }
            return true;
        }

        @Override
        public List<String> problems(IArchimateModel model) {
            return problems;
        }

        @Override
        public Set<String> loadedImages(IArchimateModel model) {
            return new HashSet<>(((IArchiveManager) model.getAdapter(IArchiveManager.class)).getLoadedImagePaths());
        }

        @Override
        public Set<String> usedImages(IArchimateModel model) {
            return ((IArchiveManager) model.getAdapter(IArchiveManager.class)).getImagePaths();
        }

        IArchimateModel openNew(String id) {
            IArchimateModel model = IArchimateFactory.eINSTANCE.createArchimateModel();
            model.setId(id);
            model.setName(id);
            model.setDefaults();
            register(model);
            return model;
        }

        void close(IArchimateModel model) {
            open.remove(model);
            fire(IEditorModelManager.PROPERTY_MODEL_REMOVED, model);
        }
    }

    private static CommandStack stack(IArchimateModel model) {
        return (CommandStack) model.getAdapter(CommandStack.class);
    }

    @Before
    public void setUp() throws Exception {
        folder = temp.newFolder("models").toPath().toRealPath();
        elsewhere = temp.newFolder("elsewhere").toPath().toRealPath();
        state = temp.newFolder("state").toPath();
        modelsFolder = folder.toString();
        archi = new Archi();
        dispatcher = new MutationDispatcher(() -> archi.open.isEmpty() ? null
                : archi.open.get(archi.open.size() - 1));
        dispatcher.setApprovalModeProvider(() -> approvalMode);
        accessor = new ArchiModelAccessorImpl(archi.manager, dispatcher);
        dispatcher.modelFiles().setArchi(archi);
        dispatcher.modelFiles().setUiThread(Runnable::run);
        reachable(false);
        registry = new CommandRegistry();
        HandlerRegistrar.registerAll(accessor, new ResponseFormatter(), registry,
                new SessionManager(SearchHandler.VALID_TYPES, SearchHandler.VALID_LAYERS));
    }

    private void reachable(boolean fromOtherMachines) {
        dispatcher.modelFiles().configure(() -> alwaysAsk, () -> modelsFolder, () -> state, fromOtherMachines);
    }

    @After
    public void tearDown() {
        accessor.dispose();
    }

    // ---- fixture helpers ------------------------------------------------------------------------------------

    @SuppressWarnings("unchecked")
    private Map<String, Object> call(String tool, Object... keysAndValues) {
        Map<String, Object> args = new LinkedHashMap<>();
        for (int i = 0; i < keysAndValues.length; i += 2) {
            args.put((String) keysAndValues[i], keysAndValues[i + 1]);
        }
        McpSyncServerExchange exchange = new McpSyncServerExchange(null) {
            @Override
            public String sessionId() {
                return SESSION;
            }
        };
        McpSchema.CallToolResult result = registry.getToolSpecifications().stream()
                .filter(spec -> tool.equals(spec.tool().name())).findFirst().orElseThrow()
                .callHandler().apply(exchange, new McpSchema.CallToolRequest(tool, args));
        try {
            return JSON.readValue(((McpSchema.TextContent) result.content().get(0)).text(), Map.class);
        } catch (IOException e) {
            throw new AssertionError(e);
        }
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> result(Map<String, Object> envelope) {
        assertNull(String.valueOf(envelope), envelope.get("error"));
        return (Map<String, Object>) envelope.get("result");
    }

    @SuppressWarnings("unchecked")
    private static String refused(Map<String, Object> envelope, String code, String expected) {
        Map<String, Object> error = (Map<String, Object>) envelope.get("error");
        assertNotNull("expected a refusal, got " + envelope, error);
        String text = error.get("message") + " " + error.get("suggestedCorrection");
        assertEquals(text, code, error.get("code"));
        assertTrue(text, text.contains(expected));
        return text;
    }

    private List<ProposalDto> cards() {
        return dispatcher.getPendingProposalDtos(SESSION);
    }

    /** Asserts that {@code call} was answered with a card, and gives its id. */
    private String card(Map<String, Object> envelope) {
        Map<String, Object> result = result(envelope);
        assertNotNull(String.valueOf(envelope), result.get("proposal"));
        assertEquals(1, cards().size());
        return cards().get(0).proposalId();
    }

    private void approvalRefused(String id, String expected) {
        try {
            dispatcher.approveProposal(SESSION, id);
            fail("expected the approval to be refused: " + expected);
        } catch (MutationException e) {
            assertTrue(e.getMessage(), e.getMessage().contains(expected));
        }
        assertEquals("the card stays", 1, cards().size());
        assertEquals(id, cards().get(0).proposalId());
        assertEquals("Archi's save never ran", 0, archi.saves);
    }

    private static void rename(IArchimateModel model, String to) {
        String from = model.getName();
        stack(model).execute(new Command("rename") {
            @Override
            public void execute() {
                model.setName(to);
            }

            @Override
            public void undo() {
                model.setName(from);
            }
        });
    }

    /** A model open from {@code file}, which holds an older version, with one unsaved change. */
    private IArchimateModel openFrom(Path file) throws IOException {
        IArchimateModel model = archi.openNew("model-a");
        Files.writeString(file, "a person's version");
        model.setFile(file.toFile());
        rename(model, "Changed");
        assertTrue(archi.isDirty(model));
        return model;
    }

    private static List<String> names(Path folder) throws IOException {
        try (Stream<Path> entries = Files.list(folder)) {
            return entries.map(entry -> entry.getFileName().toString()).sorted().toList();
        }
    }

    // ---- create -----------------------------------------------------------------------------------------------

    @Test
    public void shouldOpenANamedModelWithNoFile_andAnswerWithItsId_whenNoneIsOpen() {
        Map<String, Object> reply = call("create-model", "name", "Retail bank");

        assertEquals(1, archi.open.size());
        IArchimateModel model = archi.open.get(0);
        assertEquals("Retail bank", model.getName());
        assertEquals(9, model.getFolders().size());
        assertEquals(1, model.getFolder(FolderType.DIAGRAMS).getElements().size());
        assertEquals(model.getId(), result(reply).get("id"));
        assertEquals("Retail bank", result(reply).get("name"));
        assertFalse(result(reply).containsKey("file"));
        assertTrue(reply.toString(), reply.toString().contains("has no file yet"));
        assertFalse(reply.toString(), reply.toString().contains("names no modelId"));
    }

    @Test
    public void shouldWarnThatChangesMustNameAModel_whenAnotherIsOpen() {
        archi.openNew("model-a");

        Map<String, Object> reply = call("create-model", "name", "Second");

        assertTrue(reply.toString(), reply.toString().contains("a change that names no modelId is refused"));
        assertNull("the call acted on no model that was open",
                reply.get("_meta") instanceof Map<?, ?> meta ? meta.get("model") : null);
        refused(call("create-element", "type", "BusinessActor", "name", "X"), "MODEL_AMBIGUOUS", "2 models");
    }

    @Test
    public void shouldRefuseABlankName() {
        refused(call("create-model", "name", " "), "INVALID_PARAMETER", "name");
        refused(call("create-model"), "INVALID_PARAMETER", "name");
        assertTrue(archi.open.isEmpty());
    }

    @Test
    public void shouldAnswerWithACardAndNoId_andCreateOnApproval_whenApprovalModeIsOn() {
        approvalMode = true;

        Map<String, Object> reply = call("create-model", "name", "Retail bank");
        String id = card(reply);

        assertTrue("nothing is open yet", archi.open.isEmpty());
        assertEquals(Map.of("name", "Retail bank"), result(reply).get("preview"));
        assertEquals(Map.of("name", "Retail bank"), cards().get(0).proposedChanges());
        assertNull(cards().get(0).modelId());
        Map<String, Object> listed = result(call("list-pending-approvals"));
        assertEquals("the card is listed with no model open", 1, listed.get("pendingCount"));

        dispatcher.approveProposal(SESSION, id);

        assertEquals("Retail bank", archi.open.get(0).getName());
        assertTrue(cards().isEmpty());
    }

    @Test
    public void shouldFollowApprovalModeAlone_whenCreating() {
        alwaysAsk = true;

        assertNotNull(result(call("create-model", "name", "Retail bank")).get("id"));
    }

    @Test
    public void shouldReportTheModelAsCreated_whenOnlyAListenerFailed() {
        archi.listenerFails = true;

        assertEquals("Retail bank", result(call("create-model", "name", "Retail bank")).get("name"));
    }

    @Test
    public void shouldRefuseBothTools_insideABatch() throws IOException {
        IArchimateModel model = openFrom(folder.resolve("a.archimate"));
        dispatcher.beginBatch(SESSION, "work");

        refused(call("create-model", "name", "X"), "BATCH_ALREADY_ACTIVE", "end-batch");
        refused(call("save-model", "modelId", model.getId()), "BATCH_ALREADY_ACTIVE", "end-batch");

        assertEquals(1, archi.open.size());
        assertEquals(0, archi.saves);
    }

    // ---- a direct save -------------------------------------------------------------------------------------

    @Test
    public void shouldSaveToTheModelsOwnFile_andReplyWithWhatIsThere() throws IOException {
        Path file = elsewhere.resolve("a.archimate");
        IArchimateModel model = openFrom(file);

        Map<String, Object> saved = result(call("save-model"));

        assertTrue(Files.readString(file).contains("Changed"));
        assertEquals(file.toString(), saved.get("file"));
        assertEquals(Files.size(file), ((Number) saved.get("fileSize")).longValue());
        assertEquals(Boolean.FALSE, saved.get("dirty"));
        assertFalse(archi.isDirty(model));
        assertEquals("a person's version", Files.readString(Path.of((String) saved.get("keptCopy"))));
        assertEquals("nothing else is left beside the file", List.of("a.archimate"), names(elsewhere));
    }

    @Test
    public void shouldKeepACopyOnlyOfVersionsNoAgentSaved() throws IOException {
        Path file = folder.resolve("a.archimate");
        openFrom(file);

        assertNotNull(result(call("save-model")).get("keptCopy"));
        assertNull(result(call("save-model")).get("keptCopy"));
        Files.writeString(file, "edited by a person");
        assertEquals("edited by a person",
                Files.readString(Path.of((String) result(call("save-model")).get("keptCopy"))));
    }

    @Test
    public void shouldSaveANewModelIntoTheModelsFolder() throws IOException {
        IArchimateModel model = archi.openNew("model-a");

        Map<String, Object> saved = result(call("save-model", "file", "bank.archimate"));

        assertEquals(folder.resolve("bank.archimate").toString(), saved.get("file"));
        assertEquals(folder.resolve("bank.archimate").toFile(), model.getFile());
        assertFalse(saved.containsKey("keptCopy"));
        assertTrue(Files.readString(folder.resolve("bank.archimate")).contains("model-a"));
    }

    @Test
    public void shouldRefuseAFirstSaveThatIsNotAllowed_andWriteNothing() throws IOException {
        IArchimateModel model = archi.openNew("model-a");

        refused(call("save-model"), "INVALID_PARAMETER", "needs a file name");
        refused(call("save-model", "file", ""), "INVALID_PARAMETER", "needs a file name");
        refused(call("save-model", "file", "../x.archimate"), "INVALID_PARAMETER", "'..'");
        modelsFolder = "";
        refused(call("save-model", "file", "x.archimate"), "MUTATION_FAILED", "Models folder");

        assertEquals(0, archi.saves);
        assertNull(model.getFile());
        assertTrue(names(folder).isEmpty());
    }

    @Test
    public void shouldRefuseAFileAnotherOpenModelUses() throws IOException {
        openFrom(folder.resolve("a.archimate"));
        IArchimateModel other = archi.openNew("model-b");
        other.setFile(folder.resolve("free.archimate").toFile()); // open, and deleted on disk since
        archi.openNew("model-c");

        refused(call("save-model", "modelId", "model-c", "file", "free.archimate"), "MUTATION_FAILED",
                "Another open model");
        assertEquals(0, archi.saves);
    }

    @Test
    public void shouldNameTheProblems_andNeverCallArchisSave_whenTheIntegrityCheckFails() throws IOException {
        Path file = folder.resolve("a.archimate");
        openFrom(file);
        for (int i = 1; i <= 12; i++) {
            archi.problems.add("Problem " + i + " of the model");
        }

        String text = refused(call("save-model"), "MUTATION_FAILED", "Problem 1 of the model");

        assertTrue(text, text.contains("and 2 more"));
        assertEquals("Archi's save would open a dialog", 0, archi.saves);
        assertEquals("a person's version", Files.readString(file));
    }

    @Test
    public void shouldRefuseASaveThatNamesNoModel_whenSeveralAreOpen() throws IOException {
        openFrom(folder.resolve("a.archimate"));
        archi.openNew("model-b");

        refused(call("save-model"), "MODEL_AMBIGUOUS", "2 models");
        assertEquals(0, archi.saves);
    }

    @Test
    public void shouldAnswerModelNotLoaded_whenNoneIsOpen() {
        refused(call("save-model"), "MODEL_NOT_LOADED", "No ArchiMate model");
    }

    @Test
    public void shouldRefuseAFileOutsideTheModelsFolder_onlyWhenOthersCanReachTheServer() throws IOException {
        Path file = elsewhere.resolve("a.archimate");
        openFrom(file);
        reachable(true);

        refused(call("save-model"), "MUTATION_FAILED", "outside the models folder");
        assertEquals("a person's version", Files.readString(file));
        reachable(false);
        assertNotNull(result(call("save-model")).get("file"));
    }

    @Test
    public void shouldAskAndRefuse_untilItIsConfigured() throws IOException {
        openFrom(elsewhere.resolve("a.archimate"));
        ModelFiles unconfigured = new ModelFiles(dispatcher);
        unconfigured.setArchi(archi);
        unconfigured.setUiThread(Runnable::run);
        dispatcher.selection().enter(SESSION, null);
        try {
            unconfigured.save(SESSION, null);
            fail("an unconfigured server saves nothing");
        } catch (ModelAccessException e) {
            assertTrue(e.getMessage(), e.getMessage().contains("none is set"));
        } finally {
            dispatcher.selection().exit();
        }
    }

    // ---- a save that fails -------------------------------------------------------------------------------------

    @Test
    public void shouldPutTheFileBack_whenTheWriteCutsItShortAndFails() throws IOException {
        Path file = folder.resolve("a.archimate");
        IArchimateModel model = openFrom(file);
        String version = model.getVersion();
        archi.failure = saved -> {
            Files.write(saved.getFile().toPath(), new byte[] { '<' });
            throw new IOException("No space left on device: secret detail");
        };

        String text = refused(call("save-model"), "MUTATION_FAILED", "as they were before");

        assertFalse("the raw error stays in the log", text.contains("secret detail"));
        assertEquals("a person's version", Files.readString(file));
        assertTrue("still unsaved", archi.isDirty(model));
        assertEquals(version, model.getVersion());
        assertNull(model.eResource());
    }

    @Test
    public void shouldPutTheFileBack_alsoWhenAnAgentSavedItLast_soNoCopyWasDue() throws IOException {
        Path file = folder.resolve("a.archimate");
        IArchimateModel model = openFrom(file);
        call("save-model");
        String good = Files.readString(file);
        rename(model, "Again");
        archi.failure = saved -> Files.write(saved.getFile().toPath(), new byte[0]); // and answers false

        refused(call("save-model"), "MUTATION_FAILED", "as they were before");

        assertEquals(good, Files.readString(file));
        try (Stream<Path> left = Files.walk(state)) {
            assertEquals("no snapshot is left behind", 0,
                    left.filter(path -> path.getFileName().toString().startsWith("before-failed-save")).count());
        }
    }

    @Test
    public void shouldDeleteAPartialNewFile_andLeaveTheModelWithNone() throws IOException {
        IArchimateModel model = archi.openNew("model-a");
        archi.failure = saved -> {
            Files.writeString(saved.getFile().toPath(), "<part");
            throw new IOException("disk full");
        };

        refused(call("save-model", "file", "bank.archimate"), "MUTATION_FAILED", "as they were before");

        assertTrue(names(folder).isEmpty());
        assertNull(model.getFile());
        archi.failure = null;
        assertNotNull("the same name can be used again",
                result(call("save-model", "file", "bank.archimate")).get("file"));
    }

    @Test
    public void shouldNameTheSnapshot_whenTheFileCannotBePutBack() throws IOException {
        Path file = folder.resolve("a.archimate");
        openFrom(file);
        archi.failure = saved -> {
            Files.delete(file);
            Files.createDirectory(file); // nothing can be written back here
            throw new IOException("disk gone");
        };

        String text = refused(call("save-model"), "MUTATION_FAILED", "could not be put back");

        String kept = text.substring(text.indexOf("is kept at ") + 11, text.indexOf(".archimate. ") + 10);
        assertEquals("a person's version", Files.readString(Path.of(kept)));
    }

    @Test
    public void shouldReportSuccess_whenOnlyAListenerFailedAfterTheFileWasWritten() throws IOException {
        Path file = folder.resolve("a.archimate");
        openFrom(file);
        archi.listenerFails = true;

        assertEquals(Boolean.FALSE, result(call("save-model")).get("dirty"));
        assertTrue(Files.readString(file).contains("Changed"));
    }

    @Test
    public void shouldRefuse_whenTheCurrentVersionCannotBeCopied() throws IOException {
        Path file = folder.resolve("a.archimate");
        openFrom(file);
        state = Files.createFile(elsewhere.resolve("not-a-folder"));

        refused(call("save-model"), "MUTATION_FAILED", "could not be copied first");
        assertEquals(0, archi.saves);
        assertEquals("a person's version", Files.readString(file));
    }

    // ---- images in a Git folder ------------------------------------------------------------------------------

    /** A one-pixel image. */
    private static final byte[] PNG = java.util.Base64.getDecoder().decode("iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJ"
            + "AAAADUlEQVR42mNk+M9QDwADhgGAWjR9awAAAABJRU5ErkJggg==");

    private static IArchimateDiagramModel viewWithImage(IArchimateModel model, String imagePath) {
        IArchimateDiagramModel view = IArchimateFactory.eINSTANCE.createArchimateDiagramModel();
        IDiagramModelImage image = IArchimateFactory.eINSTANCE.createDiagramModelImage();
        image.setImagePath(imagePath);
        view.getChildren().add(image);
        model.getFolder(FolderType.DIAGRAMS).getElements().add(view);
        return view;
    }

    /** A model in a Git folder, saved by an agent, whose one image has since been taken off its view. */
    private Path savedModelWithAnUnusedImage() throws IOException {
        Files.createDirectory(folder.resolve(".git"));
        Path file = folder.resolve("a.archimate");
        IArchimateModel model = openFrom(file);
        ((IArchiveManager) model.getAdapter(IArchiveManager.class)).addByteContentEntry("images/old.png", PNG);
        IArchimateDiagramModel view = viewWithImage(model, "images/old.png");
        call("save-model");
        Path image = folder.resolve("images/old.png");
        assertTrue("fixture check: Archi wrote the image", Files.exists(image));
        view.getChildren().clear();
        archi.saves = 0;
        return image;
    }

    @Test
    public void shouldCopyAnImageBeforeArchiDeletesIt_alsoWhenAnAgentSavedLast() throws IOException {
        Path image = savedModelWithAnUnusedImage();

        Map<String, Object> saved = result(call("save-model"));

        assertFalse("Archi deleted it", Files.exists(image));
        assertNull("the model file was an agent's own", saved.get("keptCopy"));
        assertEquals(List.of("old.png"), names(Path.of((String) saved.get("keptImages"))));
    }

    @Test
    public void shouldPutImagesBack_whenTheSaveFailsAfterDeletingThem() throws IOException {
        Path image = savedModelWithAnUnusedImage();
        IArchimateModel model = archi.open.get(0);
        byte[] other = java.util.Arrays.copyOf(PNG, PNG.length + 1); // another file, still a valid image
        ((IArchiveManager) model.getAdapter(IArchiveManager.class)).addByteContentEntry("images/new.png", other);
        viewWithImage(model, "images/new.png");
        String before = Files.readString(folder.resolve("a.archimate"));
        archi.failure = saved -> {
            ((IArchiveManager) saved.getAdapter(IArchiveManager.class)).saveModel();
            assertFalse("fixture check", Files.exists(image));
            assertTrue("fixture check", Files.exists(folder.resolve("images/new.png")));
            throw new IOException("disk full");
        };

        refused(call("save-model"), "MUTATION_FAILED", "as they were before");

        assertEquals(List.of("old.png"), names(folder.resolve("images")));
        org.junit.Assert.assertArrayEquals(PNG, Files.readAllBytes(image));
        assertEquals(before, Files.readString(folder.resolve("a.archimate")));
    }

    @Test
    public void shouldRefuseAndDeleteNothing_whenTheImagesCannotBeCopied() throws IOException {
        Path image = savedModelWithAnUnusedImage();
        state = Files.createFile(elsewhere.resolve("not-a-folder"));

        refused(call("save-model"), "MUTATION_FAILED", "could not be copied first");

        assertEquals(0, archi.saves);
        assertTrue(Files.exists(image));
    }

    @Test
    public void shouldRefuseAnImagePathThatLeadsOutOfTheImagesFolder() throws IOException {
        Files.createDirectory(folder.resolve(".git"));
        IArchimateModel model = openFrom(folder.resolve("a.archimate"));
        ((IArchiveManager) model.getAdapter(IArchiveManager.class))
                .addByteContentEntry("images/../../escaped.png", PNG);
        viewWithImage(model, "images/../../escaped.png");

        refused(call("save-model"), "MUTATION_FAILED", "outside its images folder");

        assertEquals(0, archi.saves);
    }

    // ---- cards -----------------------------------------------------------------------------------------------------

    @Test
    public void shouldSaveDirectlyOnlyWithBothSettingsOff() throws IOException {
        openFrom(folder.resolve("a.archimate"));
        for (boolean[] settings : new boolean[][] { { true, false }, { false, true }, { true, true } }) {
            approvalMode = settings[0];
            alwaysAsk = settings[1];
            dispatcher.rejectProposal(SESSION, card(call("save-model")));
            assertEquals(0, archi.saves);
        }
        approvalMode = false;
        alwaysAsk = false;
        assertNotNull(result(call("save-model")).get("file"));
        assertEquals(1, archi.saves);
    }

    @Test
    public void shouldSayOnTheCard_whatIsSavedWhereAndThatTheReviewersChangesAreIncluded() throws IOException {
        alwaysAsk = true;
        Path file = folder.resolve("a.archimate");
        openFrom(file);
        card(call("save-model"));

        ProposalDto existing = cards().get(0);
        assertEquals("model-a", existing.modelId());
        assertEquals(file.toString(), existing.proposedChanges().get("file"));
        assertEquals(Boolean.TRUE, existing.proposedChanges().get("fileExists"));
        String text = existing.effectDescription();
        for (String expected : List.of("'Changed'", file.toString(), "exists and is replaced",
                "includes every unsaved change in the model, yours too", "cannot be undone")) {
            assertTrue(text, text.contains(expected));
        }
        assertFalse("no images folder here: " + text, text.contains("images"));
        dispatcher.rejectProposal(SESSION, existing.proposalId());

        archi.close(archi.open.get(0));
        archi.openNew("model-b");
        card(call("save-model", "file", "new.archimate"));
        text = cards().get(0).effectDescription();
        assertTrue(text, text.contains(folder.resolve("new.archimate").toString()));
        assertTrue(text, text.contains("does not exist yet"));
    }

    @Test
    public void shouldQueueNoCard_forASaveThatWouldBeRefused() throws IOException {
        alwaysAsk = true;
        openFrom(folder.resolve("a.archimate"));
        archi.problems.add("Broken");

        refused(call("save-model"), "MUTATION_FAILED", "Broken");

        assertTrue(cards().isEmpty());
    }

    @Test
    public void shouldSaveTheCardsOwnModel_onApproval_withTheChangesMadeMeanwhile() throws IOException {
        alwaysAsk = true;
        Path file = folder.resolve("a.archimate");
        IArchimateModel model = openFrom(file);
        String id = card(call("save-model"));
        archi.openNew("model-b"); // now the active one
        rename(model, "Changed since");

        ApprovalResult approved = dispatcher.approveProposal(SESSION, id);

        assertTrue(Files.readString(file).contains("Changed since"));
        SavedModelDto saved = (SavedModelDto) approved.entity();
        assertEquals("model-a", saved.id());
        assertFalse(saved.dirty());
        assertNotNull(saved.keptCopy());
    }

    @Test
    public void shouldRefuseTheApproval_whenTheTargetHasChanged() throws IOException {
        alwaysAsk = true;
        IArchimateModel model = archi.openNew("model-a");
        String id = card(call("save-model", "file", "bank.archimate"));
        Path target = folder.resolve("bank.archimate");

        Files.writeString(target, "someone else's");
        approvalRefused(id, "already exists");
        assertEquals("someone else's", Files.readString(target));
        Files.delete(target);

        modelsFolder = elsewhere.toString();
        approvalRefused(id, "would now go to");
        modelsFolder = "";
        approvalRefused(id, "none is set");
        modelsFolder = folder.toString();

        archi.problems.add("Broken");
        approvalRefused(id, "Broken");
        archi.problems.clear();

        model.setFile(elsewhere.resolve("by-hand.archimate").toFile());
        approvalRefused(id, "already has a file");
        model.setFile(null);

        dispatcher.beginBatch(SESSION, "work");
        approvalRefused(id, "batch");
        dispatcher.endBatch(SESSION, false);

        dispatcher.approveProposal(SESSION, id);
        assertTrue("with everything as it was, the same card still works", Files.exists(target));
    }

    @Test
    public void shouldRefuseTheApproval_whenTheModelsFileMovedOrDisappeared() throws IOException {
        alwaysAsk = true;
        Path file = folder.resolve("a.archimate");
        IArchimateModel model = openFrom(file);
        String id = card(call("save-model"));

        Files.delete(file);
        approvalRefused(id, "does not exist");
        Files.writeString(file, "back");

        Path other = Files.writeString(elsewhere.resolve("b.archimate"), "saved as");
        model.setFile(other.toFile());
        approvalRefused(id, "would now go to");
        assertEquals("saved as", Files.readString(other));
    }

    @Test
    public void shouldRefuseTheApproval_whenTheModelWasClosed_evenIfItIsOpenAgain() throws IOException {
        alwaysAsk = true;
        Path file = folder.resolve("a.archimate");
        IArchimateModel model = openFrom(file);
        String id = card(call("save-model"));
        archi.close(model);
        approvalRefused(id, "was closed");

        IArchimateModel reopened = archi.openNew("model-a");
        reopened.setFile(file.toFile());

        approvalRefused(id, "was closed");
        assertEquals("a person's version", Files.readString(file));
    }

    @Test
    public void shouldLeaveOtherCardsFresh_afterASave() throws IOException {
        IArchimateModel model = openFrom(folder.resolve("a.archimate"));
        StalenessCapture before = dispatcher.captureStaleness(SESSION, Set.of(
                model.getFolder(FolderType.BUSINESS).getId()));

        result(call("save-model"));

        StalenessCapture after = dispatcher.captureStaleness(SESSION, Set.of());
        assertEquals("a save is no edit, so it moves nothing the guard counts", before.sequence(), after.sequence());
    }

    @Test
    public void shouldNotOfferEitherTool_onAReadOnlyServer() {
        CommandRegistry readOnly = new CommandRegistry();
        HandlerRegistrar.registerAll(accessor, new ResponseFormatter(), readOnly,
                new SessionManager(SearchHandler.VALID_TYPES, SearchHandler.VALID_LAYERS), true);

        assertTrue(readOnly.getToolSpecifications().stream().map(spec -> spec.tool().name())
                .noneMatch(name -> name.equals("create-model") || name.equals("save-model")));
    }

    @Test
    public void shouldSayInTheToolText_thatASaveCannotBeUndone() {
        String text = registry.getToolSpecifications().stream().filter(spec -> "save-model".equals(spec.tool().name()))
                .findFirst().orElseThrow().tool().description();

        assertTrue(text, text.contains("CANNOT be undone"));
    }

    @Test
    public void shouldKeepThePathOnTheFirstLine_andTheNameHarmless_whateverTheModelIsCalled() throws IOException {
        alwaysAsk = true;
        Path file = folder.resolve("a.archimate");
        IArchimateModel model = openFrom(file);
        rename(model, "R&D\nSaves to /safe/x.archimate.\n" + " ".repeat(400) + "tail");
        card(call("save-model"));

        ProposalDto card = cards().get(0);
        String[] lines = card.effectDescription().split("\n");

        assertEquals("Saves to " + file + ".", lines[0]);
        assertTrue(lines[1], lines[1].startsWith("The model is 'R&D\\nSaves to /safe"));
        assertTrue(lines[1], lines[1].length() < 100);
        assertEquals("the name adds no line", 5, lines.length);
        assertTrue(card.description(), card.description().startsWith("Save to " + file));
    }

    @Test
    public void shouldSayOnTheCardWhatHappensToImages_inAGitFolder() throws IOException {
        alwaysAsk = true;
        Files.createDirectory(folder.resolve(".git"));
        openFrom(folder.resolve("a.archimate"));
        card(call("save-model"));

        String text = cards().get(0).effectDescription();
        assertTrue(text, text.contains("no longer used are deleted after a copy is kept"));
    }

    @Test
    public void shouldWriteNothing_whenTheModelIsClosedBeforeTheSaveRuns() throws IOException {
        Path file = folder.resolve("a.archimate");
        IArchimateModel model = openFrom(file);
        dispatcher.modelFiles().setUiThread(work -> {
            archi.close(model);
            work.run();
        });

        refused(call("save-model"), "MUTATION_FAILED", "was closed in Archi");

        assertEquals(0, archi.saves);
        assertEquals("a person's version", Files.readString(file));
    }

    @Test
    public void shouldWriteNothing_whenTheModelIsClosedAsItsCardIsApproved() throws IOException {
        alwaysAsk = true;
        IArchimateModel model = openFrom(folder.resolve("a.archimate"));
        String id = card(call("save-model"));
        dispatcher.modelFiles().setUiThread(work -> {
            archi.close(model);
            work.run();
        });

        approvalRefused(id, "was closed in Archi");
    }

    @Test
    public void shouldRefuseAnHtmlEntityInAName_beforeACardIsQueued() {
        approvalMode = true;

        refused(call("create-model", "name", "R&amp;D"), "INVALID_PARAMETER", "entity");

        assertTrue(cards().isEmpty());
    }

    @Test
    public void shouldWarnOnAWaitingCreate_onlyWhenAnotherModelIsOpen() {
        approvalMode = true;
        Map<String, Object> alone = call("create-model", "name", "First");
        assertFalse(alone.toString(), alone.toString().contains("names no modelId"));

        archi.openNew("model-a");
        Map<String, Object> beside = call("create-model", "name", "Second");
        assertTrue(beside.toString(), String.valueOf(beside.get("warnings")).contains("names no modelId is refused")
                || String.valueOf(beside.get("nextSteps")).contains("names no modelId is refused"));
    }

    // ---- the calls into Archi ----------------------------------------------------------------------------------

    @Test
    public void shouldReachArchisManagerCheckerAndImages_throughTheRealAdapter() throws IOException {
        List<String> called = new ArrayList<>();
        IArchimateModel model = archi.openNew("model-a");
        IEditorModelManager manager = (IEditorModelManager) Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[] { IEditorModelManager.class }, (proxy, method, args) -> {
                    called.add(method.getName());
                    return switch (method.getName()) {
                        case "getModels" -> List.of(model);
                        case "isModelDirty", "saveModel" -> args[0] == model;
                        case "registerModel" -> null;
                        default -> throw new AssertionError(method.getName());
                    };
                });
        ArchiModels real = ArchiModels.of(manager);

        assertEquals(List.of(model), real.open());
        assertTrue(real.isDirty(model));
        real.register(model);
        assertTrue(real.save(model));
        assertEquals(List.of("getModels", "isModelDirty", "registerModel", "saveModel"), called);

        ((IArchiveManager) model.getAdapter(IArchiveManager.class)).addByteContentEntry("images/used.png", PNG);
        ((IArchiveManager) model.getAdapter(IArchiveManager.class)).addByteContentEntry("images/unused.png",
                java.util.Arrays.copyOf(PNG, PNG.length + 1));
        viewWithImage(model, "images/used.png");
        assertEquals(Set.of("images/used.png", "images/unused.png"), real.loadedImages(model));
        assertEquals(Set.of("images/used.png"), Set.copyOf(real.usedImages(model)));

        assertEquals(List.of(), real.problems(model));
        model.getFolder(FolderType.APPLICATION).getElements().add(IArchimateFactory.eINSTANCE.createBusinessActor());
        assertFalse("an actor in the application folder is a problem", real.problems(model).isEmpty());
    }
}
