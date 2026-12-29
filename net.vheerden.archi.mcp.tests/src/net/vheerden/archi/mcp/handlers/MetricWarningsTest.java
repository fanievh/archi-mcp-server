package net.vheerden.archi.mcp.handlers;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.io.IOException;
import java.lang.reflect.RecordComponent;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;

import org.junit.Test;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;

import io.modelcontextprotocol.spec.McpSchema;
import net.vheerden.archi.mcp.RepoFiles;
import net.vheerden.archi.mcp.model.BaseTestAccessor;
import net.vheerden.archi.mcp.registry.CommandRegistry;
import net.vheerden.archi.mcp.registry.ToolTexts;
import net.vheerden.archi.mcp.response.ResponseFormatter;
import net.vheerden.archi.mcp.response.dto.AssessLayoutResultDto;
import net.vheerden.archi.mcp.response.dto.ViewDto;
import net.vheerden.archi.mcp.session.SessionManager;

/**
 * A warning about one metric that left the {@code assess-layout} description is in the reply that reports a
 * finding for that metric, word for word and once, and in no other reply.
 *
 * <p>{@code testdata/moved-guards.tsv} lists each moved warning: the tool, the result field that holds the
 * metric, the kind, and the sentence. Every row is called through the registry, in both reply modes.</p>
 */
public class MetricWarningsTest {

    /** The metrics the all-views map reports; no other metric's warning belongs in that reply. */
    private static final Set<String> SWEPT = Set.of("cousinOverlapCount", "ownIconOverLabelCount",
            "parentLabelObscuredCount");

    @Test
    public void everyMovedWarning_shouldBeInTheReplyOnce_whenItsMetricHasAFinding() throws Exception {
        List<String> problems = new ArrayList<>();
        for (Map.Entry<String, List<String>> metric : movedWarnings().entrySet()) {
            for (boolean full : new boolean[] {false, true}) {
                Map<String, Object> reply = assess(full, Map.of("viewId", "v1"), finding(metric.getKey()));
                for (String sentence : metric.getValue()) {
                    expectOnce(reply, full, metric.getKey(), sentence, problems);
                }
            }
        }
        assertEquals(List.of(), problems);
    }

    @Test
    public void noMovedWarning_shouldBeInTheReply_whenItsMetricIsClean() throws Exception {
        Map<String, List<String>> moved = movedWarnings();
        for (boolean full : new boolean[] {false, true}) {
            List<String> clean = steps(assess(full, Map.of("viewId", "v1"), clean()));
            for (String metric : moved.keySet()) {
                assertFalse(metric + " is clean: " + clean, labelled(clean, metric));
            }
            // And one metric's finding brings no other metric's warnings.
            for (String metric : moved.keySet()) {
                List<String> steps = steps(assess(full, Map.of("viewId", "v1"), finding(metric)));
                for (String other : moved.keySet()) {
                    assertEquals("finding " + metric + ", warnings of " + other, metric.equals(other),
                            labelled(steps, other));
                }
            }
        }
    }

    /** The description asks for action below 0.5, so a merely fair hub-port score brings no warning. */
    @Test
    public void theHubPortWarning_shouldFollowTheScoreItNames() throws Exception {
        assertTrue(labelled(steps(assess(false, Map.of("viewId", "v1"), with("hubPortQualityScore", 0.49))),
                "hubPortQualityScore"));
        assertFalse(labelled(steps(assess(false, Map.of("viewId", "v1"), with("hubPortQualityScore", 0.5))),
                "hubPortQualityScore"));
    }

    /** The count is null when the viewpoint could not be read: that is no finding, and must not fail the call. */
    @Test
    public void anUncountedViewpoint_shouldBringNoWarning() throws Exception {
        assertFalse(labelled(steps(assess(false, Map.of("viewId", "v1"), with("viewpointNonConformingCount", null))),
                "viewpointNonConformingCount"));
    }

