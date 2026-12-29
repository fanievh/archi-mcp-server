package net.vheerden.archi.mcp.model;

import static net.vheerden.archi.mcp.model.EchoToolHarness.args;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import com.archimatetool.model.FolderType;
import com.archimatetool.model.IArchimateElement;
import com.archimatetool.model.IArchimateFactory;
import com.archimatetool.model.IArchimateModel;
import com.archimatetool.model.IDiagramModelArchimateObject;
import com.archimatetool.model.IDiagramModelGroup;
import com.archimatetool.model.IDiagramModelNote;
import com.fasterxml.jackson.databind.JsonNode;

import net.vheerden.archi.mcp.session.SessionManager;

/**
 * Served-tool pins for where a move to another parent is refused (an open batch, anchors), where it
 * is not a move at all (the current parent), what it grows and what undo restores; for the
 * add-to-view label expression under approval and beside autoSize; for auto-connect-view's
 * direction values; and for the bounds on what a bulk refusal repeats.
 */
public class ParentMoveAndPlacementFollowUpTest {

    private EchoToolHarness h;

    @Before
    public void setUp() throws Exception {
        h = new EchoToolHarness("model-follow-up");
    }

    @After
    public void tearDown() {
        h.dispose();
    }

    // ---- moving to another parent ----------------------------------------------------------------

    @Test
    public void shouldRefuseAMoveInsideAnOpenBatch_andQueueNothing() {
        h.f.group(h.f.view, "group-b", 300, 300, 400, 300);
        assertFalse(h.call("begin-batch", args("modelId", "model-follow-up")).path("isError").asBoolean());
        JsonNode error = h.servedError("update-view-object", "viewObjectId", "vo-a", "parentViewObjectId", "group-b");
        assertEquals("INVALID_PARAMETER", error.path("code").asText());
        assertTrue(error.toString(), error.path("message").asText().contains("begin-batch"));
        assertEquals("nothing queued", Integer.valueOf(0), h.f.dispatcher.getBatchStatus(SessionManager.DEFAULT_SESSION_ID).queuedCount());
        h.call("end-batch", args());
        assertSame(h.f.view, h.f.view.getChildren().stream().filter(o -> o.getId().equals("vo-a")).findFirst()
                .orElseThrow().eContainer());
    }

    @Test
    public void shouldRefuseAMoveTogetherWithAnAnchorTarget() {
        h.f.group(h.f.view, "group-b", 300, 300, 400, 300);
        JsonNode error = h.servedError("update-view-object", "viewObjectId", "vo-a", "parentViewObjectId", "group-b",
                "anchorTarget", "vo-b");
        assertTrue(error.toString(), error.path("message").asText().contains("anchor"));
        assertTrue(error.toString(), error.path("suggestedCorrection").asText().contains("anchor"));
    }

    @Test
    public void shouldRefuseMovingAnAnchoredObject_sayingToClearTheAnchorFirst() {
        h.f.group(h.f.view, "group-b", 300, 300, 400, 300);
        IDiagramModelNote note = h.f.note(h.f.view, "note-1", 40, 200);
        note.getFeatures().putString(AnchorResolver.ANCHOR_TARGET_FEATURE, "vo-b");
        JsonNode error = h.servedError("update-view-object", "viewObjectId", "note-1", "parentViewObjectId", "group-b");
        assertTrue(error.toString(), error.path("message").asText().contains("anchored"));
        assertTrue(error.toString(), error.path("suggestedCorrection").asText().contains("anchorTarget"));
        assertSame(h.f.view, note.eContainer());
    }

    @Test
    public void shouldRefuseMovingAnObjectOthersAreAnchoredTo() {
        h.f.group(h.f.view, "group-b", 300, 300, 400, 300);
        IDiagramModelNote note = h.f.note(h.f.view, "note-1", 40, 200);
        note.getFeatures().putString(AnchorResolver.ANCHOR_TARGET_FEATURE, "vo-a");
        JsonNode error = h.servedError("update-view-object", "viewObjectId", "vo-a", "parentViewObjectId", "group-b");
        assertTrue(error.toString(), error.path("message").asText().contains("note-1"));
        assertTrue(error.toString(), error.path("suggestedCorrection").asText().contains("anchorTarget"));
    }

