package net.vheerden.archi.mcp.model;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.eclipse.gef.commands.Command;
import org.junit.After;
import org.junit.Test;

import com.archimatetool.model.IBounds;
import com.archimatetool.model.IDiagramModelArchimateObject;
import com.archimatetool.model.IDiagramModelGroup;

import net.vheerden.archi.mcp.response.dto.ApplyElementSpacingRecommendationsResultDto;
import net.vheerden.archi.mcp.response.dto.ApplyGroupSpacingRecommendationsResultDto;
import net.vheerden.archi.mcp.response.dto.ApplySpacingRecommendationsResultDto;
import net.vheerden.archi.mcp.response.dto.AssessLayoutResultDto;

/**
 * The spacing recommendation tools can enlarge the busiest element once. In a batch they start from the
 * rectangle the batch has queued for it: the enlargement never writes less than that, and no later step
 * writes less than the enlargement.
 *
 * <p>Display lane: the tools assess the view, which measures its text.</p>
 */
public class SpacingHubQueuedSizeTest {

    private static final String SESSION = AccessorViewFixture.SESSION;

    /** What the tools ask of a hub with eight connections. */
    private static final int ENLARGED_WIDTH = 310;
    private static final int ENLARGED_HEIGHT = 258;

    private interface Call {
        MutationResult<?> on(ArchiModelAccessorImpl accessor, String viewId);
    }

    private static final Map<String, Call> TOOLS = new LinkedHashMap<>();
    static {
        TOOLS.put("element", (a, v) -> a.applyElementSpacingRecommendations(SESSION, v, false, null, null));
        TOOLS.put("group", (a, v) -> a.applyGroupSpacingRecommendations(SESSION, v, false, null, null));
        TOOLS.put("both", (a, v) -> a.applySpacingRecommendations(SESSION, v, "both", false, null, null, null));
    }

    private AccessorViewFixture fixture;

    @After
    public void tearDown() {
        if (fixture != null) {
            fixture.dispose();
        }
    }

    /**
     * The later steps lay the hub out in its group again, each from the batch's rectangles. Whether the hub is
     * enlarged is what the same call decides with the resize applied first.
     */
    @Test
    public void aHubInAGroup_shouldEndAsWhenAppliedFirst_neverBelowTheQueuedSize() {
        for (int[] queued : new int[][] {{200, 100}, {120, 400}, {900, 55}, {320, 270}}) {
            for (String tool : TOOLS.keySet()) {
                assertEndsAsWhenAppliedFirst(tool, false, null, null, queued[0], queued[1]);
                IBounds hub = fixture.object("vo-Hub").getBounds();
                IBounds band = fixture.object("vo-HubBand").getBounds();
                assertTrue(tool + ": its group holds it: " + fixture.boxes(),
                        hub.getX() + hub.getWidth() <= band.getWidth()
                                && hub.getY() + hub.getHeight() <= band.getHeight());
            }
        }
    }

    @Test
    public void aLooseHub_shouldKeepItsQueuedPosition_andNeverShrinkBelowItsQueuedSize() {
        for (int[] queued : new int[][] {{1100, -500, 200, 100}, {1100, -500, 120, 300}, {1100, -600, 320, 270}}) {
            for (String tool : TOOLS.keySet()) {
                assertEndsAsWhenAppliedFirst(tool, true, queued[0], queued[1], queued[2], queued[3]);
                IBounds hub = fixture.object("vo-Hub").getBounds();
                assertEquals(tool, queued[0] + "," + queued[1], hub.getX() + "," + hub.getY());
            }
        }
    }

