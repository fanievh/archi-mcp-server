package net.vheerden.archi.mcp.model;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

import org.eclipse.gef.commands.CompoundCommand;
import org.junit.After;
import org.junit.Test;

import com.archimatetool.model.IArchimateFactory;
import com.archimatetool.model.IBounds;
import com.archimatetool.model.IDiagramModelArchimateObject;
import com.archimatetool.model.IDiagramModelContainer;
import com.archimatetool.model.IDiagramModelGroup;
import com.archimatetool.model.IDiagramModelObject;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import net.vheerden.archi.mcp.response.dto.StructuredWarningCodes;

/**
 * Each layout tool that carries anchored objects along says where it left one badly: past the edge of its
 * container, on another object, or off the canvas. Applied, queued in a batch and awaiting approval.
 *
 * <p>Display lane: the grouped layout sizes elements by their text.</p>
 */
public class FollowerPlacementWarningsTest {

    private static final String SESSION = AccessorViewFixture.SESSION;
    private static final String OUTSIDE = StructuredWarningCodes.ANCHORED_OBJECT_OUTSIDE_CONTAINER;
    private static final String OVERLAPS = StructuredWarningCodes.ANCHORED_OBJECT_OVERLAPS;
    private static final String OFF_CANVAS = StructuredWarningCodes.ANCHORED_OBJECT_OFF_CANVAS;
    private static final ObjectMapper JSON = new ObjectMapper();

    private interface Call {
        MutationResult<?> on(FollowerPlacementWarningsTest test);
    }

    private static final Map<String, Call> TOOLS = new LinkedHashMap<>();
    static {
        TOOLS.put("layout-within-group", t -> t.layoutWithin(false));
        TOOLS.put("arrange-groups", t -> t.accessor().arrangeGroups(SESSION, t.view(), "row", null, 50, null, null));
        TOOLS.put("layout-flat-view", t -> t.accessor().layoutFlatView(SESSION, t.view(), "row", null, null, null,
                null, null, true));
        TOOLS.put("optimize-group-order", t -> t.accessor().optimizeGroupOrder(SESSION, t.view(), "column", null,
                null, null, null, false, null, null));
        TOOLS.put("auto-layout-and-route", t -> t.accessor().autoLayoutAndRoute(SESSION, t.view(), "grouped", "DOWN",
                40, null, null, null));
        TOOLS.put("auto-layout-and-route with a target", t -> t.accessor().autoLayoutAndRoute(SESSION, t.view(),
                "grouped", "DOWN", 40, "good", null, null));
    }

    private enum Arm { APPLIED, QUEUED, PROPOSED }

    private AccessorViewFixture fixture;
    /** What each tool moves, and the container it is in. */
    private IDiagramModelObject target;
    private IDiagramModelContainer container;

    @After
    public void tearDown() {
        if (fixture != null) {
            fixture.dispose();
        }
    }

    private void start(String tool) {
        tearDown();
        fixture = new AccessorViewFixture();
        if (tool.equals("arrange-groups") || tool.equals("layout-flat-view")) {
            IDiagramModelArchimateObject host = fixture.box(IArchimateFactory.eINSTANCE.createNode(), "Host", 40, 40,
                    1200, 600, null);
            IDiagramModelGroup zone = fixture.group("Zone", 30, 300, 150, 100, host);
            fixture.box("InZone", 20, 30, 100, 50, zone);
            fixture.box("InOther", 20, 30, 100, 50, fixture.group("Other", 300, 100, 150, 100, host));
            target = zone;
            container = host;
            return;
        }
        IDiagramModelGroup left = fixture.group("Left", 40, 40, 700, 700, null);
        IDiagramModelGroup right = fixture.group("Right", 900, 0, 700, 700, null);
        IDiagramModelArchimateObject[] boxes = new IDiagramModelArchimateObject[3];
        IDiagramModelArchimateObject[] others = new IDiagramModelArchimateObject[3];
        for (int i = 0; i < 3; i++) {
            boxes[i] = fixture.box("L" + i, 20, 40 + i * 100, 120, 55, left);
            others[i] = fixture.box("R" + i, 20, 40 + i * 100, 120, 55, right);
        }
        for (int i = 0; i < 3; i++) {
            fixture.connect(boxes[i], others[2 - i]);
        }
        target = boxes[0];
        container = left;
    }

