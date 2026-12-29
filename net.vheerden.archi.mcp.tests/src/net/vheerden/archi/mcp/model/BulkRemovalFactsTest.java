package net.vheerden.archi.mcp.model;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.eclipse.gef.commands.Command;
import org.eclipse.gef.commands.CommandStack;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import com.archimatetool.model.FolderType;
import com.archimatetool.model.IArchimateDiagramModel;
import com.archimatetool.model.IArchimateElement;
import com.archimatetool.model.IArchimateFactory;
import com.archimatetool.model.IArchimateModel;
import com.archimatetool.model.IArchimateRelationship;
import com.archimatetool.model.IConnectable;
import com.archimatetool.model.IDiagramModelArchimateConnection;
import com.archimatetool.model.IProfile;
import com.archimatetool.model.util.ArchimateModelUtils;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;

import io.modelcontextprotocol.spec.McpSchema;
import net.vheerden.archi.mcp.handlers.HandlerRegistrar;
import net.vheerden.archi.mcp.handlers.SearchHandler;
import net.vheerden.archi.mcp.registry.CommandRegistry;
import net.vheerden.archi.mcp.response.ResponseFormatter;
import net.vheerden.archi.mcp.session.SessionManager;

/**
 * What a removal took with it, on the row of a {@code bulk-mutate} reply. A removed thing cannot be
 * read again, so the reply is the only account of it, and it has to name what this operation took: an
 * operation is prepared before the ones ahead of it have run, and one of those can take part of it first.
 *
 * <p>Read off the bytes the registered tool answers, because a row is copied onto the wire key by key.</p>
 */
public class BulkRemovalFactsTest {

    private static final String SESSION = "default";
    private static final String VIEW = "view-1";

    private final IArchimateFactory factory = IArchimateFactory.eINSTANCE;
    private IArchimateModel model;
    private MutationDispatcher dispatcher;
    private ArchiModelAccessorImpl accessor;
    private CommandRegistry registry;
    private final CommandStack stack = new CommandStack();
    private boolean approvalMode;

    private String group;
    private String first;
    private String second;
    private String outside;

    /** A group holding two boxes joined to each other and to one outside it. */
    @Before
    public void setUp() {
        model = factory.createArchimateModel();
        model.setId("model-1");
        model.setDefaults();
        IArchimateDiagramModel view = factory.createArchimateDiagramModel();
        view.setId(VIEW);
        view.setName("View");
        model.getFolder(FolderType.DIAGRAMS).getElements().add(view);
        for (String id : List.of("a", "b", "c")) {
            IArchimateElement actor = factory.createBusinessActor();
            actor.setId(id);
            actor.setName(id);
            model.getFolder(FolderType.BUSINESS).getElements().add(actor);
        }
        AutoRouteArmFixture.StubEditorModelManager models = new AutoRouteArmFixture.StubEditorModelManager();
        models.setModels(List.of(model));
        dispatcher = new MutationDispatcher(() -> model) {
            @Override
            public void dispatchImmediate(Command command) {
                stack.execute(ApprovalStalenessFixture.toPlainCompound(command));
            }

            @Override
            protected void dispatchCommand(Command command) {
                stack.execute(ApprovalStalenessFixture.toPlainCompound(command));
            }
        };
        approvalMode = false;
        dispatcher.setApprovalModeProvider(() -> approvalMode);
        accessor = new ArchiModelAccessorImpl(models, dispatcher);
        registry = new CommandRegistry();
        HandlerRegistrar.registerAll(accessor, new ResponseFormatter(), registry,
                new SessionManager(SearchHandler.VALID_TYPES, SearchHandler.VALID_LAYERS));

        group = accessor.addGroupToView(SESSION, VIEW, "G", 0, 0, 500, 300, null, null, null)
                .entity().viewObjectId();
        first = place("a", 20, group);
        second = place("b", 300, group);
        outside = place("c", 700, null);
        connect("first-second", first, second);
        connect("first-outside", first, outside);
        connect("second-outside", second, outside);
    }

    @After
    public void tearDown() {
        accessor.dispose();
    }

    @Test
    public void removeFromView_namesOnlyWhatThisOperationTook() throws Exception {
        List<Map<String, Object>> rows = rows(op("remove-from-view", "viewId", VIEW, "viewObjectId", first),
                op("remove-from-view", "viewId", VIEW, "viewObjectId", group));

        assertEquals(List.of("first-second", "first-outside"), rows.get(0).get("cascadeRemovedConnectionIds"));
        assertFalse("nothing was nested in it: " + rows.get(0),
                rows.get(0).containsKey("cascadeRemovedViewObjectIds"));
        assertEquals("the box the first operation took is not this one's", List.of(second),
                rows.get(1).get("cascadeRemovedViewObjectIds"));
        assertEquals(List.of("second-outside"), rows.get(1).get("cascadeRemovedConnectionIds"));
    }