    private void assertEndsAsWhenAppliedFirst(String tool, boolean loose, Integer x, Integer y, int width,
            int height) {
        start(tool, loose);
        resizeHub(x, y, width, height);
        String applied = outcome(TOOLS.get(tool).on(fixture.accessor, fixture.viewId()).entity());

        start(tool, loose);
        queueHub(x, y, width, height);
        Map<String, String> stored = fixture.snapshot();
        Object reply = TOOLS.get(tool).on(fixture.accessor, fixture.viewId()).entity();
        assertEquals(tool + ": nothing moves before the commit", stored, fixture.snapshot());
        fixture.dispatcher.endBatch(SESSION, true);

        String context = tool + " " + width + "x" + height;
        assertEquals(context, applied, outcome(reply));
        IBounds hub = fixture.object("vo-Hub").getBounds();
        assertTrue(context + " ended at " + hub, hub.getWidth() >= width && hub.getHeight() >= height);
    }

    /** The combined tool spaces the groups after the elements, over the hub its first arm enlarged. */
    @Test
    public void theGroupArm_shouldKeepTheHubTheElementArmEnlarged() {
        start("both", false);
        queueHub(null, null, 120, 400);
        ApplySpacingRecommendationsResultDto reply = fixture.accessor.applySpacingRecommendations(SESSION,
                fixture.viewId(), "both", false, null, 600, null).entity();
        fixture.dispatcher.endBatch(SESSION, true);
        String context = "element " + reply.elementAppliedDeltas() + ", group " + reply.groupAppliedDeltas() + " "
                + reply.groupTerminationReason();
        assertFalse("fixture: the element arm took steps: " + context, reply.elementAppliedDeltas().isEmpty());
        assertFalse("fixture: the group arm took steps: " + context, reply.groupAppliedDeltas().isEmpty());
        assertHub(context, ENLARGED_WIDTH, 400);
    }

    /**
     * Whether the hub is too small is asked of the size the batch leaves it at, so a shrunk hub is enlarged.
     * The loose one is moved as well, and the steps are compared with a view that shows it at its new place.
     */
    @Test
    public void aHubTheBatchShrank_shouldBeEnlarged_asWhenTheResizeIsAppliedFirst() {
        for (boolean loose : new boolean[] {false, true}) {
            Integer x = loose ? 900 : null;
            Integer y = loose ? -400 : null;
            for (String tool : TOOLS.keySet()) {
                String context = tool + ", loose " + loose;
                startWithALargeHub(tool, loose);
                resizeHub(x, y, 120, 55);
                TOOLS.get(tool).on(fixture.accessor, fixture.viewId());
                assertHub(context + ": fixture: applied first", ENLARGED_WIDTH, ENLARGED_HEIGHT);

                startWithALargeHub(tool, loose);
                queueHub(x, y, 120, 55);
                run(tool);
                assertHub(context, ENLARGED_WIDTH, ENLARGED_HEIGHT);
            }
        }
    }

    /**
     * The steps are compared with a starting view that shows the hub shrunk. Compared with the stored view and
     * its large hub, every step here rates worse, none is kept, and the hub stays too small.
     */
    @Test
    public void aLooseHubTheBatchOnlyShrank_shouldBeEnlarged_byTheToolsThatSpaceElements() {
        for (String tool : List.of("element", "both")) {
            assertEnlargedAsWhenAppliedFirst(tool, () -> start(tool, true, 320, 270));
        }
    }

    @Test
    public void aGroupedHubTheBatchOnlyShrank_shouldBeEnlarged_byEachTool() {
        for (String tool : TOOLS.keySet()) {
            assertEnlargedAsWhenAppliedFirst(tool, () -> {
                start(tool, false, 320, 270);
                fixture.object("vo-HubBand").setBounds(20, 20, 2200, 400);
                fixture.object("vo-Hub").setBounds(400, 60, 320, 270);
                fixture.object("vo-Leaves").setBounds(20, 472, 2200, 900);
            });
        }
    }

