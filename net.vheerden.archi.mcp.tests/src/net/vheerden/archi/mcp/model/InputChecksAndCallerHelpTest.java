package net.vheerden.archi.mcp.model;

import static net.vheerden.archi.mcp.model.EchoToolHarness.args;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import com.archimatetool.model.FolderType;
import com.archimatetool.model.IArchimateElement;
import com.archimatetool.model.IDiagramModelArchimateObject;
import com.archimatetool.model.IDiagramModelConnection;
import com.archimatetool.model.IDiagramModelGroup;
import com.archimatetool.model.IDiagramModelObject;
import com.fasterxml.jackson.databind.JsonNode;

import io.modelcontextprotocol.spec.McpSchema;
import net.vheerden.archi.mcp.response.dto.BulkOperation;

/**
 * Served-tool pins for the checks that turn a silent drop, an unbounded input or a bare refusal into
 * an answer a caller can act on, and for the four placement abilities added beside them: a label
 * expression on add-to-view, the viewpoint warning, moving a view object to another parent, and the
 * direction filter of auto-connect-view. Every call goes through the registered tool, call scope
 * included, over {@link EchoToolHarness}'s model.
 */
public class InputChecksAndCallerHelpTest {

    private EchoToolHarness h;

    @Before
    public void setUp() throws Exception {
        h = new EchoToolHarness("model-input-checks");
    }

    @After
    public void tearDown() {
        h.dispose();
    }

    // ---- type names: a correction, never a second spelling ---------------------------------------

    @Test
    public void createElement_shouldRefuseAWrongCaseType_namingTheTypeItMeant() {
        JsonNode error = h.servedError("create-element", "type", "grouping", "name", "G");
        assertEquals("INVALID_ELEMENT_TYPE", error.path("code").asText());
        assertEquals("Invalid ArchiMate element type: grouping", error.path("message").asText());
        assertEquals("Did you mean 'Grouping'?", error.path("suggestedCorrection").asText());
    }

    @Test
    public void createRelationship_shouldRefuseATypeMissingItsSuffix_namingTheTypeItMeant() {
        JsonNode error = h.servedError("create-relationship", "type", "association", "sourceId", "el-a",
                "targetId", "el-b");
        assertEquals("INVALID_RELATIONSHIP_TYPE", error.path("code").asText());
        assertEquals("Invalid ArchiMate relationship type: association", error.path("message").asText());
        assertEquals("Did you mean 'AssociationRelationship'?", error.path("suggestedCorrection").asText());
    }

    @Test
    public void autoConnectView_shouldNameTheTypeAFilterEntryMeant() {
        JsonNode error = h.servedError("auto-connect-view", "viewId", "view-source",
                "relationshipTypes", List.of("Association"));
        assertEquals("Invalid ArchiMate relationship type: Association", error.path("message").asText());
        assertEquals("Did you mean 'AssociationRelationship'?", error.path("suggestedCorrection").asText());
    }

    @Test
    public void shouldNameNoType_whenTheNameMatchesNone() {
        JsonNode error = h.servedError("create-element", "type", "Foo", "name", "F");
        assertEquals("Invalid ArchiMate element type: Foo", error.path("message").asText());
        assertTrue(error.toString(), error.path("suggestedCorrection").isMissingNode());
    }

    // ---- bulk-mutate: every defect in one round trip ---------------------------------------------

    @Test
    public void bulkCreateRelationship_shouldReportTheType_beforeAMissingEndpoint() {
        String reply = h.call("bulk-mutate", args("operations", List.of(
                op("create-element", Map.of("type", "BusinessActor", "name", "Fresh")),
                op("create-relationship", Map.of("type", "Foo", "sourceId", "$0.id", "targetId", "ghost"))))).toString();
        assertTrue(reply, reply.contains("Invalid ArchiMate relationship type: Foo"));
        assertFalse(reply, reply.contains("Target element not found"));
    }

