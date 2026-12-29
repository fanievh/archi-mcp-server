package net.vheerden.archi.mcp.model;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import java.beans.PropertyChangeListener;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.eclipse.gef.commands.Command;
import org.eclipse.gef.commands.CommandStack;
import org.eclipse.gef.commands.CompoundCommand;
import org.junit.After;
import org.junit.Assume;
import org.junit.Before;
import org.junit.Test;

import com.archimatetool.editor.model.IEditorModelManager;
import com.archimatetool.model.FolderType;
import com.archimatetool.model.IArchimateDiagramModel;
import com.archimatetool.model.IArchimateElement;
import com.archimatetool.model.IArchimateFactory;
import com.archimatetool.model.IArchimateModel;
import com.archimatetool.model.IArchimateRelationship;
import com.archimatetool.model.IFolder;
import com.archimatetool.model.util.ArchimateModelUtils;
import com.fasterxml.jackson.databind.ObjectMapper;

import io.modelcontextprotocol.spec.McpSchema;

import net.vheerden.archi.mcp.handlers.HandlerRegistrar;
import net.vheerden.archi.mcp.handlers.SearchHandler;
import net.vheerden.archi.mcp.registry.CommandRegistry;
import net.vheerden.archi.mcp.response.ResponseFormatter;
import net.vheerden.archi.mcp.session.SessionManager;

/**
 * Pins how a {@code bulk-mutate} reply stays small enough for the client, on the bytes the registered
 * tool answers: a reply over the limit drops what can be read again and says so, and never drops an
 * operation, a failure, a skip or a deletion report.
 *
 * <p>The registry adds {@code _meta.model} and {@code _meta.durationMs} after the handler has decided, so
 * only a call through it measures what the client receives.</p>
 */
public class BulkResponseSizeTest {

    private static final int LIMIT = 40_000;
    /** The digits the server sets aside for {@code durationMs}, whose value is not known when it measures. */
    private static final int DURATION_DIGITS = 6;
    private static final int MAX_OPERATIONS = 150;
    private static final String SESSION = "default";
    private static final Set<String> COMPACT_ROW = Set.of("index", "tool", "action", "entityId");

    /** Long enough that a preview, which carries no state read back from the model, passes the limit too. */
    private static final String LONG_NAME = "n".repeat(200);

    private static final ObjectMapper JSON = new ObjectMapper();

    private final IArchimateFactory factory = IArchimateFactory.eINSTANCE;
    private IArchimateModel model;
    private IArchimateDiagramModel view;
    private MutationDispatcher dispatcher;
    private ArchiModelAccessorImpl accessor;
    private CommandRegistry registry;
    private boolean approvalMode;
    /** The last reply, exactly as sent. */
    private String wire;

    @Before
    public void setUp() {
        model = factory.createArchimateModel();
        model.setName("Reply Size Fixture \u2014 caf\u00e9");
        model.setId("model-reply-size");
        model.setDefaults();
        view = factory.createArchimateDiagramModel();
        view.setId("view-1");
        view.setName("Wire");
        model.getFolder(FolderType.DIAGRAMS).getElements().add(view);
        for (int i = 0; i < MAX_OPERATIONS; i++) {
            actor(i);
        }
        for (int i = 0; i < MAX_OPERATIONS; i++) {
            IArchimateRelationship relationship = factory.createAssociationRelationship();
            relationship.setId("id-relationship-of-realistic-length-" + i);
            relationship.setName("flow " + i);
            relationship.connect(element(i), element((i + 1) % MAX_OPERATIONS));
            model.getFolder(FolderType.RELATIONS).getElements().add(relationship);
        }

        StubEditorModelManager models = new StubEditorModelManager();
        models.setModels(List.of(model));
        CommandStack stack = new CommandStack();
        dispatcher = new MutationDispatcher(() -> model) {
            @Override
            public void dispatchImmediate(Command command) {
                stack.execute(toPlainCompound(command));
            }
            @Override
            protected void dispatchCommand(Command command) {
                stack.execute(toPlainCompound(command));
            }
        };
        approvalMode = false;
        dispatcher.setApprovalModeProvider(() -> approvalMode);
        accessor = new ArchiModelAccessorImpl(models, dispatcher);
        registry = new CommandRegistry();
        HandlerRegistrar.registerAll(accessor, new ResponseFormatter(), registry,
                new SessionManager(SearchHandler.VALID_TYPES, SearchHandler.VALID_LAYERS));
    }