    @Test
    public void anAllViewsReply_shouldCarryAWarningOnce_whenSeveralViewsHaveTheFinding() throws Exception {
        Map<String, List<String>> moved = movedWarnings();
        List<String> problems = new ArrayList<>();
        for (boolean full : new boolean[] {false, true}) {
            for (String metric : moved.keySet()) {
                Map<String, Object> reply = assess(full, Map.of("scope", "all-views"), finding(metric), clean(),
                        finding(metric));
                if (SWEPT.contains(metric)) {
                    for (String sentence : moved.get(metric)) {
                        expectOnce(reply, full, metric, sentence, problems);
                    }
                } else {
                    assertFalse("the map does not report " + metric, labelled(steps(reply), metric));
                }
            }
            List<String> none = steps(assess(full, Map.of("scope", "all-views"), clean(), clean()));
            for (String metric : moved.keySet()) {
                assertFalse(metric + " is clean on every view", labelled(none, metric));
            }
        }
        assertEquals(List.of(), problems);
    }

    /**
     * The served texts and the reviewed list are the same warnings: none is reworded, added or left out. A
     * metric can have more than one entry, so only the characters and not the grouping are compared.
     */
    @Test
    public void theServedWarnings_shouldBeExactlyTheListedSentences() throws Exception {
        for (Map.Entry<String, List<String>> metric : movedWarnings().entrySet()) {
            String prefix = metric.getKey() + ": ";
            List<String> own = steps(assess(false, Map.of("viewId", "v1"), finding(metric.getKey()))).stream()
                    .filter(step -> step.startsWith(prefix)).toList();
            for (String sentence : metric.getValue()) {
                assertEquals(sentence, 1, own.stream().filter(e -> ToolTexts.standsWholeIn(sentence, e)).count());
            }
            assertEquals(metric.getKey() + " has text beside the listed sentences: " + own,
                    metric.getValue().stream().mapToInt(String::length).sum() + metric.getValue().size()
                            - own.size(),
                    own.stream().mapToInt(entry -> entry.length() - prefix.length()).sum());
        }
    }

    /**
     * A read-only server drops an entry that names a tool it does not offer. A sentence that names none must
     * not go with it: it says what the count means, and a reader of the model needs that too. The exception is
     * a sentence that only makes sense next to one naming such a tool ({@code testdata/moved-dependents.tsv}).
     */
    @Test
    public void aReadOnlyServer_shouldKeepEverySentenceThatNamesNoWithheldTool() throws Exception {
        Map<String, String> dependents = dependents();
        List<String> problems = new ArrayList<>();
        Set<String> lostWithTheirNeighbour = new TreeSet<>();
        for (boolean full : new boolean[] {false, true}) {
            for (Map.Entry<String, List<String>> metric : movedWarnings().entrySet()) {
                List<String> own = steps(assessReadOnly(full, finding(metric.getKey()))).stream()
                        .filter(step -> step.startsWith(metric.getKey() + ": ")).toList();
                for (String sentence : metric.getValue()) {
                    boolean served = own.stream().anyMatch(entry -> ToolTexts.standsWholeIn(sentence, entry));
                    boolean expected = !namesAWriteToolWithItsNeighbours(sentence, dependents);
                    if (served != expected) {
                        problems.add(metric.getKey() + (served ? " serves: " : " lost: ") + sentence);
                    }
                    if (!expected && !namesAWriteTool(sentence)) {
                        lostWithTheirNeighbour.add(metric.getKey());
                    }
                }
            }
        }
        assertEquals(List.of(), problems);
        assertEquals("metrics that lose a sentence naming no withheld tool", new TreeSet<>(Set.of("noteClipCount",
                "connectionRedundantBendpointCount", "offFaceParallelTerminalCount")), lostWithTheirNeighbour);
    }