    @Test
    public void shouldNotMoveTheObject_whenItsCurrentParentIsNamed() {
        IDiagramModelGroup group = h.f.group(h.f.view, "group-a", 100, 300, 400, 300);
        IArchimateElement c = h.f.element("el-c");
        IDiagramModelArchimateObject voC = h.f.object(group, "vo-c", c, -20, -10, 120, 60);
        h.success("update-view-object", "viewObjectId", "vo-c", "parentViewObjectId", "group-a", "width", 130);
        assertSame(group, voC.eContainer());
        assertEquals(130, voC.getBounds().getWidth());
        assertEquals(-20, voC.getBounds().getX());
        assertEquals(-10, voC.getBounds().getY());
    }

    @Test
    public void shouldGrowASmallDestinationGroup_reportIt_andOneUndoRestoresBoth() {
        IDiagramModelGroup small = h.f.group(h.f.view, "group-small", 30, 300, 60, 40);
        JsonNode result = h.success("update-view-object", "viewObjectId", "vo-a", "parentViewObjectId",
                "group-small", "x", 10, "y", 10).path("result");
        assertSame(small, find("vo-a").eContainer());
        assertTrue("the group grew: " + small.getBounds().getWidth(), small.getBounds().getWidth() > 60);
        assertTrue(result.toString(), result.path("resizedAncestors").toString().contains("group-small"));
        h.f.stack.undo();
        assertSame(h.f.view, find("vo-a").eContainer());
        assertEquals(60, small.getBounds().getWidth());
        assertEquals(40, small.getBounds().getHeight());
        assertEquals(40, find("vo-a").getBounds().getX());
    }

    @Test
    public void undo_shouldPutTheObjectBackAtItsIndexAmongItsOldSiblings() {
        int before = h.f.view.getChildren().indexOf(find("vo-a"));
        h.f.object(h.f.view, "vo-after", h.f.element("el-after"), 700, 40, 120, 60);
        assertEquals("fixture: vo-a is not last", before, h.f.view.getChildren().indexOf(find("vo-a")));
        h.f.group(h.f.view, "group-b", 300, 300, 400, 300);
        h.success("update-view-object", "viewObjectId", "vo-a", "parentViewObjectId", "group-b");
        h.f.stack.undo();
        assertEquals(before, h.f.view.getChildren().indexOf(find("vo-a")));
    }

    @Test
    public void approvalCard_shouldDescribeTheMove() {
        h.f.group(h.f.view, "group-b", 300, 300, 400, 300);
        h.f.approval = true;
        JsonNode reply = h.call("update-view-object", args("viewObjectId", "vo-a", "parentViewObjectId", "group-b"));
        assertTrue(reply.toString(), reply.toString().contains("group-b"));
        String description = h.f.dispatcher.getPendingProposals(SessionManager.DEFAULT_SESSION_ID).get(0).description();
        assertTrue(description, description.contains("group-b"));
    }

    // ---- add-to-view label expression ---------------------------------------------------------------

    @Test
    public void addToView_labelExpression_shouldBeStoredOnceTheProposalIsApproved() {
        IArchimateElement c = h.f.element("el-c");
        h.f.approval = true;
        h.call("add-to-view", args("viewId", "view-source", "elementId", c.getId(), "x", 40, "y", 300,
                "labelExpression", "${name}"));
        String id = h.f.dispatcher.getPendingProposals(SessionManager.DEFAULT_SESSION_ID).get(0).proposalId();
        h.f.dispatcher.approveProposal(SessionManager.DEFAULT_SESSION_ID, id);
        IDiagramModelArchimateObject placed = occurrenceOf(c);
        assertEquals("${name}", placed.getFeatures().getString("labelExpression", null));
    }