    @Test
    public void removeFromView_alone_namesWhatTheStandaloneToolNames() throws Exception {
        Map<String, Object> row = rows(op("remove-from-view", "viewId", VIEW, "viewObjectId", group)).get(0);
        stack.undo();
        Map<String, Object> standalone = result(call("remove-from-view",
                Map.of("viewId", VIEW, "viewObjectId", group)));

        assertEquals(List.of(first, second), row.get("cascadeRemovedViewObjectIds"));
        for (String field : List.of("cascadeRemovedViewObjectIds", "cascadeRemovedConnectionIds")) {
            assertEquals(field, standalone.get(field), row.get(field));
        }
    }

    /** A box taken off with its group is off the view already, so removing it takes nothing more. */
    @Test
    public void removeFromView_ofABoxItsGroupTookAlong_namesNothing() throws Exception {
        Map<String, Object> row = rows(op("remove-from-view", "viewId", VIEW, "viewObjectId", group),
                op("remove-from-view", "viewId", VIEW, "viewObjectId", first)).get(1);

        assertFalse(String.valueOf(row), row.containsKey("cascadeRemovedConnectionIds"));
        assertFalse(String.valueOf(row), row.containsKey("cascadeRemovedViewObjectIds"));
    }

    @Test
    public void removeFromView_ofAConnection_namesTheConnectionOnIt() throws Exception {
        connectEnds("on-it", (IConnectable) byId("first-second"), (IConnectable) byId(outside));
        Map<String, Object> row = rows(
                op("remove-from-view", "viewId", VIEW, "viewObjectId", "first-second")).get(0);
        assertEquals(List.of("on-it"), row.get("cascadeRemovedConnectionIds"));
    }

    @Test
    public void clearView_countsWhatItTook() throws Exception {
        List<Map<String, Object>> rows = rows(op("remove-from-view", "viewId", VIEW, "viewObjectId", first),
                op("clear-view", "viewId", VIEW), op("clear-view", "viewId", VIEW));

        assertEquals("the group and the box outside it", 2, rows.get(1).get("elementsRemoved"));
        assertEquals(1, rows.get(1).get("nonArchimateObjectsRemoved"));
        assertEquals("second-outside, the only one the removal left", 1, rows.get(1).get("connectionsRemoved"));
        for (String count : List.of("elementsRemoved", "nonArchimateObjectsRemoved", "connectionsRemoved")) {
            assertEquals("the view was empty by then: " + count, 0, rows.get(2).get(count));
        }
    }

    @Test
    public void deleteSpecialization_countsTheConceptsItCleared() throws Exception {
        IProfile profile = specialize("Partner", "a", "b");

        Map<String, Object> row = rows(op("update-element", "id", "a", "specialization", ""),
                op("delete-specialization", "name", "Partner", "conceptType", "BusinessActor", "force", true)).get(1);

        assertFalse("fixture: the specialization is gone", model.getProfiles().contains(profile));
        assertEquals("the first operation cleared one of the two", 1, row.get("clearedFromConcepts"));
    }

    /** A concept given the specialization earlier in the call is cleared too, though no prepare saw it. */
    @Test
    public void deleteSpecialization_countsAConceptThatGotItEarlierInTheCall() throws Exception {
        specialize("Partner", "a");
        Map<String, Object> row = rows(op("update-element", "id", "b", "specialization", "Partner"),
                op("delete-specialization", "name", "Partner", "conceptType", "BusinessActor", "force", true)).get(1);
        assertEquals(2, row.get("clearedFromConcepts"));
    }

    @Test
    public void deleteSpecialization_thatDeclined_reportsNoCount() throws Exception {
        IProfile profile = specialize("Partner");
        Map<String, Object> row = rows(op("update-element", "id", "b", "specialization", "Partner"),
                op("delete-specialization", "name", "Partner", "conceptType", "BusinessActor")).get(1);

        assertTrue("fixture: the delete declined", model.getProfiles().contains(profile));
        assertFalse(String.valueOf(row), row.containsKey("clearedFromConcepts"));
    }

    @Test
    public void addGroupToView_listsWhatTheGroupHoldsAfterTheCall() throws Exception {
        List<Map<String, Object>> rows = rows(
                op("add-group-to-view", "viewId", VIEW, "label", "New", "x", 0, "y", 500, "width", 300, "height", 200),
                op("add-to-view", "viewId", VIEW, "elementId", "a", "parentViewObjectId", "$0.id",
                        "x", 10, "y", 30, "width", 120, "height", 55),
                op("add-group-to-view", "viewId", VIEW, "label", "Empty", "x", 400, "y", 500, "width", 90, "height", 90));

        assertEquals(List.of(rows.get(1).get("entityId")), rows.get(0).get("childViewObjectIds"));
        assertEquals("an empty group says so, as the standalone tool does", List.of(),
                rows.get(2).get("childViewObjectIds"));
    }

    @Test
    public void addGroupToView_removedAgainInTheCall_listsNothing() throws Exception {
        Map<String, Object> row = rows(
                op("add-group-to-view", "viewId", VIEW, "label", "New", "x", 0, "y", 500, "width", 300, "height", 200),
                op("clear-view", "viewId", VIEW)).get(0);
        assertFalse(String.valueOf(row), row.containsKey("childViewObjectIds"));
    }