    /** A sentence that refers to its neighbour is read with it, so the two stay in one entry, side by side. */
    @Test
    public void aDependentSentence_shouldStayNextToItsNeighbour() throws Exception {
        Map<String, List<String>> moved = movedWarnings();
        for (Map.Entry<String, String> pair : dependents().entrySet()) {
            String metric = moved.entrySet().stream().filter(m -> m.getValue().contains(pair.getKey()))
                    .findFirst().orElseThrow().getKey();
            assertTrue(metric + " separates \"" + pair.getKey() + "\" from its neighbour",
                    steps(assess(false, Map.of("viewId", "v1"), finding(metric))).stream()
                            .anyMatch(entry -> entry.contains(pair.getValue() + " " + pair.getKey())));
        }
    }

    // ---- helpers ------------------------------------------------------------------------------------

    private static void expectOnce(Map<String, Object> reply, boolean full, String metric, String sentence,
            List<String> problems) {
        String field = full ? "nextSteps" : "warnings";
        String other = full ? "warnings" : "nextSteps";
        long own = strings(reply, field).stream()
                .filter(s -> s.startsWith(metric + ": ") && ToolTexts.standsWholeIn(sentence, s)).count();
        long elsewhere = strings(reply, other).stream().filter(s -> s.startsWith(metric + ": ")).count();
        if (own != 1 || elsewhere != 0) {
            problems.add((full ? "full " : "compact ") + metric + ": " + own + " in " + field + ", " + elsewhere
                    + " in " + other + ": \"" + sentence + "\"");
        }
    }

    private static boolean labelled(List<String> steps, String metric) {
        return steps.stream().anyMatch(s -> s.startsWith(metric + ": "));
    }

    private static List<String> steps(Map<String, Object> reply) {
        List<String> all = new ArrayList<>(strings(reply, "warnings"));
        all.addAll(strings(reply, "nextSteps"));
        return all;
    }

    @SuppressWarnings("unchecked")
    private static List<String> strings(Map<String, Object> reply, String field) {
        return (List<String>) reply.getOrDefault(field, List.of());
    }

    /** The moved warnings by metric, in the order of the list. */
    private static Map<String, List<String>> movedWarnings() throws IOException {
        Map<String, List<String>> moved = new LinkedHashMap<>();
        for (String line : RepoFiles.read("net.vheerden.archi.mcp.tests/testdata/moved-guards.tsv").split("\n")) {
            String[] cells = line.split("\t", 4);
            assertEquals("tool, metric, kind, sentence: " + line, 4, cells.length);
            assertEquals("assess-layout", cells[0]);
            moved.computeIfAbsent(cells[1], key -> new ArrayList<>()).add(cells[3]);
        }
        assertTrue("moved-guards.tsv lists " + moved.size() + " metrics", moved.size() > 20);
        return moved;
    }

    /** Each moved sentence that refers to another moved one, with that neighbour. */
    private static Map<String, String> dependents() throws IOException {
        Map<String, String> pairs = new LinkedHashMap<>();
        for (String line : RepoFiles.read("net.vheerden.archi.mcp.tests/testdata/moved-dependents.tsv")
                .split("\n")) {
            String[] cells = line.split("\t");
            pairs.put(cells[1], cells[2]);
        }
        assertFalse(pairs.isEmpty());
        return pairs;
    }

    private static boolean namesAWriteTool(String sentence) {
        return ToolAccess.table().entrySet().stream().filter(tool -> tool.getValue().access() != ToolAccess.READ)
                .anyMatch(tool -> Pattern.compile("(?<![a-z-])" + Pattern.quote(tool.getKey()) + "(?![a-z-])")
                        .matcher(sentence).find());
    }