    /** Smaller on one side is enough, also when the other side grew; and the reply's before is the view as stored. */
    @Test
    public void aLooseHubTheBatchMadeLowerOnly_shouldEndAsWhenTheResizeIsAppliedFirst() {
        Integer[][] places = {{null, null}, {300, -500}, {700, -600}, {1100, -500}, {1500, -400}, {900, -700}};
        for (int width : new int[] {320, 900}) {
            for (Integer[] at : places) {
                String context = width + "x55 at " + at[0] + "," + at[1];
                start("element", true, 320, 270);
                resizeHub(at[0], at[1], width, 55);
                TOOLS.get("element").on(fixture.accessor, fixture.viewId());
                String applied = fixture.boxes().get("vo-Hub");

                start("element", true, 320, 270);
                AssessLayoutResultDto stored = fixture.accessor.assessLayout(fixture.viewId());
                queueHub(at[0], at[1], width, 55);
                var reply = (ApplyElementSpacingRecommendationsResultDto) TOOLS.get("element")
                        .on(fixture.accessor, fixture.viewId()).entity();
                fixture.dispatcher.endBatch(SESSION, true);
                assertEquals(context, applied, fixture.boxes().get("vo-Hub"));
                assertEquals(context, stored, reply.before());
            }
        }
    }

    /** Where the batch puts the loose hub, as x, y, width, height; it is stored at 900,-400 with 320x270. */
    private static final int[][] LOOSE_HUBS = {
            {900, -400, 120, 55}, {900, -400, 200, 100}, {900, -400, 120, 270}, {900, -400, 320, 55},
            {900, -400, 900, 55}, {900, -400, 500, 400}, {300, -400, 120, 55}, {300, -500, 200, 100},
            {700, -600, 120, 55}, {1100, -500, 120, 55}, {1100, -500, 200, 100}, {1500, -400, 120, 55},
            {900, -700, 320, 270}, {1900, -300, 120, 270}, {20, -200, 120, 55}, {2300, 100, 120, 55},
            {2300, 600, 200, 100}};

    /** What the reply says about the steps, and where every box ends. */
    private String outcome(Object reply) {
        String steps = switch (reply) {
            case ApplyElementSpacingRecommendationsResultDto r -> r.currentSpacingPx() + " " + r.targetSpacingPx()
                    + " " + r.terminationReason() + r.appliedDeltas() + r.densityFloorDiagnosis();
            case ApplyGroupSpacingRecommendationsResultDto r -> r.currentSpacingPx() + " " + r.targetSpacingPx()
                    + " " + r.terminationReason() + r.appliedDeltas() + r.densityFloorDiagnosis();
            case ApplySpacingRecommendationsResultDto r -> r.elementTerminationReason() + r.elementAppliedDeltas()
                    + r.elementDensityFloorDiagnosis() + r.groupTerminationReason() + r.groupAppliedDeltas()
                    + r.groupDensityFloorDiagnosis();
            default -> throw new AssertionError(reply);
        };
        return steps + " " + fixture.boxes();
    }

    @Test
    public void aLooseHubTheBatchPlaced_shouldGiveWhatItGivesWhenAppliedFirst() {
        List<String> different = new java.util.ArrayList<>();
        for (int[] at : LOOSE_HUBS) {
            for (String tool : TOOLS.keySet()) {
                start(tool, true, 320, 270);
                resizeHub(at[0], at[1], at[2], at[3]);
                String applied = outcome(TOOLS.get(tool).on(fixture.accessor, fixture.viewId()).entity());

                start(tool, true, 320, 270);
                queueHub(at[0], at[1], at[2], at[3]);
                Map<String, String> stored = fixture.snapshot();
                Object reply = TOOLS.get(tool).on(fixture.accessor, fixture.viewId()).entity();
                assertEquals("nothing moves before the commit", stored, fixture.snapshot());
                fixture.dispatcher.endBatch(SESSION, true);
                String batched = outcome(reply);
                if (!applied.equals(batched)) {
                    different.add(tool + " " + Arrays.toString(at) + "\n  applied " + applied + "\n  batched " + batched);
                }
            }
        }
        assertEquals(different.size() + " of " + LOOSE_HUBS.length * TOOLS.size() + " differ: "
                + String.join("\n", different), 0, different.size());
    }