    @Test
    public void eachBadPlace_shouldBeNamedOnce_onEveryToolAndArm() throws Exception {
        for (String tool : TOOLS.keySet()) {
            for (Arm arm : Arm.values()) {
                String context = tool + ", " + arm;
                start(tool);
                fixture.note("Far", container, target, 3000, 5);
                fixture.note("Over", container, target, -110, 0);
                fixture.note("Off", container, target, -5000, 5);
                Map<String, String> before = fixture.boxes();

                List<JsonNode> warnings = warnings(run(tool, arm));

                Map<String, String> now = fixture.boxes();
                for (String id : List.of("vo-Far", "vo-Over", "vo-Off")) {
                    assertNotEquals(context + ": fixture: " + id + " moved", before.get(id), now.get(id));
                }
                JsonNode outside = only(context, warnings, OUTSIDE);
                assertIds(context, outside, "vo-Far", "vo-Off");
                assertNames(context, outside, "'vo-Far'", 1);
                assertNames(context, outside, "'" + containerId() + "'", 2);
                JsonNode off = only(context, warnings, OFF_CANVAS);
                assertIds(context, off, "vo-Off");
                assertNames(context, off, "'vo-Off'", 1);
                if (tool.startsWith("auto-layout-and-route")) {
                    assertEquals(context + ": the note on its box is the other warning's", List.of(),
                            of(warnings, OVERLAPS));
                    JsonNode over = only(context, warnings, StructuredWarningCodes.LAYOUT_OVERLAPS_NOTE);
                    assertNames(context, over, "note 'vo-Over' overlaps element 'vo-L0'", 1);
                } else {
                    JsonNode over = only(context, warnings, OVERLAPS);
                    assertIds(context, over, "vo-Over");
                    assertNames(context, over, "'" + target.getId() + "'", 1);
                    assertNames(context, over, "'" + containerId() + "'", 0);
                }
                for (JsonNode each : anchored(warnings)) {
                    String message = each.get("message").asText();
                    assertEquals(context + ": " + message, arm != Arm.APPLIED,
                            message.contains("read from the planned layout"));
                    assertEquals(context, "update-view-object", each.get("remediationTool").asText());
                }
            }
        }
    }

    @Test
    public void twoFollowersOnEachOther_shouldBeOnePair() throws Exception {
        for (String tool : TOOLS.keySet()) {
            for (Arm arm : Arm.values()) {
                String context = tool + ", " + arm;
                start(tool);
                fixture.note("One", container, target, 3000, 5);
                fixture.note("Two", container, target, 3010, 15);

                List<JsonNode> warnings = warnings(run(tool, arm));

                JsonNode over = only(context, warnings, OVERLAPS);
                String message = over.get("message").asText();
                assertTrue(context + ": " + message, message.contains(" 1 overlap(s)"));
                assertNames(context, over, "'vo-One'", 1);
                assertNames(context, over, "'vo-Two'", 1);
                assertEquals(context, 1, over.get("remediationViolatorIds").size());
                for (JsonNode other : of(warnings, StructuredWarningCodes.LAYOUT_OVERLAPS_NOTE)) {
                    assertNames(context, other, "'vo-One' overlaps note", 0);
                }
            }
        }
    }

    /** A follower that stayed put is not this call's news, however badly it stands. */
    @Test
    public void aFollowerTheCallDidNotMove_shouldNotBeNamed() throws Exception {
        for (String tool : TOOLS.keySet()) {
            if (tool.equals("layout-flat-view")) {
                continue; // which places every element
            }
            start(tool);
            IDiagramModelObject still = fixture.box("Still", 5000, 5000, 120, 55, null);
            fixture.note("OnStill", null, still, -50, 10);
            fixture.note("OffStill", null, still, -9000, 10);
            fixture.note("Free", container, null, 0, 0);
            Map<String, String> before = fixture.boxes();

            List<JsonNode> warnings = warnings(run(tool, Arm.APPLIED));

            assertEquals(tool + ": fixture", before.get("vo-OnStill"), fixture.boxes().get("vo-OnStill"));
            assertEquals(tool, List.of(), anchored(warnings));
        }
    }