    @Test
    public void bulkCascade_shouldAlsoReportTheOperationsOwnDefects() {
        String reply = h.call("bulk-mutate", args("operations", List.of(
                op("create-element", Map.of("type", "Foo", "name", "Broken")),
                op("create-relationship", Map.of("type", "Bar", "sourceId", "$0.id", "targetId", "el-b")),
                op("create-relationship", Map.of("type", "AssociationRelationship", "sourceId", "$0.id"))))).toString();
        assertTrue(reply, reply.contains("Back-reference $0.id unavailable"));
        assertTrue("the cascaded row names its own invalid type: " + reply,
                reply.contains("Invalid ArchiMate relationship type: Bar"));
        assertTrue("and its own missing required key: " + reply, reply.contains("'targetId'"));
    }

    @Test
    public void bulkOperationName_shouldBeRefusedPastSixtyFourCharacters_withoutRepeatingItWhole() {
        String name = "a".repeat(65);
        String reply = h.call("bulk-mutate", args("operations", List.of(
                opAs("create-element", Map.of("type", "BusinessActor", "name", "Named"), name)))).toString();
        assertTrue(reply, reply.contains("at most 64 characters"));
        assertTrue(reply, reply.contains("'" + "a".repeat(64) + "…'"));
        assertFalse("the whole name is not echoed: " + reply, reply.contains(name));
    }

    @Test
    public void bulkOperationName_ofSixtyFourCharacters_shouldStillBeAccepted() {
        String name = "b".repeat(64);
        JsonNode reply = h.call("bulk-mutate", args("operations", List.of(
                opAs("create-element", Map.of("type", "BusinessActor", "name", "Named"), name),
                op("add-to-view", Map.of("viewId", "view-source", "elementId", "$" + name + ".id",
                        "x", 40, "y", 300)))));
        assertFalse(reply.toString(), reply.path("isError").asBoolean());
    }

    @Test
    public void bulkUnsupportedTool_shouldListTheToolsInTheirPublishedOrder() {
        String ordered = String.valueOf(BulkOperation.SUPPORTED_TOOLS_ORDERED);
        String unsupported = h.call("bulk-mutate", args("operations", List.of(
                op("search-elements", Map.of("query", "x"))))).toString();
        assertTrue(unsupported, unsupported.contains(ordered));
        String missingTool = h.call("bulk-mutate", args("operations", List.of(
                Map.of("params", Map.of("name", "x"))))).toString();
        assertTrue(missingTool, missingTool.contains(ordered));
    }

    // ---- bounded inputs ------------------------------------------------------------------------

    @Test
    public void applyPositions_shouldRefuseAnOversizedPayload_beforeReadingAnEntry() {
        List<Object> positions = new ArrayList<>();
        positions.add("not an entry"); // a parse would refuse this first; the count is checked before it
        for (int i = 1; i < 10001; i++) {
            positions.add(Map.of("viewObjectId", "ghost-" + i));
        }
        JsonNode error = h.servedError("apply-positions", "viewId", "view-source", "positions", positions);
        assertEquals("INVALID_PARAMETER", error.path("code").asText());
        assertEquals("Layout operation count (10001) exceeds maximum (10000)", error.path("message").asText());
    }

    @Test
    public void mergeElements_shouldRefuseMoreClustersThanTheLimit() {
        List<Object> merges = new ArrayList<>();
        for (int i = 0; i < 1001; i++) {
            merges.add(Map.of("targetId", "t" + i, "sourceIds", List.of("s" + i)));
        }
        JsonNode error = h.servedError("merge-elements", "merges", merges);
        assertEquals("INVALID_PARAMETER", error.path("code").asText());
        assertTrue(error.toString(), error.path("message").asText().contains("at most 1000"));
        McpSchema.Tool tool = h.registry().getToolSpecifications().stream()
                .filter(s -> s.tool().name().equals("merge-elements")).findFirst().orElseThrow().tool();
        @SuppressWarnings("unchecked")
        Map<String, Object> mergesSchema = (Map<String, Object>) tool.inputSchema().properties().get("merges");
        assertEquals(1000, mergesSchema.get("maxItems"));
    }

    // ---- silent drops --------------------------------------------------------------------------

