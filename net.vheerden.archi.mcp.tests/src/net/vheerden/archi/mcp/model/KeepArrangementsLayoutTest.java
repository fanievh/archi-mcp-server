package net.vheerden.archi.mcp.model;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import com.archimatetool.model.IDiagramModelArchimateObject;
import com.archimatetool.model.IDiagramModelContainer;
import com.archimatetool.model.IDiagramModelObject;
import com.archimatetool.model.util.ArchimateModelUtils;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import net.vheerden.archi.mcp.response.ErrorCode;

/**
 * {@code keepArrangements} on a grouped auto-layout, end to end: what is a row or a column before the
 * call is one after it, in the same order, at every nesting level and through both layout passes.
 *
 * <p>Display lane: the layout sizes elements by their text.</p>
 */
public class KeepArrangementsLayoutTest {

    private static final String SESSION = AccessorViewFixture.SESSION;

    private AccessorViewFixture fixture;

    @Before
    public void setUp() {
        fixture = new AccessorViewFixture();
    }

    @After
    public void tearDown() {
        fixture.dispose();
    }

    @Test
    public void shouldKeepRowsAndColumns_whateverTheirSizeOrChildOrder() {
        for (int count : new int[] {2, 3, 4, 6}) {
            for (boolean row : new boolean[] {true, false}) {
                for (String direction : List.of("DOWN", "RIGHT")) {
                    tearDown();
                    setUp();
                    List<IDiagramModelArchimateObject> first = line("A", count, row, 20, 20, null);
                    List<IDiagramModelArchimateObject> second = line("B", count, row, 20, 900, null);
                    connectCrosswise(first, second);

                    layout("grouped", direction, null, true);

                    String context = count + (row ? " in a row, " : " in a column, ") + direction;
                    assertLine(context, first, row);
                    assertLine(context, second, row);
                }
            }
        }
    }

    @Test
    public void shouldKeepNestedRowsAndColumns_whenTheContainersAreGroupsOrElements() {
        var outer = fixture.group("Outer", 20, 20, 1200, 900, null);
        var inGroup = fixture.group("InnerGroup", 10, 40, 1000, 200, outer);
        var inElement = fixture.box("InnerElement", 10, 300, 300, 500, outer);
        List<IDiagramModelArchimateObject> row = children("R", 4, true, inGroup);
        List<IDiagramModelArchimateObject> column = children("C", 4, false, inElement);

        layout("grouped", "DOWN", null, true);

        assertLine("nested row", row, true);
        assertLine("nested column", column, false);
        assertLine("the two containers", List.of(inGroup, inElement), false);
    }

    @Test
    public void shouldKeepRowsAndColumns_whenATargetRatingRunsThePassesRepeatedly() {
        List<IDiagramModelArchimateObject> first = line("A", 5, true, 20, 20, null);
        List<IDiagramModelArchimateObject> second = line("B", 5, false, 20, 400, null);
        connectCrosswise(first, second);

        layout("grouped", "DOWN", "excellent", true);

        assertLine("row", first, true);
        assertLine("column", second, false);
    }

    @Test
    public void shouldKeepWhatTheOpenBatchMakesOfAContainer() {
        List<IDiagramModelArchimateObject> line = line("A", 4, true, 20, 20, null);
        fixture.dispatcher.beginBatch(SESSION, "row to column, then layout");
        for (int i = 0; i < line.size(); i++) {
            fixture.accessor.updateViewObject(SESSION, line.get(i).getId(), 10, 40 + i * 80, null, null, null,
                    null, null, null);
        }
        layout("grouped", "DOWN", null, true);
        fixture.dispatcher.endBatch(SESSION, true);

        assertLine("the queued column", line, false);
    }