    @Test
    public void addToView_withAutoSizeAndALabelExpression_shouldWarnThatTheNameWasMeasured() {
        IArchimateElement c = h.f.element("el-c");
        JsonNode reply = h.call("add-to-view", args("viewId", "view-source", "elementId", c.getId(), "x", 40,
                "y", 300, "autoSize", true, "labelExpression", "${name}\n${documentation}"));
        assertTrue(reply.toString(), reply.toString().contains("AUTO_SIZE_MEASURED_NAME"));
        JsonNode plain = h.call("add-to-view", args("viewId", "view-source", "elementId", "el-b", "x", 40,
                "y", 500, "autoSize", true));
        assertFalse(plain.toString(), plain.toString().contains("AUTO_SIZE_MEASURED_NAME"));
    }

    @Test
    public void bulkAddToView_offViewpoint_shouldCarryTheViewpointWarningOnItsRow() {
        h.f.view.setViewpoint("business_process_cooperation");
        IArchimateElement node = h.f.factory.createNode();
        node.setId("node-1");
        h.f.model.getFolder(FolderType.TECHNOLOGY).getElements().add(node);
        JsonNode reply = h.call("bulk-mutate", args("operations", List.of(op("add-to-view",
                Map.of("viewId", "view-source", "elementId", "node-1", "x", 40, "y", 300)))));
        assertFalse(reply.toString(), reply.path("isError").asBoolean());
        assertTrue(reply.toString(), reply.toString().contains("VIEWPOINT_DISALLOWS_ELEMENT"));
    }

    // ---- auto-connect-view direction --------------------------------------------------------------

    @Test
    public void autoConnectView_withIncoming_shouldDrawOnlyRelationshipsIntoTheNamedElements() {
        IArchimateElement hub = h.f.element("el-hub");
        IArchimateElement in = h.f.element("el-in");
        IArchimateElement out = h.f.element("el-out");
        h.f.object(h.f.view, "vo-hub", hub, 300, 300, 120, 60);
        h.f.object(h.f.view, "vo-in", in, 40, 300, 120, 60);
        h.f.object(h.f.view, "vo-out", out, 600, 300, 120, 60);
        h.f.relationship("rel-in", in, hub);
        h.f.relationship("rel-out", hub, out);
        String connected = h.success("auto-connect-view", "viewId", "view-source", "elementIds", List.of("el-hub"),
                "direction", "incoming").path("result").path("relationshipIdsConnected").toString();
        assertTrue(connected, connected.contains("rel-in"));
        assertFalse(connected, connected.contains("rel-out"));
    }

    @Test
    public void autoConnectView_shouldRefuseAnyDirectionWithoutElementIds_andAnUnknownValue() {
        assertTrue(h.message("auto-connect-view", "viewId", "view-source", "direction", "both")
                .contains("needs elementIds"));
        JsonNode unknown = h.servedError("auto-connect-view", "viewId", "view-source", "elementIds",
                List.of("el-a"), "direction", "Outgoing");
        assertEquals("INVALID_PARAMETER", unknown.path("code").asText());
    }

    @Test
    public void autoConnectView_approvalCard_shouldCarryTheDirection() {
        IArchimateElement x = h.f.element("el-x");
        h.f.object(h.f.view, "vo-x", x, 600, 300, 120, 60);
        h.f.relationship("rel-ax", ((IDiagramModelArchimateObject) find("vo-a")).getArchimateElement(), x);
        h.f.approval = true;
        h.call("auto-connect-view", args("viewId", "view-source", "elementIds", List.of("el-a"),
                "direction", "outgoing"));
        assertEquals("outgoing", h.f.dispatcher.getPendingProposals(SessionManager.DEFAULT_SESSION_ID).get(0)
                .proposedChanges().get("direction"));
    }

    // ---- bounds on echoes ------------------------------------------------------------------------

    @Test
    public void bulk_shouldNotEchoAnUnresolvedLongReferenceWhole() {
        String name = "z".repeat(200);
        String reply = h.call("bulk-mutate", args("operations", List.of(op("add-to-view",
                Map.of("viewId", "view-source", "elementId", "$" + name + ".id", "x", 40, "y", 300))))).toString();
        assertTrue(reply, reply.contains("z".repeat(64) + "…"));
        assertFalse(reply, reply.contains("z".repeat(65)));
    }