    @Test
    public void createElement_shouldRefuseABlankSourceKey_andWriteNothing() {
        for (String key : List.of("", " ")) {
            int before = h.f.model.getFolder(FolderType.BUSINESS).getElements().size();
            JsonNode error = h.servedError("create-element", "type", "BusinessActor", "name", "Sourced",
                    "source", Map.of(key, "v"));
            assertEquals("INVALID_PARAMETER", error.path("code").asText());
            assertTrue(error.toString(), error.path("message").asText().contains("is blank"));
            assertEquals("nothing written", before, h.f.model.getFolder(FolderType.BUSINESS).getElements().size());
        }
    }

    @Test
    public void searchElements_shouldRefuseABlankOrNullExcludeEntry_namingItsIndex() {
        JsonNode blank = h.servedError("search-elements", "query", "el", "exclude", List.of("type", ""));
        assertTrue(blank.toString(), blank.path("message").asText().startsWith("exclude[1] must name a field"));
        JsonNode nul = h.servedError("search-elements", "query", "el", "exclude", Arrays.asList((Object) null));
        assertTrue(nul.toString(), nul.path("message").asText().startsWith("exclude[0] must name a field"));
    }

    @Test
    public void getFolders_shouldRefuseAFieldItsResultsNeverCarry_listingItsOwn() {
        JsonNode error = h.servedError("get-folders", "exclude", List.of("documentation"));
        assertEquals("INVALID_PARAMETER", error.path("code").asText());
        assertTrue(error.toString(), error.path("message").asText().startsWith("Invalid exclude field: 'documentation'"));
        assertEquals("Valid exclude fields: type", error.path("suggestedCorrection").asText());
    }

    @Test
    public void getViewContents_shouldRefuseATopLevelFieldItNeverStrips() {
        JsonNode error = h.servedError("get-view-contents", "viewId", "view-source", "exclude", List.of("viewpointType"));
        assertTrue(error.toString(), error.path("message").asText().startsWith("Invalid exclude field: 'viewpointType'"));
    }

    @Test
    public void excludeSchemas_shouldNameOnlyTheFieldsEachToolStrips() {
        assertEquals("Fields to exclude from folder data. Applied after fields preset. Valid values: type. "
                + "Note: id and name cannot be excluded.", excludeDescription("get-folders"));
        assertEquals("Fields to exclude from relationship data. Applied after fields preset. Valid values: "
                + "documentation, properties, specialization, type. Note: id and name cannot be excluded.",
                excludeDescription("search-relationships"));
        assertTrue(excludeDescription("set-session-filter"), excludeDescription("set-session-filter")
                .contains("visualMetadata"));
    }

    @Test
    public void shouldStillAcceptAFieldTheToolStrips() {
        JsonNode reply = h.call("get-element", args("id", "el-a", "exclude", List.of("type")));
        assertFalse(reply.toString(), reply.path("isError").asBoolean());
    }

    @Test
    public void modelId_ofTheWrongKind_shouldBeNamedByItsJsonKind() {
        assertEquals("modelId must be the id of an open model, as a non-empty string; got an array",
                h.message("get-views", "modelId", List.of()));
        assertEquals("modelId must be the id of an open model, as a non-empty string; got an object",
                h.message("get-views", "modelId", Map.of()));
        assertEquals("modelId must be the id of an open model, as a non-empty string; got a number",
                h.message("get-views", "modelId", 5));
    }

    // ---- add-to-view: label expression, viewpoint warning ------------------------------------------

    @Test
    public void addToView_shouldStoreALabelExpression_andReadItBack() {
        IArchimateElement c = h.f.element("el-c");
        JsonNode reply = h.success("add-to-view", "viewId", "view-source", "elementId", c.getId(),
                "x", 40, "y", 300, "labelExpression", "${name}");
        JsonNode viewObject = reply.path("result").path("viewObject");
        assertEquals("${name}", viewObject.path("labelExpression").asText());
        IDiagramModelObject placed = find(viewObject.path("viewObjectId").asText());
        assertEquals("${name}", placed.getFeatures().getString("labelExpression", null));
    }

