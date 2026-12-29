package net.vheerden.archi.mcp.harness;

import static org.junit.Assert.assertEquals;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.Test;

import net.vheerden.archi.mcp.RepoFiles;

/**
 * Holds every GitHub action the workflows use at or above its first major version that runs on Node 24.
 * GitHub retires the Node versions older majors run on, and a workflow pinned to one stops working
 * without a change here. The floor differs per action: {@code upload-artifact} v5 still runs Node 20.
 */
public class WorkflowActionPinTest {

    private static final Map<String, Integer> FIRST_NODE_24_MAJOR = Map.of(
            "actions/checkout", 5,
            "actions/setup-java", 5,
            "actions/cache", 5,
            "actions/upload-artifact", 6);

    private static final Pattern USES = Pattern.compile("(?m)^[ \\t]*(?:-[ \\t]+)?uses:[ \\t]*['\"]?([^\\s'\"#]+)");

    private static final Pattern MAJOR = Pattern.compile("([^@]+)@v(\\d+)");

    @Test
    public void everyActionShouldRunOnNode24OrLater() {
        List<String> workflows = new ArrayList<>(RepoFiles.under(".github", ".yml"));
        workflows.addAll(RepoFiles.under(".github", ".yaml"));
        StringBuilder all = new StringBuilder();
        for (String workflow : workflows) {
            all.append(RepoFiles.read(workflow)).append('\n');
        }

        assertEquals(List.of(), problemsIn(all.toString()));
    }

    @Test
    public void aPinBelowItsFloorShouldBeNamed() {
        assertEquals(List.of("actions/upload-artifact@v5 is below v6, its first major on Node 24"),
                problemsIn("      - uses: actions/checkout@v5\n        uses: actions/upload-artifact@v5\n"));
    }

    @Test
    public void anActionWithoutAFloorShouldBeNamed() {
        assertEquals(List.of("actions/setup-node@v6 has no floor here; add the first major that runs on Node 24"),
                problemsIn("uses: actions/setup-node@v6"));
    }

    @Test
    public void aRefThatIsNotAMajorShouldBeNamed() {
        for (String pin : List.of("actions/checkout@main", "actions/checkout@v7.0.1", "actions/checkout",
                "actions/checkout@8f4b7f84864484a7bf31766abe9204da3cbe65b3")) {
            assertEquals(List.of(pin + " is not pinned to a major version, so its Node version cannot be told"),
                    problemsIn("  - uses: \"" + pin + "\" # comment"));
        }
    }

    @Test
    public void findingNoPinAtAllShouldFail() {
        assertEquals(List.of("no action pin found in the workflows"), problemsIn("jobs:\n  # uses: actions/cache@v6\n"));
    }

    private static List<String> problemsIn(String workflow) {
        List<String> problems = new ArrayList<>();
        Matcher uses = USES.matcher(workflow);
        boolean any = false;
        while (uses.find()) {
            any = true;
            String pin = uses.group(1);
            Matcher major = MAJOR.matcher(pin);
            if (!major.matches()) {
                problems.add(pin + " is not pinned to a major version, so its Node version cannot be told");
                continue;
            }
            Integer floor = FIRST_NODE_24_MAJOR.get(major.group(1));
            if (floor == null) {
                problems.add(pin + " has no floor here; add the first major that runs on Node 24");
            } else if (Integer.parseInt(major.group(2)) < floor) {
                problems.add(pin + " is below v" + floor + ", its first major on Node 24");
            }
        }
        if (!any) {
            problems.add("no action pin found in the workflows");
        }
        return problems;
    }
}