    @After
    public void tearDown() {
        accessor.dispose();
    }

    // ---- the largest call, in each mode ------------------------------------------------------------

    @Test
    public void shouldAnswerInCompactForm_when150RelationshipsAreUpdated() {
        Map<String, Object> reply = bulk(relationshipUpdates(MAX_OPERATIONS, ""), false);

        assertCompactRelationships(reply, "update-relationship");
        assertTrue("counts _meta.model, which is added after the handler", wire.contains("\"model\":{\"id\""));
    }

    /**
     * Compact replies, through the real producer: the shortened-reply step is the first entry of the
     * top-level {@code warnings} array, word for word what the full reply puts first in {@code nextSteps},
     * and the compact reply carries no {@code nextSteps} and no {@code _meta.warning}.
     */
    @Test
    @SuppressWarnings("unchecked")
    public void shouldPutTheShortenedReplyStepInWarnings_whenRepliesAreCompact() {
        Map<String, Object> full = bulk(relationshipUpdates(MAX_OPERATIONS, ""), false);
        String shortenedStep = ((List<String>) full.get("nextSteps")).get(0);

        registry.setFullReplies(false);
        Map<String, Object> compact = bulk(relationshipUpdates(MAX_OPERATIONS, ""), false);

        List<Object> warnings = (List<Object>) compact.get("warnings");
        assertNotNull("a shortened reply must carry warnings: " + wire, warnings);
        assertEquals(shortenedStep, warnings.get(0));
        assertFalse("no nextSteps in a compact reply", compact.containsKey("nextSteps"));
        assertFalse("no _meta.warning in a compact reply", meta(compact).containsKey("warning"));
    }

    @Test
    public void shouldAnswerInCompactForm_whenTheLargeCallIsQueued() {
        giveEveryRelationshipALongName();
        dispatcher.beginBatch(SESSION, "large");
        Map<String, Object> reply = bulk(relationshipUpdates(MAX_OPERATIONS, ""), false);

        assertCompactPreview(reply, "batch");
    }

    @Test
    public void shouldAnswerInCompactFormAndStoreFullData_whenTheLargeCallAwaitsApproval() {
        giveEveryRelationshipALongName();
        approvalMode = true;
        Map<String, Object> reply = bulk(relationshipUpdates(MAX_OPERATIONS, ""), false);

        assertCompactPreview(reply, "proposal");
        assertStoredProposalIsFull();
    }

    /**
     * The largest call as it is most often made. Creating a relationship asks Archi's relationship rules,
     * which load only inside OSGi; off it the three modes above cover the same shape with updates.
     */
    @Test
    public void shouldAnswerInCompactForm_when150RelationshipsAreCreated_inEachMode() {
        try {
            // A create whose type and ends an existing relationship has answers with that one, so each call
            // pairs the actors at a distance not used before.
            assertCompactRelationships(bulk(relationshipCreates("", 2), false), "create-relationship");
            assertEquals("every operation really created one", 2 * MAX_OPERATIONS, relationshipCount());
            dispatcher.beginBatch(SESSION, "large");
            assertCompactPreview(bulk(relationshipCreates(LONG_NAME, 3), false), "batch");
            dispatcher.endBatch(SESSION, false);
            approvalMode = true;
            assertCompactPreview(bulk(relationshipCreates(LONG_NAME, 4), false), "proposal");
            assertStoredProposalIsFull();
        } catch (ExceptionInInitializerError | NoClassDefFoundError e) {
            Assume.assumeTrue("needs OSGi: Archi's relationship rules load from its bundle", false);
        }
    }

    // ---- the boundary ------------------------------------------------------------------------------

    @Test
    public void shouldAnswerInFull_whenTheReplyIsJustUnderOrAtTheLimit_andCompactOneCharacterLater() {
        int base = measured(bulk(documentationOfTotalLength(0), false));
        assertTrue("fixture: the reply without documentation is small, was " + base, base < LIMIT);

        for (int size : new int[] {LIMIT - 1, LIMIT}) {
            Map<String, Object> reply = bulk(documentationOfTotalLength(size - base), false);
            assertEquals("fixture: the reply must be measured at the size aimed for", size, measured(reply));
            assertEquals(Boolean.FALSE, meta(reply).get("isTruncated"));
            for (Map<String, Object> row : rows(reply, "operations")) {
                assertEquals(Set.of("index", "tool", "action", "entityId", "entityType", "entityName",
                        "effectiveElement"), row.keySet());
            }
        }

        assertCompact(bulk(documentationOfTotalLength(LIMIT + 1 - base), false), 40);
    }