    /** Whether the sentence, or any sentence it must stay with, in either direction, names a write tool. */
    private static boolean namesAWriteToolWithItsNeighbours(String sentence, Map<String, String> dependents) {
        Set<String> group = new LinkedHashSet<>(Set.of(sentence));
        boolean grew = true;
        while (grew) {
            grew = false;
            for (Map.Entry<String, String> pair : dependents.entrySet()) {
                if (group.contains(pair.getKey()) || group.contains(pair.getValue())) {
                    grew |= group.add(pair.getKey()) | group.add(pair.getValue());
                }
            }
        }
        return group.stream().anyMatch(MetricWarningsTest::namesAWriteTool);
    }

    private static AssessLayoutResultDto finding(String metric) throws Exception {
        return "hubPortQualityScore".equals(metric) ? with(metric, 0.2) : with(metric, 1);
    }

    private static AssessLayoutResultDto clean() throws Exception {
        return with(null, null);
    }

    /** A clean, rated result with one field set: every count 0, every score at its clean value. */
    private static AssessLayoutResultDto with(String field, Object value) throws Exception {
        RecordComponent[] components = AssessLayoutResultDto.class.getRecordComponents();
        Object[] args = new Object[components.length];
        boolean set = field == null;
        for (int i = 0; i < components.length; i++) {
            Class<?> type = components[i].getType();
            String name = components[i].getName();
            if (name.equals(field)) {
                args[i] = value;
                set = true;
            } else if (name.equals("overallRating")) {
                args[i] = "excellent";
            } else if (name.equals("alignmentScore")) {
                args[i] = 100;
            } else if (type == int.class || type == Integer.class) {
                args[i] = 0;
            } else if (type == double.class) {
                args[i] = name.endsWith("Score") ? 1.0 : name.equals("hubNeighbourClearanceMin") ? -1.0 : 0.0;
            } else if (type == boolean.class) {
                args[i] = false;
            }
        }
        assertTrue("AssessLayoutResultDto has no field " + field, set);
        return AssessLayoutResultDto.class.getDeclaredConstructor(Arrays.stream(components)
                .map(RecordComponent::getType).toArray(Class<?>[]::new)).newInstance(args);
    }

    /** Calls the tool as a client does; the n-th view's result is the n-th argument. */
    private static Map<String, Object> assess(boolean full, Map<String, Object> arguments,
            AssessLayoutResultDto... results) throws Exception {
        return call(full, false, arguments, results);
    }

    private static Map<String, Object> assessReadOnly(boolean full, AssessLayoutResultDto result)
            throws Exception {
        return call(full, true, Map.of("viewId", "v1"), result);
    }

    private static Map<String, Object> call(boolean full, boolean readOnly, Map<String, Object> arguments,
            AssessLayoutResultDto... results) throws Exception {
        BaseTestAccessor accessor = new BaseTestAccessor(true) {
            @Override
            public List<ViewDto> getViews(String viewpointFilter) {
                List<ViewDto> views = new ArrayList<>();
                for (int i = 1; i <= results.length; i++) {
                    views.add(new ViewDto("v" + i, "View " + i, null, null, null, null, null));
                }
                return views;
            }

            @Override
            public AssessLayoutResultDto assessLayout(String viewId, boolean includeViolatorIds) {
                return results[Integer.parseInt(viewId.substring(1)) - 1];
            }
        };
        CommandRegistry registry = new CommandRegistry();
        registry.setFullReplies(full);
        HandlerRegistrar.registerAll(accessor, new ResponseFormatter(), registry,
                new SessionManager(SearchHandler.VALID_TYPES, SearchHandler.VALID_LAYERS), readOnly);
        McpSchema.CallToolResult result = registry.getToolSpecifications().stream()
                .filter(spec -> spec.tool().name().equals("assess-layout")).findFirst().orElseThrow()
                .callHandler().apply(null, new McpSchema.CallToolRequest("assess-layout", arguments));
        String text = ((McpSchema.TextContent) result.content().get(0)).text();
        assertFalse(text, Boolean.TRUE.equals(result.isError()));
        return new ObjectMapper().readValue(text, new TypeReference<Map<String, Object>>() {});
    }
}