    @Test
    public void shouldLayOutAGridAsItWouldWithoutTheOption() {
        List<Map<String, String>> results = new ArrayList<>();
        for (Boolean keep : new Boolean[] {true, false, null}) {
            tearDown();
            setUp();
            var grid = fixture.group("Grid", 20, 20, 400, 300, null);
            var scattered = fixture.group("Scattered", 20, 400, 700, 400, null);
            int[][] spots = {{10, 40}, {140, 75}, {60, 180}, {300, 60}, {450, 250}};
            List<IDiagramModelArchimateObject> a = new ArrayList<>();
            List<IDiagramModelArchimateObject> b = new ArrayList<>();
            for (int i = 0; i < 4; i++) {
                a.add(fixture.box("G" + i, 10 + (i % 2) * 140, 40 + (i / 2) * 80, 120, 55, grid));
            }
            for (int i = 0; i < 5; i++) {
                b.add(fixture.box("S" + i, spots[i][0], spots[i][1], 120, 55, scattered));
            }
            connectCrosswise(a, b.subList(0, 4));
            layout("grouped", "DOWN", null, keep);
            results.add(fixture.snapshot());
        }
        assertEquals("on as off", results.get(1), results.get(0));
        assertEquals("off as absent", results.get(2), results.get(1));
    }

    @Test
    public void shouldStillRearrangeARow_whenTheOptionIsOff() {
        for (Boolean keep : new Boolean[] {false, null}) {
            tearDown();
            setUp();
            List<IDiagramModelArchimateObject> row = line("A", 4, true, 20, 20, null);
            layout("grouped", "DOWN", null, keep);
            assertNotEquals("four in a group become a grid",
                    fixture.absolute(row.get(0))[1], fixture.absolute(row.get(3))[1]);
        }
    }

    @Test
    public void shouldRefuseTheOption_whenTheModeIsNotGrouped() {
        line("A", 4, true, 20, 20, null);
        Map<String, String> before = fixture.snapshot();
        for (String mode : new String[] {"auto", null}) {
            for (boolean keep : new boolean[] {true, false}) {
                try {
                    layout(mode, "DOWN", null, keep);
                    fail("accepted with mode " + mode);
                } catch (ModelAccessException e) {
                    assertEquals(ErrorCode.INVALID_PARAMETER, e.getErrorCode());
                    assertTrue(e.getMessage(), e.getMessage().contains("keepArrangements"));
                }
                assertEquals(before, fixture.snapshot());
                assertNull(fixture.stack.getUndoCommand());
            }
        }
    }

    @Test
    public void shouldShowTheOptionOnTheApprovalCard_onlyWhenItIsOn() {
        line("A", 4, true, 20, 20, null);
        line("B", 4, false, 20, 400, null);
        fixture.dispatcher.setApprovalModeProvider(() -> true);
        Map<String, String> before = fixture.snapshot();
        for (String target : new String[] {null, "good"}) {
            for (Boolean keep : new Boolean[] {true, false, null}) {
                layout("grouped", "DOWN", target, keep);
                var proposals = fixture.dispatcher.getPendingProposals(SESSION);
                Map<String, Object> card = proposals.get(proposals.size() - 1).proposedChanges();
                assertSame(Boolean.TRUE.equals(keep) ? Boolean.TRUE : null, card.get("keepArrangements"));
                assertEquals(Boolean.TRUE.equals(keep) ? 2 : null, card.get("arrangementsKept"));
                assertEquals("nothing is written before the approval", before, fixture.snapshot());
            }
        }
    }

    /** The reply names each container that was kept, in the order the view holds them, and no grid. */
    @Test
    public void shouldNameTheRowsAndColumnsItKept() {
        for (String target : new String[] {null, "excellent"}) {
            tearDown();
            setUp();
            var outer = fixture.group("Outer", 20, 20, 1200, 900, null);
            children("R", 4, true, fixture.group("InnerGroup", 10, 40, 1000, 200, outer));
            children("C", 4, false, fixture.box("InnerElement", 10, 300, 300, 500, outer));
            var grid = fixture.group("Grid", 20, 1000, 400, 300, null);
            for (int i = 0; i < 4; i++) {
                fixture.box("G" + i, 10 + (i % 2) * 140, 40 + (i / 2) * 80, 120, 55, grid);
            }
            line("Row", 3, true, 20, 1500, null);

            JsonNode kept = reply(target, true).get("keptArrangements");

            assertEquals("target " + target, List.of("Outer column", "InnerGroup row", "InnerElement column",
                    "GroupRow row"), names(kept));
            for (JsonNode entry : kept) {
                var container = (IDiagramModelObject) ArchimateModelUtils.getObjectByID(fixture.model,
                        entry.get("viewObjectId").asText());
                assertEquals("the id is the named container's", container.getName(), entry.get("name").asText());
            }
        }
    }