    // ---- what is never left out --------------------------------------------------------------------

    @Test
    public void shouldReportTheFailureInFull_whenOneOperationOfALargeCallFails() {
        List<Map<String, Object>> operations = relationshipUpdates(MAX_OPERATIONS, "");
        operations.set(70, op("update-relationship", "id", "no-such-relationship", "name", "x"));
        Map<String, Object> reply = bulk(operations, true);

        assertTrue("was " + wire.length(), wire.length() <= LIMIT);
        assertEquals(Boolean.TRUE, meta(reply).get("isTruncated"));
        assertEquals(MAX_OPERATIONS, meta(reply).get("totalCount"));
        assertEquals(MAX_OPERATIONS - 1, rows(reply, "succeeded").size());
        List<Map<String, Object>> failed = rows(reply, "failed");
        assertEquals(1, failed.size());
        assertEquals(70, failed.get(0).get("index"));
        assertTrue(String.valueOf(failed), String.valueOf(failed.get(0)).contains("no-such-relationship"));

        // The same failure in a reply nothing was left out of reads the same, its index aside.
        Map<String, Object> small = bulk(List.of(operations.get(0), operations.get(70)), true);
        Map<String, Object> expected = new LinkedHashMap<>(rows(small, "failed").get(0));
        expected.put("index", 70);
        assertEquals(expected.keySet(), failed.get(0).keySet());
        assertEquals(String.valueOf(expected).replaceAll("index \\d+", "index N"),
                String.valueOf(failed.get(0)).replaceAll("index \\d+", "index N"));
    }

    @Test
    public void shouldKeepTheSkippedOperationsFullRowAndReason_whenOneOperationOfALargeCallDeclines() {
        IFolder folder = factory.createFolder();
        folder.setName("Filled first");
        folder.setId("folder-filled");
        model.getFolder(FolderType.BUSINESS).getFolders().add(folder);
        List<Map<String, Object>> operations = relationshipUpdates(MAX_OPERATIONS - 2, "");
        operations.add(op("create-element", "type", "BusinessActor", "name", "Occupant",
                "folderId", "folder-filled"));
        operations.add(op("delete-folder", "folderId", "folder-filled"));

        Map<String, Object> reply = bulk(operations, false);

        assertCompact(reply, MAX_OPERATIONS);
        List<?> reasons = (List<?>) result(reply).get("skippedOperations");
        assertEquals(1, reasons.size());
        assertTrue(String.valueOf(reasons), String.valueOf(reasons.get(0)).contains("Filled first"));
        Map<String, Object> declined = rows(reply, "operations").get(MAX_OPERATIONS - 1);
        assertEquals("Folder", declined.get("entityType"));
        assertEquals("Filled first", declined.get("entityName"));
        assertNotNull(declined.get("deletion"));
        assertEquals("its neighbour is still compact", COMPACT_ROW,
                rows(reply, "operations").get(MAX_OPERATIONS - 2).keySet());
    }

    /** After a failure a row's place in the list is no longer its operation's index. */
    @Test
    public void shouldKeepTheDeclinedRowWhole_byItsIndex_whenAnEarlierOperationFailed() {
        IFolder folder = factory.createFolder();
        folder.setName("Filled first");
        folder.setId("folder-filled");
        model.getFolder(FolderType.BUSINESS).getFolders().add(folder);
        List<Map<String, Object>> operations = relationshipUpdates(MAX_OPERATIONS, "");
        operations.set(3, op("update-relationship", "id", "no-such-relationship", "name", "x"));
        operations.set(70, op("create-element", "type", "BusinessActor", "name", "Occupant",
                "folderId", "folder-filled"));
        operations.set(71, op("delete-folder", "folderId", "folder-filled"));

        Map<String, Object> reply = bulk(operations, true);

        assertEquals(Boolean.TRUE, meta(reply).get("isTruncated"));
        assertEquals(3, rows(reply, "failed").get(0).get("index"));
        Map<Object, Map<String, Object>> byIndex = new LinkedHashMap<>();
        rows(reply, "succeeded").forEach(row -> byIndex.put(row.get("index"), row));
        assertEquals(MAX_OPERATIONS - 1, byIndex.size());
        Map<String, Object> declined = byIndex.get(71);
        assertEquals("delete-folder", declined.get("tool"));
        assertEquals("Folder", declined.get("entityType"));
        assertEquals("Filled first", declined.get("entityName"));
        assertNotNull(declined.get("deletion"));
        assertEquals(COMPACT_ROW, byIndex.get(70).keySet());
        assertEquals(COMPACT_ROW, byIndex.get(72).keySet());
    }