    @Test
    public void mergePlanOwnerOf_shouldReturnTheFirstClusterNamingEitherEnd() {
        IArchimateModel model = IArchimateFactory.eINSTANCE.createArchimateModel();
        model.setDefaults();
        IArchimateElement t1 = actor(model, "t1");
        IArchimateElement t2 = actor(model, "t2");
        IArchimateElement s1 = actor(model, "s1");
        IArchimateElement s2 = actor(model, "s2");
        MergeElementsPlan plan = MergeElementsPlan.read(model, List.of(
                new MergeElementsPlan.Resolved(t1, List.of(s1)), new MergeElementsPlan.Resolved(t2, List.of(s2))),
                new MergeElementsPlan.Options(MergeElementsPlan.PropertyPolicy.UNION,
                        MergeElementsPlan.SelfPolicy.KEEP, false, false, (a, b, type) -> true));
        assertSame(plan.clusters.get(0), plan.ownerOf(t2, t1));
        assertSame(plan.clusters.get(0), plan.ownerOf(t1, t2));
        assertSame(plan.clusters.get(1), plan.ownerOf(s1, t2));
        assertNull(plan.ownerOf(s1, s2));
    }

    // ---- second review round ---------------------------------------------------------------------

    @Test
    public void approvingAMoveAfterABatchOpens_shouldBeRefused_queueNothing_andLeaveTheCardPending() {
        h.f.group(h.f.view, "group-b", 300, 300, 400, 300);
        h.f.approval = true;
        h.call("update-view-object", args("viewObjectId", "vo-a", "parentViewObjectId", "group-b"));
        String id = h.f.dispatcher.getPendingProposals(SessionManager.DEFAULT_SESSION_ID).get(0).proposalId();
        assertFalse(h.call("begin-batch", args("modelId", "model-follow-up")).path("isError").asBoolean());
        try {
            h.f.dispatcher.approveProposal(SessionManager.DEFAULT_SESSION_ID, id);
            throw new AssertionError("the approval was not refused");
        } catch (RuntimeException expected) { // the approval path's failure wraps the refusal's message
            assertTrue(expected.getMessage(), expected.getMessage().contains("cannot be used inside begin-batch"));
        }
        assertEquals(Integer.valueOf(0), h.f.dispatcher.getBatchStatus(SessionManager.DEFAULT_SESSION_ID).queuedCount());
        assertEquals(1, h.f.dispatcher.getPendingProposals(SessionManager.DEFAULT_SESSION_ID).size());
        assertSame(h.f.view, find("vo-a").eContainer());
    }

    @Test
    public void approvingAMove_shouldPutTheObjectInTheNewParentAtItsRelativeBounds() {
        IDiagramModelGroup group = h.f.group(h.f.view, "group-b", 20, 20, 600, 300);
        h.f.approval = true;
        h.call("update-view-object", args("viewObjectId", "vo-a", "parentViewObjectId", "group-b"));
        String id = h.f.dispatcher.getPendingProposals(SessionManager.DEFAULT_SESSION_ID).get(0).proposalId();
        h.f.dispatcher.approveProposal(SessionManager.DEFAULT_SESSION_ID, id);
        assertSame(group, find("vo-a").eContainer());
        assertEquals(20, find("vo-a").getBounds().getX());
        assertEquals(20, find("vo-a").getBounds().getY());
    }

    @Test
    public void movingIntoAnElementViewObject_shouldKeepTheAbsolutePosition_andNotResizeTheHost() {
        IDiagramModelArchimateObject host = h.f.object(h.f.view, "vo-host", h.f.element("el-host"), 0, 0, 600, 400);
        JsonNode result = h.success("update-view-object", "viewObjectId", "vo-a", "parentViewObjectId", "vo-host")
                .path("result");
        assertSame(host, find("vo-a").eContainer());
        assertEquals("vo-host", result.path("parentViewObjectId").asText());
        assertEquals(40, find("vo-a").getBounds().getX());
        assertEquals(40, find("vo-a").getBounds().getY());
        assertEquals(600, host.getBounds().getWidth());
        assertEquals(400, host.getBounds().getHeight());
    }

