package net.vheerden.archi.mcp.model;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.Test;

/**
 * Keeps the spacing tools' termination reasons and the shipped
 * {@code routing-preconditions-checklist.md} in step. An agent reads that file before it calls the
 * tools, and one that met a reason the file did not list once misread what had happened.
 *
 * <p>The reasons are read from the {@code REASON_*} constants of {@link SpacingControlLoop} and
 * {@link SpacingPreconditionInfeasibilityCertificate}, and the number the prose states is worked out
 * from them, so a new constant fails this test until the file names it and counts it. Two branches
 * have no such constant and are listed in {@link #EMITTED_ELSEWHERE}.</p>
 *
 * <p>Only the checklist is read here. The tools' own descriptions are covered by
 * {@code ViewPlacementHandlerTest}, which takes the count from {@link #branchCountWord()}.</p>
 */
public class SpacingTerminationReasonDocSyncTest {

    /** Classpath path used by ResourceHandler at runtime. Keep in sync. */
    private static final String CHECKLIST_RESOURCE_PATH =
            "resources/prompts/routing-preconditions-checklist.md";

    /** Branches the accessor builds itself: a family with a variable ending, and the dry run. */
    private static final List<String> EMITTED_ELSEWHERE =
            List.of("structural_no_change_", "dry_run_recommendation_not_applied");

    private static final List<String> NUMBER_WORDS = List.of("zero", "one", "two", "three", "four",
            "five", "six", "seven", "eight", "nine", "ten", "eleven", "twelve", "thirteen",
            "fourteen", "fifteen");

    /** The stem of every branch: a whole reason, or the fixed start of one that carries a number. */
    static Set<String> branches() {
        Set<String> stems = new LinkedHashSet<>(EMITTED_ELSEWHERE);
        for (Class<?> owner : List.of(SpacingControlLoop.class,
                SpacingPreconditionInfeasibilityCertificate.class)) {
            for (Field field : owner.getDeclaredFields()) {
                int mods = field.getModifiers();
                if (!Modifier.isPublic(mods) || !Modifier.isStatic(mods)
                        || field.getType() != String.class || !field.getName().startsWith("REASON_")) {
                    continue;
                }
                try {
                    String value = (String) field.get(null);
                    // A leading underscore marks a middle or an ending, joined on to a start.
                    if (!value.startsWith("_")) {
                        stems.add(value);
                    }
                } catch (IllegalAccessException e) {
                    throw new AssertionError("cannot read " + owner.getSimpleName() + "."
                            + field.getName(), e);
                }
            }
        }
        return stems;
    }

    /** How many branches there are, as the descriptions and the checklist write it. */
    public static String branchCountWord() {
        return NUMBER_WORDS.get(branches().size());
    }

    @Test
    public void everyTerminationReasonShouldBeDocumentedInChecklistResource() {
        String markdown = loadChecklistResource();
        List<String> missing = new ArrayList<>();
        for (String stem : branches()) {
            // Its own table row, not a mention in passing.
            if (!markdown.contains("\n| `" + stem)) {
                missing.add(stem);
            }
        }
        assertTrue("routing-preconditions-checklist.md has no row in its termination table for "
                + missing + ". An agent reads that file before it calls the spacing tools. Add the "
                + "row and, for a reason that stops before the loop, what to do about it.",
                missing.isEmpty());
    }

    /** The reflection is what makes this class work: losing it must not read as an empty pass. */
    @Test
    public void shouldFindTheReasonsOnBothClasses_whenTheConstantsAreRead() {
        Set<String> stems = branches();
        for (String known : List.of(
                "goal_reached_at_iteration_",
                "budget_exhausted_after_",
                "aggregate_threshold_regressed_at_iteration_",
                "iteration_apply_failed_at_iteration_",
                "heuristic_already_met_no_change",
                "density_floor_reflow_required",
                "reroute_degraded_input_baseline",
                "density_precondition_infeasible_reflow_required",
                "density_precondition_view_already_good")) {
            assertTrue(known + " not found in " + stems, stems.contains(known));
        }
    }

    @Test
    public void checklistProseShouldStateTheNumberOfBranchesThereAre() {
        String markdown = loadChecklistResource();
        Matcher stated = Pattern.compile("(\\w+)\\W+(?:termination )?branches\\b(?= —|:)")
                .matcher(markdown);
        List<String> counts = new ArrayList<>();
        while (stated.find()) {
            counts.add(stated.group(1).toLowerCase(java.util.Locale.ROOT));
        }
        assertEquals("The checklist states the number of branches twice, and both must be the number "
                + "of reasons the code has", List.of(branchCountWord(), branchCountWord()), counts);
    }

    /** Through the same classpath lookup the production resource handler uses. */
    private String loadChecklistResource() {
        try (InputStream is = getClass().getClassLoader()
                .getResourceAsStream(CHECKLIST_RESOURCE_PATH)) {
            assertNotNull(CHECKLIST_RESOURCE_PATH + " is not on the classpath; check bin.includes in "
                    + "the plug-in's build.properties and this bundle's Fragment-Host", is);
            return new String(is.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new AssertionError("cannot read " + CHECKLIST_RESOURCE_PATH, e);
        }
    }
}