    @Test
    public void shouldKeepEveryDeletionReport_evenPastTheLimit_whenDeletesCascade() {
        String longName = "d".repeat(150);
        for (int i = 0; i < MAX_OPERATIONS; i++) {
            element(i).setName(longName + i);
        }
        List<Map<String, Object>> operations = new ArrayList<>();
        for (int i = 0; i < MAX_OPERATIONS; i++) {
            operations.add(op("delete-element", "elementId", "actor-" + i));
        }

        Map<String, Object> reply = bulk(operations, false);

        assertTrue("fixture: the reports alone must pass the limit, was " + wire.length(), wire.length() > LIMIT);
        assertEquals(Boolean.TRUE, meta(reply).get("isTruncated"));
        List<Map<String, Object>> rows = rows(reply, "operations");
        assertEquals(MAX_OPERATIONS, rows.size());
        for (int i = 0; i < MAX_OPERATIONS; i++) {
            assertEquals(Set.of("index", "tool", "action", "entityId", "deletion"), rows.get(i).keySet());
            Map<?, ?> deletion = (Map<?, ?>) rows.get(i).get("deletion");
            assertEquals("actor-" + i, deletion.get("id"));
            assertEquals(longName + i, deletion.get("name"));
            assertEquals("BusinessActor", deletion.get("type"));
            assertTrue("the delete took a relationship with it, or this proves nothing: " + deletion,
                    i == MAX_OPERATIONS - 1 || (int) deletion.get("relationshipsRemoved") >= 1);
            assertEquals(0, deletion.get("viewReferencesRemoved"));
            assertEquals(0, deletion.get("viewConnectionsRemoved"));
        }
        assertFalse("there were no notices to cut: " + steps(reply), steps(reply).contains("Notices"));
    }

    // ---- notices -----------------------------------------------------------------------------------

    @Test
    public void shouldKeepNoticesComplete_whenTheCompactReplyFits() {
        place("actor-0");
        List<Map<String, Object>> operations = relationshipUpdates(MAX_OPERATIONS - 1, "");
        operations.add(op("set-view-label-expression", "viewId", "view-1",
                "labelExpression", "${property:Owner}"));

        Map<String, Object> reply = bulk(operations, false);

        assertCompact(reply, MAX_OPERATIONS);
        Map<String, Object> row = rows(reply, "operations").get(MAX_OPERATIONS - 1);
        assertEquals(1, row.get("appliedCount"));
        assertEquals(0, row.get("skippedCount"));
        Map<?, ?> warning = (Map<?, ?>) ((List<?>) row.get("structuredWarnings")).get(0);
        assertEquals("LABEL_EXPRESSION_PROPERTY_MISSING", warning.get("code"));
        assertTrue(String.valueOf(warning), String.valueOf(warning.get("message")).contains("Owner"));
        assertFalse("no notice was cut: " + steps(reply), steps(reply).contains("Notices"));
    }

    @Test
    public void shouldCutNoticesToCodesIdsAndCounts_whenTheCompactReplyIsStillTooLarge() {
        place("actor-0");
        List<Map<String, Object>> operations = new ArrayList<>();
        for (int i = 0; i < 100; i++) {
            operations.add(op("set-view-label-expression", "viewId", "view-1", "labelExpression",
                    "${property:Owner}${property:Steward}${property:Cost}"));
        }

        Map<String, Object> reply = bulk(operations, false);

        assertCompact(reply, 100);
        for (Map<String, Object> row : rows(reply, "operations")) {
            assertEquals(1, row.get("appliedCount"));
            List<?> warnings = (List<?>) row.get("structuredWarnings");
            assertEquals("one entry per code", 1, warnings.size());
            Map<?, ?> warning = (Map<?, ?>) warnings.get(0);
            assertEquals("LABEL_EXPRESSION_PROPERTY_MISSING", warning.get("code"));
            assertEquals(3, warning.get("count"));
            assertFalse(warning.containsKey("message"));
        }
        assertTrue("says the notices were cut: " + steps(reply), steps(reply).contains("Notices"));
    }