    @Test
    public void namingTheCurrentParentWithAnAnchorTarget_shouldStillBeRefused() {
        JsonNode error = h.servedError("update-view-object", "viewObjectId", "vo-a", "parentViewObjectId",
                "view-source", "anchorTarget", "vo-b");
        assertTrue(error.toString(), error.path("message").asText().contains("anchorTarget"));
    }

    @Test
    public void namingOnlyTheCurrentParent_shouldBeRefusedAsAlreadyThere_withNothingChanged() {
        String version = h.f.accessor.getModelVersion();
        JsonNode error = h.servedError("update-view-object", "viewObjectId", "vo-a", "parentViewObjectId", "view-source");
        assertTrue(error.toString(), error.path("message").asText().contains("already in"));
        assertEquals(version, h.f.accessor.getModelVersion());
        assertFalse(h.f.stack.canUndo());
    }

    @Test
    public void approvalCard_shouldNotAnnounceAMove_whenTheParentIsTheCurrentOne() {
        h.f.approval = true;
        h.call("update-view-object", args("viewObjectId", "vo-a", "parentViewObjectId", "view-source", "x", 60));
        String description = h.f.dispatcher.getPendingProposals(SessionManager.DEFAULT_SESSION_ID).get(0).description();
        assertFalse(description, description.contains("move into"));
    }

    @Test
    public void aBlankParentViewObjectId_shouldBeRefusedNamingTheKey() {
        JsonNode error = h.servedError("update-view-object", "viewObjectId", "vo-a", "parentViewObjectId", " ",
                "x", 60);
        assertTrue(error.toString(), error.path("message").asText().contains("parentViewObjectId"));
        assertEquals(40, find("vo-a").getBounds().getX());
    }

    @Test
    public void theNoFieldsRefusal_shouldNameParentViewObjectId() {
        JsonNode error = h.servedError("update-view-object", "viewObjectId", "vo-a");
        assertTrue(error.toString(), error.toString().contains("parentViewObjectId"));
    }

    @Test
    public void bulkReparentRefusal_shouldNotClaimTheToolQueuesInsideABatch() {
        h.f.group(h.f.view, "group-b", 300, 300, 400, 300);
        String reply = h.call("bulk-mutate", args("operations", List.of(op("update-view-object",
                Map.of("viewObjectId", "vo-a", "parentViewObjectId", "group-b"))))).toString();
        assertTrue(reply, reply.contains("parentViewObjectId"));
        assertFalse(reply, reply.contains("queues inside begin-batch"));
        String served = h.registry().getToolSpecifications().stream()
                .filter(t -> t.tool().name().equals("bulk-mutate")).findFirst().orElseThrow().tool().description();
        assertTrue(served, served.contains("anchorDy and parentViewObjectId"));
    }

    @Test
    public void autoSizeWarning_shouldRideABulkRow_andBeSkippedForNameOrExplicitSize() {
        IArchimateElement c = h.f.element("el-c");
        String bulk = h.call("bulk-mutate", args("operations", List.of(op("add-to-view", Map.of("viewId",
                "view-source", "elementId", c.getId(), "x", 40, "y", 300, "autoSize", true,
                "labelExpression", "${name}\n${documentation}"))))).toString();
        assertTrue(bulk, bulk.contains("AUTO_SIZE_MEASURED_NAME"));
        String byName = h.call("add-to-view", args("viewId", "view-source", "elementId", c.getId(), "x", 40,
                "y", 500, "autoSize", true, "labelExpression", "${name}")).toString();
        assertFalse(byName, byName.contains("AUTO_SIZE_MEASURED_NAME"));
        String sized = h.call("add-to-view", args("viewId", "view-source", "elementId", c.getId(), "x", 40,
                "y", 700, "autoSize", true, "width", 200, "height", 80, "labelExpression", "${documentation}"))
                .toString();
        assertFalse(sized, sized.contains("AUTO_SIZE_MEASURED_NAME"));
    }

