package net.vheerden.archi.mcp.harness;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeFalse;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import net.vheerden.archi.mcp.RepoFiles;

/**
 * Runs {@code tools/gitnexus-analyze.sh} against a stub of the index runner, one check broken at a time.
 * Each case also requires the message of its own check: a script that failed for another reason would
 * otherwise pass here with that check removed.
 */
public class GitNexusAnalyzeScriptTest {

    private static final long BOUND_SECONDS = 60;

    private static final String COMPLETE = "{\"scopeExtractionReceipt\": 1}";

    @Rule
    public TemporaryFolder checkout = new TemporaryFolder();

    @Before
    public void requireAShell() {
        assumeFalse("the script needs bash", File.separatorChar == '\\');
    }

    @Test
    public void shouldPass_whenTheIndexIsCompleteAndTheSymbolsResolve() throws Exception {
        Outcome run = run(0, COMPLETE, "none");

        assertEquals(run.output, 0, run.exit);
        assertTrue(run.output, run.output.contains("analyze ran with --index-only"));
    }

    @Test
    public void shouldPassItsArgumentsOn() throws Exception {
        Outcome run = run(0, COMPLETE, "none", "--force", "--no-stats");

        assertEquals(run.output, 0, run.exit);
        assertTrue(run.output, run.output.contains("analyze ran with --index-only --force --no-stats"));
    }

    @Test
    public void shouldFail_whenAnalyzeExitsNonZero() throws Exception {
        assertFails(run(3, COMPLETE, "none"), "analyze exited 3");
    }

    @Test
    public void shouldFail_whenTheMetadataMarksTheIndexIncomplete() throws Exception {
        for (String flag : new String[] {"incrementalInProgress", "graphWriteCollapsed", "embeddingCheckpoint",
                "scopeExtractionFailures"}) {
            assertFails(run(0, "{\"scopeExtractionReceipt\": 1, \"" + flag + "\": {\"count\": 1}}", "none"),
                    "marks the index incomplete: " + flag);
        }
        assertFails(run(0, "{}", "none"), "marks the index incomplete: scopeExtractionReceipt missing");
    }

    @Test
    public void shouldFail_whenThereIsNoReadableMetadata() throws Exception {
        assertFails(run(0, null, "none"), "wrote no index metadata");
        assertFails(run(0, "{", "none"), "cannot be read");
    }

    @Test
    public void shouldFail_whenAKnownSymbolDoesNotResolve() throws Exception {
        assertFails(run(0, COMPLETE, "ArchiModelAccessorImpl"), "does not resolve the class ArchiModelAccessorImpl");
        assertFails(run(0, COMPLETE, "resizeElementsToFit"), "does not resolve the method resizeElementsToFit");
    }

    /** The two names have to exist in the file the script looks in, or it would fail over every index. */
    @Test
    public void theKnownSymbolsShouldExistInTheSource() {
        String script = RepoFiles.read("tools/gitnexus-analyze.sh");
        String file = script.replaceAll("(?s).*\\nLARGEST=\"([^\"]+)\".*", "$1");
        String source = RepoFiles.read(file);

        assertTrue(source.contains("class ArchiModelAccessorImpl "));
        assertTrue(source.contains(" resizeElementsToFit("));
    }

    private static void assertFails(Outcome run, String because) {
        assertEquals(run.output, 1, run.exit);
        assertTrue("expected \"" + because + "\" in: " + run.output, run.output.contains(because));
    }

    private Outcome run(int analyzeExit, String metadata, String ambiguous, String... arguments) throws Exception {
        Path index = checkout.getRoot().toPath().resolve(".gitnexus");
        Files.createDirectories(index);
        Files.writeString(index.resolve("run.cjs"), """
                const [command, ...rest] = process.argv.slice(2);
                if (command === 'analyze') {
                    console.log('analyze ran with ' + rest.join(' '));
                    process.exit(%d);
                }
                console.log(JSON.stringify({status: rest[0] === '%s' ? 'ambiguous' : 'found'}, null, 2));
                """.formatted(analyzeExit, ambiguous));
        Files.deleteIfExists(index.resolve("meta.json"));
        if (metadata != null) {
            Files.writeString(index.resolve("meta.json"), metadata);
        }

        List<String> command = new ArrayList<>(List.of(
                "bash", RepoFiles.path("tools/gitnexus-analyze.sh").toString()));
        command.addAll(List.of(arguments));
        ProcessBuilder builder = new ProcessBuilder(command).redirectErrorStream(true);
        builder.environment().put("GITNEXUS_REPO", checkout.getRoot().toString());
        // An IDE started from the desktop has a PATH without the usual install locations of node.
        builder.environment().merge("PATH", "/opt/homebrew/bin:/usr/local/bin", (path, more) -> path + ":" + more);
        File output = checkout.newFile();
        Process process = builder.redirectOutput(output).start();
        if (!process.waitFor(BOUND_SECONDS, TimeUnit.SECONDS)) {
            process.destroyForcibly();
            throw new IOException("the script did not end within " + BOUND_SECONDS + " s");
        }
        return new Outcome(process.exitValue(), Files.readString(output.toPath(), StandardCharsets.UTF_8));
    }

    private record Outcome(int exit, String output) {}
}