    // ---- fixture -----------------------------------------------------------------------------------

    private void assertCompact(Map<String, Object> reply, int operations) {
        assertTrue("the reply must fit, was " + wire.length(), wire.length() <= LIMIT);
        assertEquals(Boolean.TRUE, meta(reply).get("isTruncated"));
        assertEquals(operations, meta(reply).get("totalCount"));
        List<Map<String, Object>> rows = rows(reply, "operations");
        assertEquals("every operation keeps a row", operations, rows.size());
        for (int i = 0; i < operations; i++) {
            assertEquals(i, rows.get(i).get("index"));
            assertTrue(String.valueOf(rows.get(i)), rows.get(i).keySet().containsAll(COMPACT_ROW));
        }
    }

    private void assertCompactRelationships(Map<String, Object> reply, String tool) {
        assertCompact(reply, MAX_OPERATIONS);
        List<Map<String, Object>> rows = rows(reply, "operations");
        for (int i = 0; i < MAX_OPERATIONS; i++) {
            Map<String, Object> row = rows.get(i);
            assertEquals(COMPACT_ROW, row.keySet());
            assertEquals(tool, row.get("tool"));
            assertTrue("row " + i + " names its relationship: " + row,
                    ArchimateModelUtils.getObjectByID(model, (String) row.get("entityId"))
                            instanceof IArchimateRelationship);
        }
        assertTrue("says what was left out: " + steps(reply), steps(reply).contains("effectiveRelationship"));
        assertTrue("says how to read it: " + steps(reply), steps(reply).contains("get-relationships"));
    }

    /** Queued or awaiting approval: {@code mode} is the sibling that says so. */
    private void assertCompactPreview(Map<String, Object> reply, String mode) {
        assertCompact(reply, MAX_OPERATIONS);
        assertNotNull(result(reply).get(mode));
        rows(reply, "operations").forEach(row -> assertEquals(COMPACT_ROW, row.keySet()));
        assertTrue("nothing can be read before the changes are applied: " + steps(reply),
                steps(reply).contains("once the changes are applied"));
    }

    private void assertStoredProposalIsFull() {
        Object stored = dispatcher.getPendingProposalDtos(SESSION).get(0).proposedChanges().get("operations");
        assertEquals(MAX_OPERATIONS, ((List<?>) stored).size());
        for (Object row : (List<?>) stored) {
            assertTrue("the card keeps names, types and ends: " + row,
                    ((Map<?, ?>) row).keySet().containsAll(Set.of("name", "type", "source", "target")));
        }
    }

    /** A preview names a relationship as it was when the call was prepared. */
    private void giveEveryRelationshipALongName() {
        for (Object each : model.getFolder(FolderType.RELATIONS).getElements()) {
            ((IArchimateRelationship) each).setName(LONG_NAME);
        }
    }