    @Test
    public void nothingAnchored_orAllWellPlaced_shouldReplyWithoutAWarning() throws Exception {
        for (String tool : TOOLS.keySet()) {
            for (boolean withNote : new boolean[] {false, true}) {
                for (Arm arm : Arm.values()) {
                    start(tool);
                    if (withNote) {
                        fixture.note("Fits", null, (IDiagramModelObject) container, 4000, 5);
                    }
                    JsonNode reply = run(tool, arm);
                    assertEquals(tool + ", " + arm, List.of(), anchored(warnings(reply)));
                    if (!tool.startsWith("auto-layout")) {
                        assertFalse(tool + ": absent when empty: " + reply, reply.has("structuredWarnings"));
                    }
                }
            }
        }
    }

    /** With {@code autoResize} the group holds notes to the right and below; one past the left edge is named. */
    @Test
    public void withinGroup_shouldNameOnlyWhatTheGroupDoesNotGrowAround() throws Exception {
        for (boolean autoResize : new boolean[] {true, false}) {
            start("layout-within-group");
            fixture.note("East", container, target, 900, 5);
            fixture.note("West", container, target, -400, 5);
            JsonNode reply = JSON.valueToTree(layoutWithin(autoResize).entity());
            JsonNode outside = only("autoResize " + autoResize, warnings(reply), OUTSIDE);
            assertNames("the note", outside, "'vo-West'", 1);
            assertNames("its group", outside, "'vo-Left'", autoResize ? 1 : 2);
            if (autoResize) {
                assertNames("autoResize", outside, "'vo-East'", 0);
            } else {
                assertNames("no autoResize", outside, "'vo-East'", 1);
                IBounds group = ((IDiagramModelObject) container).getBounds();
                assertEquals("700x700", group.getWidth() + "x" + group.getHeight());
            }
            assertEquals(autoResize ? 1 : 2, outside.get("remediationViolatorIds").size());
            assertNames("a larger group reaches only what is past its right or bottom edge", outside,
                    "make the container larger", autoResize ? 0 : 1);
            assertFalse("overflow speaks of the children", reply.get("overflow").asBoolean());
        }
    }

    /** Left of its group, but the group stands far enough in: past the edge, and still on the canvas. */
    @Test
    public void aNegativePlaceInItsGroup_shouldBeOffTheCanvasOnlyWhenTheCanvasEndsThere() throws Exception {
        start("layout-within-group");
        ((IDiagramModelObject) container).setBounds(1000, 1000, 700, 700);
        fixture.note("Beyond", container, target, -400, 5);
        List<JsonNode> warnings = warnings(run("layout-within-group", Arm.APPLIED));
        assertIds("outside", only("outside", warnings, OUTSIDE), "vo-Beyond");
        assertEquals(List.of(), of(warnings, OFF_CANVAS));
    }

    /** An anchored box holds something of its own, which is no overlap. */
    @Test
    public void aFollowerThatIsAContainer_shouldNotOverlapItsOwnContents() throws Exception {
        start("arrange-groups");
        IDiagramModelArchimateObject box = fixture.box("Follower", 0, 0, 200, 100, container);
        fixture.box("Held", 20, 40, 120, 55, box);
        fixture.anchor(box, target, 600, 300);
        String before = fixture.boxes().get("vo-Follower");
        List<JsonNode> warnings = warnings(run("arrange-groups", Arm.APPLIED));
        assertNotEquals("fixture: it moved", before, fixture.boxes().get("vo-Follower"));
        assertEquals(List.of(), anchored(warnings));
    }

    @Test
    public void aLongList_shouldBeCut_andStillCounted() throws Exception {
        start("layout-within-group");
        for (int i = 0; i < 12; i++) {
            fixture.note("Far" + i, container, target, 3000, i * 100);
        }
        JsonNode outside = only("many", warnings(run("layout-within-group", Arm.APPLIED)), OUTSIDE);
        String message = outside.get("message").asText();
        assertTrue(message, message.contains("left 12 ") && message.contains("; and 2 more."));
        assertEquals(12, outside.get("remediationViolatorIds").size());
    }

