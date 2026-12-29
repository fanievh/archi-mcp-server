package net.vheerden.archi.mcp.model;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import com.archimatetool.model.IDiagramModelNote;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import net.vheerden.archi.mcp.response.dto.BulkOperation;
import net.vheerden.archi.mcp.response.dto.ViewPositionSpec;

/**
 * A height the caller gives is kept, and when Archi would cut the note's text at it, the response says so
 * and names the height the text needs: on every tool that takes a note's height, applied, queued or
 * awaiting approval. The needed height is checked against Archi's own note figure
 * ({@link ArchiFigureFixture}), and read from the serialized response. It needs a display.
 */
public class NoteHeightWarningTest {

    private static final String SESSION = ViewContentsFixture.SESSION;
    private static final String CODE = "NOTE_HEIGHT_TOO_SMALL";
    private static final int WIDTH = 220;
    private static final String BODY = "A note whose text wraps over several lines at this width, and whose height "
            + "the caller has chosen without knowing how tall Archi draws it.";

    private final ObjectMapper json = new ObjectMapper();
    private ArchiFigureFixture figures;
    private ViewContentsFixture f;
    private int needed;

    @Before
    public void setUp() throws Exception {
        figures = ArchiFigureFixture.install();
        f = new ViewContentsFixture("model-note-height");
        IDiagramModelNote probe = f.factory.createDiagramModelNote();
        probe.setContent(BODY);
        probe.setBounds(0, 0, WIDTH, 20);
        needed = 20 + ArchiFigureFixture.cut(probe);
    }

    @After
    public void tearDown() throws Exception {
        f.dispose();
        figures.close();
    }

    private IDiagramModelNote note(String id) {
        IDiagramModelNote note = f.note(f.view, id, 10, 10);
        note.setContent(BODY);
        note.setBounds(10, 10, WIDTH, 400);
        return note;
    }

    private List<JsonNode> warnings(Object dto) {
        List<JsonNode> found = new ArrayList<>();
        json.valueToTree(dto).path("structuredWarnings").forEach(w -> {
            if (CODE.equals(w.path("code").asText())) {
                found.add(w);
            }
        });
        return found;
    }

    private JsonNode assertWarned(Object dto, String noteId, int requiredHeight) {
        List<JsonNode> found = warnings(dto);
        assertEquals("one warning in " + json.valueToTree(dto), 1, found.size());
        JsonNode warning = found.get(0);
        assertEquals(requiredHeight, warning.path("requiredHeight").asInt());
        assertTrue(warning.path("message").asText(),
                warning.path("message").asText().contains(requiredHeight + " px"));
        assertEquals("update-view-object", warning.path("remediationTool").asText());
        assertEquals("[\"" + noteId + "\"]", warning.path("remediationViolatorIds").toString());
        return warning;
    }

    private Object add(Integer height) {
        return f.accessor.addNoteToView(SESSION, f.view.getId(), BODY, null, null, 10, 10, WIDTH, height, null,
                null, null).entity();
    }

    private Object update(String id, Integer height, StylingParams styling, String labelExpression) {
        return f.accessor.updateViewObject(SESSION, id, null, null, null, height, null, styling, null,
                labelExpression).entity();
    }

    private Object apply(ViewPositionSpec... positions) {
        return f.accessor.applyViewLayout(SESSION, f.view.getId(), List.of(positions), null, null).entity();
    }

    private static String idOf(Object dto) {
        return new ObjectMapper().valueToTree(dto).path("viewObjectId").asText();
    }

    @Test
    public void shouldWarn_whenANewNotesHeightIsOneRowShort() {
        Object dto = add(needed - 12);
        assertWarned(dto, idOf(dto), needed);
        assertEquals("the caller's height is kept", needed - 12,
                f.view.getChildren().get(0).getBounds().getHeight());
    }

    @Test
    public void shouldWarn_whenAnUpdatesHeightIsOneRowShort() {
        assertWarned(update(note("n").getId(), needed - 12, null, null), "n", needed);
    }