    /** Queued or awaiting approval, nothing has run: the row says what the prepare projects, as a deletion's does. */
    @Test
    public void aCallThatHasNotRun_carriesTheProjection() throws Exception {
        dispatcher.beginBatch(SESSION, "queue a removal");
        Map<String, Object> queued = rows(op("remove-from-view", "viewId", VIEW, "viewObjectId", group)).get(0);
        dispatcher.endBatch(SESSION, false);
        approvalMode = true;
        Map<String, Object> parked = rows(op("remove-from-view", "viewId", VIEW, "viewObjectId", group)).get(0);

        assertEquals(List.of(first, second), queued.get("cascadeRemovedViewObjectIds"));
        assertEquals(List.of(first, second), parked.get("cascadeRemovedViewObjectIds"));
    }

    /** The rest of a shortened row can be read again from the model; what a removal took cannot. */
    @Test
    public void aShortenedReply_keepsWhatWasTaken() throws Exception {
        specialize("Partner", "a");
        List<Map<String, Object>> operations = new ArrayList<>(List.of(
                op("remove-from-view", "viewId", VIEW, "viewObjectId", group),
                op("clear-view", "viewId", VIEW),
                op("delete-specialization", "name", "Partner", "conceptType", "BusinessActor", "force", true),
                op("add-group-to-view", "viewId", VIEW, "label", "New", "x", 0, "y", 0, "width", 90, "height", 90)));
        for (int i = 0; i < 20; i++) {
            operations.add(op("update-element", "id", "a", "documentation", "d".repeat(5000)));
        }
        List<Map<String, Object>> rows = rows(operations);

        assertFalse("fixture: the reply was shortened", rows.get(5).containsKey("effectiveElement"));
        assertEquals(List.of(first, second), rows.get(0).get("cascadeRemovedViewObjectIds"));
        assertEquals(3, ((List<?>) rows.get(0).get("cascadeRemovedConnectionIds")).size());
        assertEquals(1, rows.get(1).get("elementsRemoved"));
        assertEquals(0, rows.get(1).get("nonArchimateObjectsRemoved"));
        assertEquals(0, rows.get(1).get("connectionsRemoved"));
        assertEquals(1, rows.get(2).get("clearedFromConcepts"));
        assertFalse("get-view-contents reads these", rows.get(3).containsKey("childViewObjectIds"));
    }

    // ---- fixture -------------------------------------------------------------------------------------

    private String place(String elementId, int x, String parent) {
        return accessor.addToView(SESSION, VIEW, elementId, x, 40, 120, 55, false, parent, null, null)
                .entity().viewObject().viewObjectId();
    }

    private void connect(String id, String source, String target) {
        connectEnds(id, (IConnectable) byId(source), (IConnectable) byId(target));
    }

    private void connectEnds(String id, IConnectable source, IConnectable target) {
        IArchimateRelationship relationship = factory.createAssociationRelationship();
        relationship.setId("rel-" + id);
        model.getFolder(FolderType.RELATIONS).getElements().add(relationship);
        IDiagramModelArchimateConnection connection = factory.createDiagramModelArchimateConnection();
        connection.setId(id);
        connection.setArchimateRelationship(relationship);
        connection.connect(source, target);
    }

    private IProfile specialize(String name, String... elementIds) {
        IProfile profile = factory.createProfile();
        profile.setId("profile-" + name);
        profile.setName(name);
        profile.setConceptType("BusinessActor");
        model.getProfiles().add(profile);
        for (String id : elementIds) {
            ((IArchimateElement) byId(id)).getProfiles().add(profile);
        }
        return profile;
    }

    private Object byId(String id) {
        return ArchimateModelUtils.getObjectByID(model, id);
    }

    private static Map<String, Object> op(String tool, Object... params) {
        Map<String, Object> named = new java.util.LinkedHashMap<>();
        for (int i = 0; i < params.length; i += 2) {
            named.put((String) params[i], params[i + 1]);
        }
        return Map.of("tool", tool, "params", named);
    }

    @SafeVarargs
    private List<Map<String, Object>> rows(Map<String, Object>... operations) throws Exception {
        return rows(List.of(operations));
    }

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> rows(List<Map<String, Object>> operations) throws Exception {
        Map<String, Object> result = result(call("bulk-mutate", Map.of("operations", operations)));
        return (List<Map<String, Object>>) result.get("operations");
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> result(Map<String, Object> envelope) {
        assertTrue(String.valueOf(envelope), envelope.get("result") instanceof Map);
        return (Map<String, Object>) envelope.get("result");
    }

    private Map<String, Object> call(String tool, Map<String, Object> args) throws Exception {
        McpSchema.CallToolResult reply = registry.getToolSpecifications().stream()
                .filter(spec -> spec.tool().name().equals(tool)).findFirst().orElseThrow()
                .callHandler().apply(null, new McpSchema.CallToolRequest(tool, args));
        return new ObjectMapper().readValue(((McpSchema.TextContent) reply.content().get(0)).text(),
                new TypeReference<Map<String, Object>>() { });
    }
}