    @Test
    public void autoSizeWarning_shouldBeOnTheApprovalCardsPreviewToo() {
        IArchimateElement c = h.f.element("el-c");
        h.f.approval = true;
        h.call("add-to-view", args("viewId", "view-source", "elementId", c.getId(), "x", 40, "y", 300,
                "autoSize", true, "labelExpression", "${documentation}"));
        Object entity = h.f.dispatcher.getPendingProposals(SessionManager.DEFAULT_SESSION_ID).get(0).entity();
        assertTrue(String.valueOf(entity), String.valueOf(entity).contains("AUTO_SIZE_MEASURED_NAME"));
    }

    @Test
    public void bulkAddToView_shouldKeepAWhitespaceLabelExpression_asTheToolDoes() {
        IArchimateElement c = h.f.element("el-c");
        h.call("bulk-mutate", args("operations", List.of(op("add-to-view", Map.of("viewId", "view-source",
                "elementId", c.getId(), "x", 40, "y", 300, "labelExpression", "  ")))));
        assertEquals("  ", occurrenceOf(c).getFeatures().getString("labelExpression", null));
    }

    @Test
    public void addToView_shouldRefuseALabelExpressionHoldingAnEntity_andPlaceNothing() {
        IArchimateElement c = h.f.element("el-c");
        h.servedError("add-to-view", "viewId", "view-source", "elementId", c.getId(), "x", 40, "y", 300,
                "labelExpression", "A &amp; B");
        for (var it = h.f.view.eAllContents(); it.hasNext();) {
            if (it.next() instanceof IDiagramModelArchimateObject box && box.getArchimateElement() == c) {
                throw new AssertionError("placed");
            }
        }
        assertFalse(h.f.stack.canUndo());
    }

    @Test
    public void cascadedNoteWithEmptyContent_shouldNotBeReportedAsMissingContent() {
        String reply = h.call("bulk-mutate", args("operations", List.of(
                op("create-element", Map.of("type", "Foo", "name", "Broken")),
                op("add-note-to-view", Map.of("viewId", "$0.id", "content", "", "x", 10, "y", 10))))).toString();
        assertTrue(reply, reply.contains("unavailable"));
        assertFalse(reply, reply.contains("'content'"));
    }

    @Test
    public void excludeGivenAsAString_shouldBeRefused() {
        JsonNode error = h.servedError("get-element", "id", "el-a", "exclude", "documentation");
        assertTrue(error.toString(), error.path("message").asText().contains("exclude"));
    }

    @Test
    public void applyPositions_shouldRefuseAnOversizedConnectionsList_beforeReadingAnEntry() {
        List<Object> connections = new java.util.ArrayList<>();
        connections.add("not an entry");
        for (int i = 1; i < 10001; i++) {
            connections.add(Map.of("connectionId", "ghost-" + i));
        }
        JsonNode error = h.servedError("apply-positions", "viewId", "view-source", "positions", List.of(),
                "connections", connections);
        assertEquals("Layout operation count (10001) exceeds maximum (10000)", error.path("message").asText());
    }

    // ---- helpers ---------------------------------------------------------------------------------

    private static IArchimateElement actor(IArchimateModel model, String id) {
        IArchimateElement e = IArchimateFactory.eINSTANCE.createBusinessActor();
        e.setId(id);
        model.getFolder(FolderType.BUSINESS).getElements().add(e);
        return e;
    }

    private static Map<String, Object> op(String tool, Map<String, Object> params) {
        Map<String, Object> op = new LinkedHashMap<>();
        op.put("tool", tool);
        op.put("params", params);
        return op;
    }

    private com.archimatetool.model.IDiagramModelObject find(String id) {
        for (var it = h.f.view.eAllContents(); it.hasNext();) {
            if (it.next() instanceof com.archimatetool.model.IDiagramModelObject o && id.equals(o.getId())) {
                return o;
            }
        }
        throw new AssertionError("no view object " + id);
    }

    private IDiagramModelArchimateObject occurrenceOf(IArchimateElement element) {
        for (var it = h.f.view.eAllContents(); it.hasNext();) {
            if (it.next() instanceof IDiagramModelArchimateObject box && box.getArchimateElement() == element) {
                return box;
            }
        }
        throw new AssertionError("no occurrence of " + element.getId());
    }
}