    @Test
    public void addToView_shouldWarnOfAPropertyTheExpressionReadsAndTheElementLacks() {
        IArchimateElement c = h.f.element("el-c");
        JsonNode reply = h.success("add-to-view", "viewId", "view-source", "elementId", c.getId(),
                "x", 40, "y", 300, "labelExpression", "${property:Owner}");
        String warnings = reply.path("result").path("structuredWarnings").toString();
        assertTrue(reply.toString(), warnings.contains("LABEL_EXPRESSION_PROPERTY_MISSING"));
    }

    @Test
    public void bulkAddToView_shouldAcceptALabelExpressionToo() {
        IArchimateElement c = h.f.element("el-c");
        JsonNode reply = h.call("bulk-mutate", args("operations", List.of(op("add-to-view",
                Map.of("viewId", "view-source", "elementId", c.getId(), "x", 40, "y", 300,
                        "labelExpression", "${name}")))));
        assertFalse(reply.toString(), reply.path("isError").asBoolean());
        IDiagramModelArchimateObject placed = occurrenceOf(c);
        assertEquals("${name}", placed.getFeatures().getString("labelExpression", null));
    }

    @Test
    public void addToView_shouldWarnButPlace_whenTheViewpointDoesNotAllowTheType() {
        h.f.view.setViewpoint("business_process_cooperation");
        IArchimateElement node = h.f.factory.createNode();
        node.setId("node-1");
        node.setName("node-1");
        h.f.model.getFolder(FolderType.TECHNOLOGY).getElements().add(node);

        JsonNode reply = h.success("add-to-view", "viewId", "view-source", "elementId", "node-1", "x", 40, "y", 300);

        JsonNode warnings = reply.path("result").path("structuredWarnings");
        assertTrue(reply.toString(), warnings.toString().contains("VIEWPOINT_DISALLOWS_ELEMENT"));
        assertTrue(warnings.toString(), warnings.toString().contains("Node"));
        assertTrue(warnings.toString(), warnings.toString().contains("business_process_cooperation"));
        assertNotNull("placed anyway", occurrenceOf(node));
    }

    @Test
    public void addToView_shouldNotWarn_forAViewWithoutViewpointOrAnAlwaysAllowedType() {
        IArchimateElement node = h.f.factory.createNode();
        node.setId("node-1");
        h.f.model.getFolder(FolderType.TECHNOLOGY).getElements().add(node);
        JsonNode free = h.success("add-to-view", "viewId", "view-source", "elementId", "node-1", "x", 40, "y", 300);
        assertFalse(free.toString(), free.toString().contains("VIEWPOINT_DISALLOWS_ELEMENT"));

        h.f.view.setViewpoint("business_process_cooperation");
        for (IArchimateElement always : List.of(h.f.factory.createJunction(), h.f.factory.createGrouping())) {
            always.setId("always-" + always.eClass().getName());
            h.f.model.getFolder(FolderType.OTHER).getElements().add(always);
            JsonNode reply = h.success("add-to-view", "viewId", "view-source", "elementId", always.getId(),
                    "x", 40, "y", 400);
            assertFalse(reply.toString(), reply.toString().contains("VIEWPOINT_DISALLOWS_ELEMENT"));
        }
    }

    // ---- update-view-object: another parent ----------------------------------------------------