    /** The spacing read first, and the density: moved children and groups count where the batch puts them. */
    @Test
    public void currentSpacingAndDensity_shouldBeReadFromTheQueuedRectangles() {
        for (String tool : TOOLS.keySet()) {
            String[] outcomes = new String[2];
            for (int batched = 0; batched < 2; batched++) {
                start(tool, false);
                if (batched == 1) {
                    fixture.dispatcher.beginBatch(SESSION, "move and space");
                }
                for (int i = 0; i < 8; i++) { // 20 px apart instead of 66
                    moveTo("vo-Leaf" + i, 20 + i % 3 * 140, 60 + i / 3 * 75);
                }
                moveTo("vo-Leaves", 20, 240);
                Object reply = TOOLS.get(tool).on(fixture.accessor, fixture.viewId()).entity();
                if (batched == 1) {
                    fixture.dispatcher.endBatch(SESSION, true);
                }
                outcomes[batched] = outcome(reply);
            }
            assertEquals(tool, outcomes[0], outcomes[1]);
        }
    }

    /** The tools fit groups to their contents; a size the caller asked for in the batch is still the least they give. */
    @Test
    public void aGroupSizeTheCallerQueued_shouldStayTheLeast_withEachTool() {
        for (String tool : TOOLS.keySet()) {
            for (String group : List.of("vo-HubBand", "vo-Leaves")) {
                start(tool, false);
                fixture.dispatcher.beginBatch(SESSION, "size a group and space");
                fixture.accessor.updateViewObject(SESSION, group, null, null, 4000, 2500, null, null, null, null, null,
                        null, null, null, null);
                String context = tool + " " + group;
                Object reply = TOOLS.get(tool).on(fixture.accessor, fixture.viewId()).entity();
                fixture.dispatcher.endBatch(SESSION, true);

                assertTrue(context + ": fixture: steps are kept in each arm: " + outcome(reply), switch (reply) {
                    case ApplyElementSpacingRecommendationsResultDto r -> !r.appliedDeltas().isEmpty();
                    case ApplyGroupSpacingRecommendationsResultDto r -> !r.appliedDeltas().isEmpty();
                    case ApplySpacingRecommendationsResultDto r -> !r.elementAppliedDeltas().isEmpty()
                            && !r.groupAppliedDeltas().isEmpty();
                    default -> false;
                });
                IBounds size = fixture.object(group).getBounds();
                assertTrue(context + ": " + size, size.getWidth() >= 4000 && size.getHeight() >= 2500);
            }
        }
    }

    private void moveTo(String id, int x, int y) {
        fixture.accessor.updateViewObject(SESSION, id, x, y, null, null, null, null, null, null, null, null, null, null,
                null);
    }

    private void assertEnlargedAsWhenAppliedFirst(String tool, Runnable view) {
        view.run();
        resizeHub(null, null, 120, 55);
        TOOLS.get(tool).on(fixture.accessor, fixture.viewId());
        assertHub(tool + ": fixture: applied first", ENLARGED_WIDTH, ENLARGED_HEIGHT);

        view.run();
        fixture.dispatcher.beginBatch(SESSION, "resize and space");
        resizeHub(null, null, 120, 55);
        TOOLS.get(tool).on(fixture.accessor, fixture.viewId());
        fixture.dispatcher.endBatch(SESSION, true);
        assertHub(tool, ENLARGED_WIDTH, ENLARGED_HEIGHT);
    }