    @Test
    public void shouldWarnPerNote_whenAppliedPositionsAreOneRowShort() {
        note("short");
        note("fits");
        f.object(f.view, "box", f.element("e"), 400, 10, 120, 55);
        assertWarned(apply(new ViewPositionSpec("short", 10, 10, WIDTH, needed - 12),
                new ViewPositionSpec("fits", 10, 500, WIDTH, needed),
                new ViewPositionSpec("box", 400, 10, 120, 12)), "short", needed);
    }

    @Test
    public void shouldJudgeTheLastHeight_whenOneNoteIsPlacedTwice() {
        note("n");
        assertEquals(List.of(), warnings(apply(new ViewPositionSpec("n", 10, 10, WIDTH, 30),
                new ViewPositionSpec("n", 10, 10, WIDTH, needed))));
        assertWarned(apply(new ViewPositionSpec("n", 10, 10, WIDTH, 30),
                new ViewPositionSpec("n", 10, 10, WIDTH, 40)), "n", needed);
    }

    /** A later entry that only moves the note judges no height, so the earlier entry's warning stands. */
    @Test
    public void shouldKeepTheWarning_whenALaterEntryForTheNoteGivesNoHeight() {
        note("n");
        assertWarned(apply(new ViewPositionSpec("n", 10, 10, WIDTH, 30),
                new ViewPositionSpec("n", 60, 60, null, null)), "n", needed);
    }

    /** A later width with no height re-fits the note, so the earlier entry's warning is no longer due. */
    @Test
    public void shouldDropTheWarning_whenALaterEntryRefitsTheNoteByWidth() {
        IDiagramModelNote n = note("n");
        assertEquals(List.of(), warnings(apply(new ViewPositionSpec("n", 10, 10, WIDTH, 30),
                new ViewPositionSpec("n", 10, 10, WIDTH + 40, null))));
        assertTrue("re-fitted: " + n.getBounds().getHeight(), n.getBounds().getHeight() > 30);
    }

    /** apply-positions reports note heights and nothing else, whatever else an entry touches. */
    @Test
    public void shouldCarryOnlyNoteHeightWarnings_whenGroupsAndContainersAreAppliedToo() {
        note("n");
        var group = f.group(f.view, "g", 400, 10, 300, 200);
        f.object(group, "inner", f.element("e"), 10, 30, 120, 55);
        f.object(f.view, "sibling", f.element("e2"), 400, 260, 120, 55);
        Object dto = apply(new ViewPositionSpec("n", 10, 10, WIDTH, 30),
                new ViewPositionSpec("g", 400, 10, 100, 60),
                new ViewPositionSpec("inner", 10, 30, 300, 300));
        List<String> codes = new ArrayList<>();
        json.valueToTree(dto).path("structuredWarnings").forEach(w -> codes.add(w.path("code").asText()));
        assertEquals(List.of(CODE), codes);
    }

    /** The height may be given without a width, and is then measured at the width the note has. */
    @Test
    public void shouldWarn_whenAnAppliedPositionGivesOnlyAHeight() {
        note("n");
        assertWarned(apply(new ViewPositionSpec("n", null, null, null, needed - 12)), "n", needed);
    }

    @Test
    public void shouldWarnOnEachBulkRow() {
        note("n");
        JsonNode rows = json.valueToTree(f.accessor.executeBulk(SESSION, List.of(
                new BulkOperation("update-view-object", Map.of("viewObjectId", "n", "height", needed - 12)),
                new BulkOperation("add-note-to-view", Map.of("viewId", f.view.getId(), "content", BODY, "x", 10,
                        "y", 500, "width", WIDTH, "height", needed - 12)),
                new BulkOperation("update-view-object", Map.of("viewObjectId", "$1.id", "height", needed - 20)),
                new BulkOperation("update-view-object", Map.of("viewObjectId", "n", "height", needed))),
                "Heights", false).operations());
        String created = rows.get(1).path("entityId").asText();
        assertWarned(rows.get(0), "n", needed);
        assertWarned(rows.get(1), created, needed);
        assertWarned(rows.get(2), created, needed);
        assertEquals(List.of(), warnings(rows.get(3)));
    }

