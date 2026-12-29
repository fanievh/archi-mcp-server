package net.vheerden.archi.mcp.registry;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Stream;

import org.junit.BeforeClass;
import org.junit.Test;

import io.modelcontextprotocol.spec.McpSchema;

import net.vheerden.archi.mcp.RepoFiles;

/**
 * The warnings a shortened tool text kept are still in the served text itself, word for word, where every
 * agent reads them, and not only in the guidance topic that holds the longer text.
 *
 * <p>{@code testdata/kept-guards.tsv} lists every kept warning as a whole sentence: the tool, the parameter it
 * belongs to ({@code -} for the description), its kind, and the sentence. A warning is a refusal, an invalid
 * value, a precondition or required order, a "use X instead" redirect, an instruction, an unexpected side
 * effect, a result that reads as success but may not be one, or a limit. A warning was dropped from the served
 * text only where a server test shows the reply itself tells the agent at the point of need; those are not in
 * the file.</p>
 *
 * <p>A description warning must stand whole in {@code tool.description()} and end within the first
 * {@value #GUARD_WINDOW} characters, where an agent skimming the list reads it. A tool whose kept warnings do
 * not fit that window is named in {@link #WINDOW_EXCEPTIONS} with its reason: the warnings outrank the window.
 * A parameter warning must stand whole in that parameter's own text. The topic is deliberately not read.</p>
 *
 * <p>In a description too long for a client that shows only the first {@value #CLIENT_CUT} characters, the
 * warnings whose mistake does most damage come first and limits and general advice last. Sentences that depend
 * on each other stay together, so {@code testdata/dependent-guards.tsv} lists the advice that stands before a
 * damaging warning past the cut: the tool, the advice, the neighbouring sentence it depends on, and why.</p>
 */
public class GuardPlacementTest {

    /** How far into a description a kept warning may end and still count as read. */
    static final int GUARD_WINDOW = 2_000;

    /** Where a client that cuts a long description stops showing it. */
    static final int CLIENT_CUT = 4_096;

    /** The warnings the assess-layout description carried before any moved to the replies. */
    static final int ASSESS_WARNINGS = 87;

    /** The kinds of warning whose mistake damages a model or a view, or passes a failure off as a success. */
    static final Set<String> HIGH_HARM = Set.of("refusal", "invalid-value", "precondition", "false-success",
            "side-effect", "redirect");

    private static final String KEPT_WARNINGS = "keeps more warnings than fit the first 2,000 characters; each was "
            + "written after an agent made the mistake it prevents, or names a refusal, side effect or limit the "
            + "reply does not explain, so the warnings outrank the window";

    /** Tools whose kept warnings end past {@link #GUARD_WINDOW}, with the reason. */
    static final Map<String, String> WINDOW_EXCEPTIONS = new LinkedHashMap<>();

    static {
        for (String tool : List.of("add-connection-to-view", "add-image-to-view", "add-view-reference-to-view",
                "auto-connect-view", "change-element-type", "change-relationship-type", "create-element",
                "layout-flat-view", "merge-elements", "update-view-connection",
                "add-note-to-view", "add-to-view", "adjust-view-spacing",
                "apply-element-spacing-recommendations",
                "apply-group-spacing-recommendations", "apply-positions", "apply-spacing-recommendations",
                "arrange-groups", "assess-layout", "auto-layout-and-route", "auto-route-connections",
                "begin-batch", "bulk-mutate", "create-relationship", "get-view-contents", "layout-within-group",
                "optimize-group-order", "resize-elements-to-fit", "update-view-object")) {
            WINDOW_EXCEPTIONS.put(tool, KEPT_WARNINGS);
        }
    }

    private record Guard(String tool, String parameter, String kind, String sentence) {
    }

    private static List<Guard> guards;
    private static Map<String, McpSchema.Tool> tools;

    @BeforeClass
    public static void load() throws IOException {
        guards = new ArrayList<>();
        for (String line : readTestdata("kept-guards.tsv").split("\n")) {
            if (line.isBlank()) {
                continue;
            }
            String[] cells = line.split("\t", 4);
            guards.add(new Guard(cells[0], "-".equals(cells[1]) ? null : cells[1], cells[2], cells[3]));
        }
        tools = new LinkedHashMap<>();
        for (McpSchema.Tool tool : ToolTexts.registeredTools()) {
            tools.put(tool.name(), tool);
        }
    }

    private static String readTestdata(String name) throws IOException {
        String rel = "testdata/" + name;
        try (InputStream in = GuardPlacementTest.class.getClassLoader().getResourceAsStream(rel)) {
            if (in != null) {
                return new String(in.readAllBytes(), StandardCharsets.UTF_8);
            }
        }
        return RepoFiles.read("net.vheerden.archi.mcp.tests/" + rel);
    }

    @Test
    public void theWarningListShouldBeLoaded() {
        assertTrue("kept-guards.tsv lists " + guards.size() + " warnings", guards.size() > 500);
    }