    /** A view too dense to space is refused before the loop, with a diagnosis that quotes the hub. */
    @Test
    public void theDiagnosis_shouldQuoteTheHubAtItsQueuedSize() {
        for (String tool : TOOLS.keySet()) {
            startDense();
            queueHub(210, 170, 320, 270); // below the other boxes, so that only its size is unusual
            Object reply = TOOLS.get(tool).on(fixture.accessor, fixture.viewId()).entity();
            List<String> diagnoses = diagnoses(reply);
            fixture.dispatcher.endBatch(SESSION, true);

            for (String diagnosis : diagnoses) { // one per arm
                assertNotNull(tool + ": fixture: every arm is refused: " + outcome(reply), diagnosis);
                assertTrue(tool + ": " + diagnosis, diagnosis.contains("The dominant hub is 320x270px"));
                assertFalse(tool + ": " + diagnosis,
                        diagnosis.contains("120x55") || diagnosis.contains("under-sized"));
            }
            assertHub(tool, 320, 270);
        }
    }

    /** The first arm's enlargement is newer than the size the batch queued, so the second arm judges that one. */
    @Test
    public void theGroupArm_shouldJudgeTheHubTheElementArmEnlarged_notTheQueuedOne() {
        startWithALargeHub("both", false);
        queueHub(null, null, 120, 55);
        ApplySpacingRecommendationsResultDto reply = fixture.accessor.applySpacingRecommendations(SESSION,
                fixture.viewId(), "both", false, null, 600, null).entity();
        fixture.dispatcher.endBatch(SESSION, true);

        assertFalse("fixture: the element arm took steps", reply.elementAppliedDeltas().isEmpty());
        String diagnosis = reply.groupDensityFloorDiagnosis();
        assertNotNull("the enlarged hub is large enough, so the group arm stops: " + reply.groupTerminationReason(),
                diagnosis);
        assertTrue(diagnosis, diagnosis.contains("The dominant hub is 310x258px"));
        assertFalse(diagnosis, diagnosis.contains("under-sized"));
        assertHub("both", ENLARGED_WIDTH, ENLARGED_HEIGHT);
    }

    @Test
    public void rectanglesThatCannotBeRead_shouldLeaveTheStoredViewToBeMeasured() {
        start("element", false);
        Map<String, String> stored = fixture.snapshot();
        AssessLayoutResultDto before = fixture.accessor.assessLayout(fixture.viewId());
        try (QueuedRectanglesOnView queued = new QueuedRectanglesOnView(Runnable::run)) {
            queued.show(fixture.view, () -> {
                throw new IllegalStateException("unreadable");
            });

            assertEquals(stored, fixture.snapshot());
            assertTrue("the stored view's assessment is used", before == queued.assessed(before, () -> {
                throw new AssertionError("assessed again");
            }));
        }
        assertEquals(stored, fixture.snapshot());
    }

    /** Outside a batch, and in one that queued nothing, the enlargement is what it always was. */
    @Test
    public void withNothingQueued_shouldEnlargeAlike() {
        for (boolean loose : new boolean[] {false, true}) {
            for (String tool : TOOLS.keySet()) {
                start(tool, loose);
                TOOLS.get(tool).on(fixture.accessor, fixture.viewId());
                Map<String, String> applied = fixture.snapshot();
                assertHub(tool + ": fixture: loose " + loose, ENLARGED_WIDTH, ENLARGED_HEIGHT);

                start(tool, loose);
                fixture.dispatcher.beginBatch(SESSION, "spacing");
                run(tool);
                assertEquals(tool, applied, fixture.snapshot());
            }
        }
    }

    private void queueHub(Integer x, Integer y, int width, int height) {
        fixture.dispatcher.beginBatch(SESSION, "resize and space");
        resizeHub(x, y, width, height);
    }

    private void resizeHub(Integer x, Integer y, int width, int height) {
        fixture.accessor.updateViewObject(SESSION, "vo-Hub", x, y, width, height, null, null, null, null, null, null,
                null, null, null);
    }