    @Test
    public void shouldAnswerAnEmptyList_whenNothingWasKept() {
        for (String target : new String[] {null, "good"}) {
            tearDown();
            setUp();
            var grid = fixture.group("Grid", 20, 20, 400, 300, null);
            for (int i = 0; i < 4; i++) {
                fixture.box("G" + i, 10 + (i % 2) * 140, 40 + (i / 2) * 80, 120, 55, grid);
            }
            JsonNode kept = reply(target, true).get("keptArrangements");
            assertEquals("[]", String.valueOf(kept));
        }
    }

    @Test
    public void shouldLeaveTheFieldOut_whenTheOptionIsOff() {
        for (String target : new String[] {null, "good"}) {
            for (Boolean keep : new Boolean[] {false, null}) {
                tearDown();
                setUp();
                line("A", 4, true, 20, 20, null);
                assertFalse(reply(target, keep).has("keptArrangements"));
            }
        }
    }

    /** Queued and proposed layouts answer with the same list. */
    @Test
    public void shouldNameWhatItKeeps_whenTheLayoutIsQueuedOrProposed() {
        line("A", 4, true, 20, 20, null);
        fixture.dispatcher.beginBatch(SESSION, "queued layout");
        assertEquals(List.of("GroupA row"), names(reply(null, true).get("keptArrangements")));
        fixture.dispatcher.endBatch(SESSION, false);
        fixture.dispatcher.setApprovalModeProvider(() -> true);
        assertEquals(List.of("GroupA row"), names(reply("good", true).get("keptArrangements")));
    }

    // ---- helpers ----

    private JsonNode reply(String targetRating, Boolean keep) {
        return new ObjectMapper().valueToTree(fixture.accessor.autoLayoutAndRoute(SESSION, fixture.viewId(),
                "grouped", "DOWN", 40, targetRating, null, keep).entity());
    }

    private static List<String> names(JsonNode kept) {
        List<String> names = new ArrayList<>();
        kept.forEach(entry -> names.add(entry.get("name").asText() + " " + entry.get("arrangement").asText()));
        return names;
    }

    private void layout(String mode, String direction, String targetRating, Boolean keep) {
        fixture.accessor.autoLayoutAndRoute(SESSION, fixture.viewId(), mode, direction, 40,
                targetRating, null, keep);
    }

    /** A group whose children stand in a line; their list runs against the order on the canvas. */
    private List<IDiagramModelArchimateObject> line(String name, int count, boolean row, int x, int y,
            IDiagramModelContainer parent) {
        return children(name, count, row, fixture.group("Group" + name, x, y,
                row ? 20 + count * 150 : 160, row ? 120 : 50 + count * 80, parent));
    }

    private List<IDiagramModelArchimateObject> children(String name, int count, boolean row,
            IDiagramModelContainer parent) {
        List<IDiagramModelArchimateObject> line = new ArrayList<>();
        for (int i = count - 1; i >= 0; i--) {
            line.add(0, fixture.box(name + i, row ? 10 + i * 150 : 10, row ? 40 : 40 + i * 80, 120, 55,
                    parent));
        }
        return line;
    }

    /** First to last, second to last but one: the second layout pass would want to undo this. */
    private void connectCrosswise(List<IDiagramModelArchimateObject> from,
            List<IDiagramModelArchimateObject> to) {
        for (int i = 0; i < from.size(); i++) {
            fixture.connect(from.get(i), to.get(to.size() - 1 - i));
        }
    }

    private void assertLine(String context, List<? extends IDiagramModelObject> line, boolean row) {
        int level = row ? 1 : 0;
        int along = row ? 0 : 1;
        for (int i = 1; i < line.size(); i++) {
            int[] previous = fixture.absolute(line.get(i - 1));
            int[] next = fixture.absolute(line.get(i));
            assertEquals(context + ": element " + i + " left the line", previous[level], next[level]);
            assertTrue(context + ": element " + i + " changed places", previous[along] < next[along]);
            assertFalse(context + ": elements overlap",
                    previous[along] + previous[along + 2] > next[along]);
        }
    }
}