    @Test
    public void everyKeptWarning_shouldStandWholeInTheServedText_nearTheStartOfADescription() {
        List<String> problems = new ArrayList<>();
        for (Guard guard : guards) {
            McpSchema.Tool tool = tools.get(guard.tool());
            if (tool == null) {
                problems.add(guard.tool() + ": not registered");
                continue;
            }
            if (guard.parameter() == null) {
                String description = tool.description();
                if (!ToolTexts.standsWholeIn(guard.sentence(), description)) {
                    problems.add(guard.tool() + ": description lost \"" + guard.sentence() + "\"");
                    continue;
                }
                // Every occurrence, not only the first: a copy past the window reads as a second, later rule.
                for (int at = description.indexOf(guard.sentence()); at >= 0;
                        at = description.indexOf(guard.sentence(), at + 1)) {
                    int end = at + guard.sentence().length();
                    if (end > GUARD_WINDOW && !WINDOW_EXCEPTIONS.containsKey(guard.tool())) {
                        problems.add(guard.tool() + ": \"" + guard.sentence() + "\" ends at " + end + ", past "
                                + GUARD_WINDOW);
                    }
                }
            } else {
                String text = ToolTexts.parameterTexts(tool).get(guard.parameter());
                if (text == null || !ToolTexts.standsWholeIn(guard.sentence(), text)) {
                    problems.add(guard.tool() + "." + guard.parameter() + ": lost \"" + guard.sentence() + "\"");
                }
            }
        }
        assertEquals("Kept warnings missing from the served text (the guidance topic does not count)",
                List.of(), problems);
    }

    /**
     * A warning about one metric may leave the description for the reply that reports a finding for that metric
     * ({@code MetricWarningsTest}). {@code testdata/moved-guards.tsv} lists those, so the {@value #ASSESS_WARNINGS}
     * description warnings of assess-layout are all in one of the two files and in exactly one place.
     */
    @Test
    public void everyMovedWarning_shouldHaveLeftTheDescription_andStandInTheTopic() throws IOException {
        String description = tools.get("assess-layout").description();
        String topic = PublishedText.topic("assess-layout");
        Set<String> kept = new TreeSet<>();
        guards.stream().filter(g -> g.tool().equals("assess-layout") && g.parameter() == null)
                .forEach(g -> kept.add(g.sentence()));
        long keptRows = guards.stream().filter(g -> g.tool().equals("assess-layout") && g.parameter() == null).count();
        List<String> problems = new ArrayList<>();
        String[] moved = readTestdata("moved-guards.tsv").split("\n");
        for (String line : moved) {
            String sentence = line.split("\t", 4)[3];
            if (kept.contains(sentence)) {
                problems.add("listed as kept and as moved: " + sentence);
            }
            if (ToolTexts.standsWholeIn(sentence, description)) {
                problems.add("still in the description: " + sentence);
            }
            if (!ToolTexts.standsWholeIn(sentence, topic)) {
                problems.add("not in the topic: " + sentence);
            }
        }
        assertEquals(List.of(), problems);
        assertEquals("kept and moved warnings of the assess-layout description", ASSESS_WARNINGS,
                keptRows + moved.length);
    }

    @Test
    public void everyWindowException_shouldStillBeNeeded() {
        Set<String> needed = new TreeSet<>();
        for (Guard guard : guards) {
            McpSchema.Tool tool = tools.get(guard.tool());
            if (guard.parameter() == null && tool != null) {
                int at = tool.description().indexOf(guard.sentence());
                if (at >= 0 && at + guard.sentence().length() > GUARD_WINDOW) {
                    needed.add(guard.tool());
                }
            }
        }
        Set<String> stale = new TreeSet<>(WINDOW_EXCEPTIONS.keySet());
        stale.removeAll(needed);
        assertEquals("Window exceptions no longer needed, remove them", Set.of(), stale);
    }

    /**
     * Exactly the advice named in {@code dependent-guards.tsv} stands before a damaging warning that ends past
     * {@link #CLIENT_CUT}, and each entry stands next to the sentence it is kept with.
     */
    @Test
    public void damagingWarnings_shouldComeBeforeAdvice_inADescriptionAClientCuts() throws IOException {
        Map<String, Set<String>> dependent = new LinkedHashMap<>();
        List<String> problems = new ArrayList<>();
        for (String line : readTestdata("dependent-guards.tsv").split("\n")) {
            String[] cells = line.split("\t", 4);
            assertEquals("tool, advice, neighbour, reason: " + line, 4, cells.length);
            dependent.computeIfAbsent(cells[0], key -> new TreeSet<>()).add(cells[1]);
            String description = tools.get(cells[0]).description();
            if (Stream.of(" ", "\n").noneMatch(gap -> description.contains(cells[1] + gap + cells[2])
                    || description.contains(cells[2] + gap + cells[1]))) {
                problems.add(cells[0] + ": \"" + cells[1] + "\" no longer stands next to \"" + cells[2] + "\"");
            }
        }
        for (String tool : ToolListBudgetTest.LONG_DESCRIPTION_EXCEPTIONS.keySet()) {
            String description = tools.get(tool).description();
            List<Guard> own = guards.stream().filter(g -> g.tool().equals(tool) && g.parameter() == null).toList();
            int lastHidden = own.stream().filter(g -> HIGH_HARM.contains(g.kind())
                            && description.indexOf(g.sentence()) + g.sentence().length() > CLIENT_CUT)
                    .mapToInt(g -> description.indexOf(g.sentence())).max().orElse(-1);
            Set<String> early = new TreeSet<>();
            for (Guard guard : own) {
                if (!HIGH_HARM.contains(guard.kind()) && description.indexOf(guard.sentence()) < lastHidden) {
                    early.add(guard.sentence());
                }
            }
            Set<String> listed = dependent.getOrDefault(tool, Set.of());
            early.stream().filter(sentence -> !listed.contains(sentence))
                    .forEach(sentence -> problems.add(tool + ": advice stands before a damaging warning past "
                            + CLIENT_CUT + ": \"" + sentence + "\""));
            listed.stream().filter(sentence -> !early.contains(sentence))
                    .forEach(sentence -> problems.add(tool + ": entry no longer needed: \"" + sentence + "\""));
        }
        assertEquals("Order of the long descriptions", List.of(), problems);
    }
}