    @Test
    public void updateViewObject_shouldMoveAConnectedObjectBetweenGroupsAndOntoTheView_andOneUndoRestoresIt() {
        IDiagramModelGroup groupA = h.f.group(h.f.view, "group-a", 0, 200, 300, 200);
        IDiagramModelGroup groupB = h.f.group(h.f.view, "group-b", 400, 200, 300, 200);
        IArchimateElement c = h.f.element("el-c");
        IDiagramModelArchimateObject voC = h.f.object(groupA, "vo-c", c, 20, 30, 120, 60);
        IDiagramModelConnection conn = h.f.archimateConnection("conn-ac",
                h.f.relationship("rel-ac", h.f.element("el-a"), c), find("vo-a"), voC);

        JsonNode toB = h.success("update-view-object", "viewObjectId", "vo-c", "parentViewObjectId", "group-b",
                "x", 10, "y", 20).path("result");
        assertSame(groupB, voC.eContainer());
        assertEquals("group-b", toB.path("parentViewObjectId").asText());
        assertEquals(10, voC.getBounds().getX());
        assertEquals(20, voC.getBounds().getY());
        assertEquals(10, toB.path("x").asInt());
        assertEquals(20, toB.path("y").asInt());
        assertSame("the connection is kept", voC, conn.getTarget());
        assertTrue(voC.getTargetConnections().contains(conn));

        JsonNode toView = h.success("update-view-object", "viewObjectId", "vo-c", "parentViewObjectId",
                "view-source").path("result");
        assertSame(h.f.view, voC.eContainer());
        assertTrue("onto the view reports no parent: " + toView, toView.path("parentViewObjectId").isMissingNode()
                || toView.path("parentViewObjectId").isNull());
        assertEquals("absolute x kept", 410, voC.getBounds().getX());
        assertEquals("absolute y kept", 220, voC.getBounds().getY());
        assertEquals(410, toView.path("x").asInt());
        assertEquals(220, toView.path("y").asInt());

        h.f.stack.undo();
        assertSame("one undo puts it back in group B", groupB, voC.eContainer());
        assertEquals(10, voC.getBounds().getX());
        assertEquals(20, voC.getBounds().getY());
        h.f.stack.undo();
        assertSame("and the next back in group A", groupA, voC.eContainer());
        assertEquals(20, voC.getBounds().getX());
        assertEquals(30, voC.getBounds().getY());
        assertSame(voC, conn.getTarget());
    }

    @Test
    public void updateViewObject_shouldKeepTheAbsolutePosition_whenMovedIntoAGroupWithoutCoordinates() {
        h.f.group(h.f.view, "group-b", 300, 300, 400, 300);
        IArchimateElement c = h.f.element("el-c");
        IDiagramModelArchimateObject voC = h.f.object(h.f.view, "vo-c", c, 350, 360, 120, 60);
        JsonNode result = h.success("update-view-object", "viewObjectId", "vo-c", "parentViewObjectId", "group-b")
                .path("result");
        assertEquals(50, voC.getBounds().getX());
        assertEquals(60, voC.getBounds().getY());
        assertEquals("group-b", result.path("parentViewObjectId").asText());
    }

    @Test
    public void updateViewObject_shouldPlaceTheObjectAtTheNewContainersEdge_whenItSitsAboveOrLeftOfIt() {
        IDiagramModelGroup far = h.f.group(h.f.view, "group-far", 1400, 400, 400, 300);
        IArchimateElement c = h.f.element("el-c");
        IDiagramModelArchimateObject voC = h.f.object(h.f.view, "vo-c", c, 35, 59, 120, 60);
        JsonNode result = h.success("update-view-object", "viewObjectId", "vo-c", "parentViewObjectId", "group-far")
                .path("result");
        assertSame(far, voC.eContainer());
        assertEquals(0, voC.getBounds().getX());
        assertEquals(0, voC.getBounds().getY());
        assertEquals(0, result.path("x").asInt());
        assertEquals("the container is not moved to reach it", 1400, far.getBounds().getX());
        assertEquals(400, far.getBounds().getY());
    }

    @Test
    public void updateViewObject_shouldRefuseAParentThatCannotHoldTheObject() {
        IDiagramModelGroup outer = h.f.group(h.f.view, "outer", 0, 200, 400, 300);
        h.f.group(outer, "inner", 10, 30, 200, 150);
        h.f.note(h.f.view, "note-1", 500, 500);
        IArchimateElement other = h.f.element("el-other");
        h.f.object(h.f.other, "vo-other-view", other, 10, 10, 120, 60);

        assertTrue(h.message("update-view-object", "viewObjectId", "outer", "parentViewObjectId", "outer")
                .contains("into itself"));
        assertTrue(h.message("update-view-object", "viewObjectId", "outer", "parentViewObjectId", "inner")
                .contains("which is inside it"));
        assertTrue(h.message("update-view-object", "viewObjectId", "vo-a", "parentViewObjectId", "note-1")
                .contains("cannot contain other objects"));
        assertTrue(h.message("update-view-object", "viewObjectId", "vo-a", "parentViewObjectId", "vo-other-view")
                .contains("on another view"));
        assertEquals("VIEW_OBJECT_NOT_FOUND", h.servedError("update-view-object", "viewObjectId", "vo-a",
                "parentViewObjectId", "ghost").path("code").asText());
        assertSame("nothing moved", h.f.view, find("vo-a").eContainer());
    }