    /** A note the batch adds is on no view when the layout is planned, and is judged all the same. */
    @Test
    public void aNoteTheBatchAdded_shouldBeNamed() throws Exception {
        for (String tool : List.of("layout-within-group", "optimize-group-order")) {
            start(tool);
            fixture.dispatcher.beginBatch(SESSION, "added");
            String added = accessor().addNoteToView(SESSION, view(), "Added", null, null, 300, 300, 100, 60,
                    containerId(), null, null).entity().viewObjectId();
            accessor().updateViewObject(SESSION, added, null, null, null, null, null, null, null, null,
                    target.getId(), "right", -3000, 5, null);
            List<JsonNode> warnings = warnings(JSON.valueToTree(TOOLS.get(tool).on(this).entity()));
            assertIds(tool, only(tool, warnings, OUTSIDE), added);
            assertIds(tool, only(tool, warnings, OFF_CANVAS), added);
            fixture.dispatcher.endBatch(SESSION, false);
        }
    }

    /** The view is missing, so reading it throws; the layout's own reply must not. */
    @Test
    public void aFailedMeasurement_shouldAnswerNothing() {
        start("layout-within-group");
        fixture.note("Far", container, target, 3000, 5);
        var layout = new com.archimatetool.editor.model.commands.NonNotifyingCompoundCommand("layout");
        layout.add(new UpdateViewObjectCommand(target, 200, 200, 120, 55));
        AnchoredFollowers.append(layout, fixture.view, null, AnchoredFollowers.NONE, null, null);
        assertEquals("fixture: measured, it is named", 1, FollowerPlacementWarnings
                .of(fixture.view, layout, DispatchArm.APPLIED, null, SESSION).size());
        CompoundCommand same = layout;
        assertEquals(List.of(), FollowerPlacementWarnings.of(null, same, DispatchArm.APPLIED, null, SESSION));
    }

    private JsonNode run(String tool, Arm arm) throws Exception {
        if (arm == Arm.QUEUED) {
            fixture.dispatcher.beginBatch(SESSION, "layout");
        }
        fixture.dispatcher.setApprovalModeProvider(() -> arm == Arm.PROPOSED);
        MutationResult<?> result = TOOLS.get(tool).on(this);
        JsonNode reply = JSON.valueToTree(result.entity());
        if (arm == Arm.QUEUED) {
            assertTrue(tool, result.isBatched());
            fixture.dispatcher.endBatch(SESSION, true);
        } else if (arm == Arm.PROPOSED) {
            assertTrue(tool, result.isProposal());
            fixture.dispatcher.approveProposal(SESSION, result.proposalContext().proposalId());
        }
        return reply;
    }

    private MutationResult<?> layoutWithin(boolean autoResize) {
        return accessor().layoutWithinGroup(SESSION, view(), containerId(), "column", 60, null, null, null, autoResize,
                false, null, false, false);
    }

    private ArchiModelAccessorImpl accessor() {
        return fixture.accessor;
    }

    private String view() {
        return fixture.viewId();
    }

    private String containerId() {
        return ((IDiagramModelObject) container).getId();
    }

    private static List<JsonNode> warnings(JsonNode reply) {
        List<JsonNode> all = new ArrayList<>();
        if (reply.has("structuredWarnings")) {
            reply.get("structuredWarnings").forEach(all::add);
        }
        return all;
    }

    private static List<JsonNode> of(List<JsonNode> warnings, String code) {
        return warnings.stream().filter(w -> code.equals(w.get("code").asText())).toList();
    }

    private static List<JsonNode> anchored(List<JsonNode> warnings) {
        return warnings.stream().filter(w -> w.get("code").asText().startsWith("ANCHORED_OBJECT")).toList();
    }

    private static JsonNode only(String context, List<JsonNode> warnings, String code) {
        List<JsonNode> found = of(warnings, code);
        assertEquals(context + ": one " + code + " in " + warnings, 1, found.size());
        return found.get(0);
    }

    private static void assertIds(String context, JsonNode warning, String... ids) {
        List<String> named = new ArrayList<>();
        warning.get("remediationViolatorIds").forEach(id -> named.add(id.asText()));
        assertEquals(context + ": " + warning, Arrays.stream(ids).sorted().toList(), named.stream().sorted().toList());
    }

    private static void assertNames(String context, JsonNode warning, String text, int times) {
        String message = warning.get("message").asText();
        assertEquals(context + ": " + text + " in: " + message, times,
                message.split(Pattern.quote(text), -1).length - 1);
    }
}