    private static List<Map<String, Object>> relationshipUpdates(int count, String namePrefix) {
        List<Map<String, Object>> operations = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            operations.add(op("update-relationship", "id", "id-relationship-of-realistic-length-" + i,
                    "name", namePrefix + "renamed " + i));
        }
        return operations;
    }

    private static List<Map<String, Object>> relationshipCreates(String namePrefix, int distance) {
        List<Map<String, Object>> operations = new ArrayList<>();
        for (int i = 0; i < MAX_OPERATIONS; i++) {
            operations.add(op("create-relationship", "type", "AssociationRelationship", "name",
                    namePrefix + "flow " + i, "sourceId", "actor-" + i,
                    "targetId", "actor-" + (i + distance) % MAX_OPERATIONS));
        }
        return operations;
    }

    private int relationshipCount() {
        return model.getFolder(FolderType.RELATIONS).getElements().size();
    }

    /** Forty documentation updates carrying {@code total} characters between them, each on the wire once. */
    private static List<Map<String, Object>> documentationOfTotalLength(int total) {
        List<Map<String, Object>> operations = new ArrayList<>();
        for (int i = 0; i < 40; i++) {
            int length = total / 40 + (i < total % 40 ? 1 : 0);
            operations.add(op("update-element", "id", "actor-" + i, "documentation", "D" + "x".repeat(length)));
        }
        return operations;
    }

    /** The size the server holds to the limit: the reply as sent, with the duration at its set-aside width. */
    private int measured(Map<String, Object> reply) {
        return wire.length() - String.valueOf(meta(reply).get("durationMs")).length() + DURATION_DIGITS;
    }

    private void actor(int i) {
        IArchimateElement actor = factory.createBusinessActor();
        actor.setId("actor-" + i);
        actor.setName("Actor " + i);
        model.getFolder(FolderType.BUSINESS).getElements().add(actor);
    }

    private IArchimateElement element(int i) {
        return (IArchimateElement) ArchimateModelUtils.getObjectByID(model, "actor-" + i);
    }

    private void place(String elementId) {
        accessor.addToView(SESSION, "view-1", elementId, 10, 10, 120, 55, false, null, null, null);
    }

    private static Map<String, Object> op(String tool, Object... keysAndValues) {
        Map<String, Object> params = new LinkedHashMap<>();
        for (int i = 0; i < keysAndValues.length; i += 2) {
            params.put((String) keysAndValues[i], keysAndValues[i + 1]);
        }
        return Map.of("tool", tool, "params", params);
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> bulk(List<Map<String, Object>> operations, boolean continueOnError) {
        McpSchema.CallToolResult answer = registry.getToolSpecifications().stream()
                .filter(spec -> "bulk-mutate".equals(spec.tool().name())).findFirst().orElseThrow()
                .callHandler().apply(null, new McpSchema.CallToolRequest("bulk-mutate",
                        Map.of("operations", operations, "continueOnError", continueOnError)));
        wire = ((McpSchema.TextContent) answer.content().get(0)).text();
        try {
            Map<String, Object> reply = JSON.readValue(wire, Map.class);
            assertFalse("the call must succeed: " + reply.get("error"), reply.containsKey("error"));
            return reply;
        } catch (IOException e) {
            throw new AssertionError(e);
        }
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> meta(Map<String, Object> reply) {
        return (Map<String, Object>) reply.get("_meta");
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> result(Map<String, Object> reply) {
        return (Map<String, Object>) reply.get("result");
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> rows(Map<String, Object> reply, String key) {
        return (List<Map<String, Object>>) result(reply).get(key);
    }

    private static String steps(Map<String, Object> reply) {
        return String.valueOf(reply.get("nextSteps"));
    }

    private static Command toPlainCompound(Command command) {
        if (command instanceof CompoundCommand compound) {
            CompoundCommand plain = new CompoundCommand(compound.getLabel());
            for (Object child : compound.getCommands()) {
                plain.add(toPlainCompound((Command) child));
            }
            return plain;
        }
        return command;
    }

    private static class StubEditorModelManager implements IEditorModelManager {
        private List<IArchimateModel> models = new ArrayList<>();
        private final List<PropertyChangeListener> listeners = new ArrayList<>();

        void setModels(List<IArchimateModel> models) { this.models = models; }

        @Override public List<IArchimateModel> getModels() { return models; }
        @Override public void addPropertyChangeListener(PropertyChangeListener listener) {
            listeners.add(listener);
        }
        @Override public void removePropertyChangeListener(PropertyChangeListener listener) {
            listeners.remove(listener);
        }
        @Override public IArchimateModel createNewModel() { return null; }
        @Override public void registerModel(IArchimateModel m) {}
        @Override public IArchimateModel openModel(File file) { return null; }
        @Override public void openModel(IArchimateModel m) {}
        @Override public IArchimateModel loadModel(File file) { return null; }
        @Override public IArchimateModel load(File file) throws IOException { return null; }
        @Override public boolean closeModel(IArchimateModel m) throws IOException { return false; }
        @Override public boolean closeModel(IArchimateModel m, boolean askSave) throws IOException { return false; }
        @Override public boolean isModelLoaded(File file) { return false; }
        @Override public boolean isModelDirty(IArchimateModel m) { return false; }
        @Override public boolean saveModel(IArchimateModel m) throws IOException { return false; }
        @Override public boolean saveModelAs(IArchimateModel m) throws IOException { return false; }
        @Override public void saveState() throws IOException {}
        @Override public void firePropertyChange(Object src, String p, Object oldV, Object newV) {}
    }
}