    private void run(String tool) {
        Map<String, String> before = fixture.snapshot();
        MutationResult<?> reply = TOOLS.get(tool).on(fixture.accessor, fixture.viewId());
        assertTrue(tool + ": fixture: steps are queued " + fixture.boxes(), reply.isBatched());
        assertEquals(tool + ": nothing moves before the commit", before, fixture.snapshot());
        fixture.dispatcher.endBatch(SESSION, true);
    }

    private void assertHub(String context, int width, int height) {
        IBounds hub = fixture.object("vo-Hub").getBounds();
        assertEquals(context, width + "x" + height, hub.getWidth() + "x" + hub.getHeight());
    }

    private static List<String> diagnoses(Object reply) {
        return switch (reply) {
            case ApplyElementSpacingRecommendationsResultDto element ->
                    Collections.singletonList(element.densityFloorDiagnosis());
            case ApplyGroupSpacingRecommendationsResultDto group ->
                    Collections.singletonList(group.densityFloorDiagnosis());
            case ApplySpacingRecommendationsResultDto both ->
                    Arrays.asList(both.elementDensityFloorDiagnosis(), both.groupDensityFloorDiagnosis());
            default -> throw new AssertionError(reply);
        };
    }

    private void start(String tool, boolean loose) {
        start(tool, loose, 120, 55);
    }

    /** A loose one stands left of the middle, where the lines to it run through more boxes. */
    private void startWithALargeHub(String tool, boolean loose) {
        start(tool, loose, 320, 270);
        if (loose) {
            fixture.object("vo-Hub").setBounds(300, -400, 320, 270);
        }
    }

    private void start(String tool, boolean loose, int hubWidth, int hubHeight) {
        newFixture();
        IDiagramModelGroup band = fixture.group("HubBand", 20, 20, 2200, 200, null);
        IDiagramModelArchimateObject side = fixture.box("Side", 1700, 60, 120, 55, band);
        IDiagramModelArchimateObject hub = fixture.box("Hub", loose ? 900 : 20, loose ? -400 : 60, hubWidth, hubHeight,
                loose ? null : band);
        IDiagramModelGroup leaves = fixture.group("Leaves", 20, 452, 2200, 900, null);
        for (int i = 0; i < 8; i++) {
            fixture.connect(fixture.box("Leaf" + i, 20 + i % 3 * 186, 60 + i / 3 * 121, 120, 55, leaves), hub);
        }
        if (loose && tool.equals("group")) { // which spaces groups only when something joins them
            for (int i = 0; i < 5; i++) {
                fixture.connect(side, (IDiagramModelArchimateObject) fixture.object("vo-Leaf" + i));
            }
        }
    }

    /** A small hub among boxes packed so tightly that no spacing step can reach the band the tools aim for. */
    private void startDense() {
        newFixture();
        IDiagramModelGroup upper = fixture.group("Upper", 20, 20, 540, 180, null);
        IDiagramModelGroup lower = fixture.group("Lower", 20, 490, 540, 310, null);
        IDiagramModelArchimateObject hub = fixture.box("Hub", 10, 40, 120, 55, upper);
        for (int i = 0; i < 7; i++) {
            fixture.box("Top" + i, 10 + (i + 1) % 4 * 130, 40 + (i + 1) / 4 * 65, 120, 55, upper);
        }
        for (int i = 0; i < 16; i++) {
            IDiagramModelArchimateObject leaf = fixture.box("Leaf" + i, 10 + i % 4 * 130, 40 + i / 4 * 65, 120, 55,
                    lower);
            fixture.connect(leaf, i % 2 == 0 ? hub
                    : (IDiagramModelArchimateObject) fixture.object("vo-Top" + (6 - i / 2 % 7)));
        }
    }

    private void newFixture() {
        tearDown();
        fixture = new AccessorViewFixture((manager, dispatcher) -> new ArchiModelAccessorImpl(manager, dispatcher) {
            @Override
            Command loopCommand(Command merged) {
                return AccessorViewFixture.plain(merged);
            }
        });
    }
}