    @Test
    public void bulkUpdateViewObject_shouldRefuseAParentMove_withTheReason() {
        h.f.group(h.f.view, "group-b", 300, 300, 400, 300);
        String reply = h.call("bulk-mutate", args("operations", List.of(op("update-view-object",
                Map.of("viewObjectId", "vo-a", "parentViewObjectId", "group-b"))))).toString();
        assertTrue(reply, reply.contains("parentViewObjectId"));
        assertTrue(reply, reply.contains("update-view-object call of its own"));
        assertSame(h.f.view, find("vo-a").eContainer());
    }

    // ---- auto-connect-view: direction --------------------------------------------------------------

    @Test
    public void autoConnectView_withOutgoing_shouldDrawOnlyRelationshipsFromTheNamedElements() {
        IArchimateElement hub = h.f.element("el-hub");
        IArchimateElement in = h.f.element("el-in");
        IArchimateElement out = h.f.element("el-out");
        h.f.object(h.f.view, "vo-hub", hub, 300, 300, 120, 60);
        h.f.object(h.f.view, "vo-in", in, 40, 300, 120, 60);
        h.f.object(h.f.view, "vo-out", out, 600, 300, 120, 60);
        h.f.relationship("rel-in", in, hub);
        h.f.relationship("rel-out", hub, out);

        JsonNode reply = h.success("auto-connect-view", "viewId", "view-source", "elementIds", List.of("el-hub"),
                "direction", "outgoing");

        String connected = reply.path("result").path("relationshipIdsConnected").toString();
        assertTrue(reply.toString(), connected.contains("rel-out"));
        assertFalse(reply.toString(), connected.contains("rel-in"));
    }

    @Test
    public void autoConnectView_shouldRefuseADirectionWithoutElementIds() {
        JsonNode error = h.servedError("auto-connect-view", "viewId", "view-source", "direction", "incoming");
        assertEquals("INVALID_PARAMETER", error.path("code").asText());
        assertTrue(error.toString(), error.path("message").asText().contains("needs elementIds"));
    }

    // ---- helpers ---------------------------------------------------------------------------------

    private static Map<String, Object> op(String tool, Map<String, Object> params) {
        Map<String, Object> op = new LinkedHashMap<>();
        op.put("tool", tool);
        op.put("params", params);
        return op;
    }

    private static Map<String, Object> opAs(String tool, Map<String, Object> params, String as) {
        Map<String, Object> op = op(tool, params);
        op.put("as", as);
        return op;
    }

    private String excludeDescription(String tool) {
        McpSchema.Tool served = h.registry().getToolSpecifications().stream()
                .filter(s -> s.tool().name().equals(tool)).findFirst().orElseThrow().tool();
        @SuppressWarnings("unchecked")
        Map<String, Object> exclude = (Map<String, Object>) served.inputSchema().properties().get("exclude");
        return (String) exclude.get("description");
    }

    private IDiagramModelObject find(String id) {
        IDiagramModelObject found = findIn(h.f.view, id);
        assertNotNull("no view object " + id, found);
        return found;
    }

    private static IDiagramModelObject findIn(com.archimatetool.model.IDiagramModelContainer container, String id) {
        for (IDiagramModelObject child : container.getChildren()) {
            if (id.equals(child.getId())) {
                return child;
            }
            if (child instanceof com.archimatetool.model.IDiagramModelContainer nested) {
                IDiagramModelObject found = findIn(nested, id);
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }

    private IDiagramModelArchimateObject occurrenceOf(IArchimateElement element) {
        IDiagramModelArchimateObject found = null;
        for (var it = h.f.view.eAllContents(); it.hasNext();) {
            if (it.next() instanceof IDiagramModelArchimateObject box && box.getArchimateElement() == element) {
                found = box;
            }
        }
        assertNotNull("no occurrence of " + element.getId(), found);
        return found;
    }
}