    @Test
    public void shouldWarnInABatch_andSayNothingIsAppliedYet() {
        note("n");
        f.dispatcher.beginBatch(SESSION, "heights");
        String message = assertWarned(update("n", needed - 12, null, null), "n", needed).path("message").asText();
        assertTrue(message, message.contains("queued"));
        assertWarned(apply(new ViewPositionSpec("n", 10, 10, WIDTH, needed - 12)), "n", needed);
        Object added = add(needed - 12);
        assertWarned(added, idOf(added), needed);
    }

    @Test
    public void shouldWarnOnAProposal_andSayItAwaitsApproval() {
        note("n");
        f.approval = true;
        String message = assertWarned(update("n", needed - 12, null, null), "n", needed).path("message").asText();
        assertTrue(message, message.contains("approv"));
        assertWarned(apply(new ViewPositionSpec("n", 10, 10, WIDTH, needed - 12)), "n", needed);
        Object added = add(needed - 12);
        message = assertWarned(added, idOf(added), needed).path("message").asText();
        assertTrue("the id of a proposed note is no handle: " + message, message.contains("id"));
    }

    @Test
    public void shouldNotWarn_whenTheHeightIsEnoughOrTheServerFits() {
        note("n");
        assertEquals(List.of(), warnings(add(needed)));
        assertEquals(List.of(), warnings(add(null)));
        assertEquals(List.of(), warnings(update("n", needed, null, null)));
        assertEquals(List.of(), warnings(apply(new ViewPositionSpec("n", 10, 10, WIDTH, needed))));
        assertEquals(List.of(), warnings(apply(new ViewPositionSpec("n", 10, 10, 150, null))));
    }

    /** Moving or recolouring a short note is not a choice of height. */
    @Test
    public void shouldNotWarn_whenTheCallGivesNoHeight() {
        note("n").getBounds().setHeight(needed - 30);
        assertEquals(List.of(), warnings(apply(new ViewPositionSpec("n", 50, 60, null, null))));
    }

    @Test
    public void shouldMeasureTheFontAndLabelExpressionTheSameCallWrites() {
        IDiagramModelNote note = note("n");
        Object large = update("n", needed, NoteFitRenderedHeightOracleTest.font(null, 20, null), null);
        assertWarned(large, "n", needed + ArchiFigureFixture.cut(note));

        note.setFont(null);
        Object longer = update("n", needed, null, "${content}\\none\\ntwo\\nthree");
        assertWarned(longer, "n", needed + ArchiFigureFixture.cut(note));
    }

    /** Above the height the server fits to, the caller has to set the height or widen the note. */
    @Test
    public void shouldGiveTheTrueHeight_whenItIsAboveTheFittingCap() {
        IDiagramModelNote note = note("n");
        note.setContent("word ".repeat(900).trim());
        note.getBounds().setHeight(600);
        int tall = 600 + ArchiFigureFixture.cut(note);
        assertTrue(tall > 600);

        String message = assertWarned(update("n", 600, null, null), "n", tall).path("message").asText();
        assertTrue(message, message.contains("widen"));
    }

    @Test
    public void shouldNotWarn_forALegendAnEmptyNoteOrAnotherObject() {
        IDiagramModelNote legend = note("legend");
        legend.setIsLegend(true);
        note("empty").setContent("  ");
        f.group(f.view, "group", 10, 600, 300, 300);
        assertEquals(List.of(), warnings(apply(new ViewPositionSpec("legend", 10, 10, WIDTH, 20),
                new ViewPositionSpec("empty", 10, 10, WIDTH, 5), new ViewPositionSpec("group", 10, 600, 300, 10))));
        assertEquals(List.of(), warnings(update("legend", 20, null, null)));
    }

    /** The figure belongs to this warning alone, and an unwarned call's reply is what it always was. */
    @Test
    public void shouldLeaveTheFieldsOut_whereThereIsNothingToSay() throws Exception {
        note("n");
        JsonNode clean = json.valueToTree(apply(new ViewPositionSpec("n", 10, 10, WIDTH, needed)));
        assertFalse(clean.toString(), clean.has("structuredWarnings"));
        String other = f.serve("update-view-object", Map.of("viewObjectId", "n", "labelExpression",
                "${property:Absent}", "height", 300));
        assertTrue(other, other.contains("LABEL_EXPRESSION_PROPERTY_MISSING"));
        assertFalse(other, other.contains("requiredHeight"));
    }
}
