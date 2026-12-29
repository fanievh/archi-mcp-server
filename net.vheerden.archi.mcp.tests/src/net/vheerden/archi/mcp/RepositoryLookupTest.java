package net.vheerden.archi.mcp;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.Test;

/**
 * Keeps {@link RepoFiles} the only place the tests search for the repository checkout. Each search of its
 * own is a second opinion on where the checkout is: they walked up a different number of folders, tried
 * different working directories, and some read nothing where others failed.
 */
public class RepositoryLookupTest {

    private static final String TESTS = "net.vheerden.archi.mcp.tests/src";

    /** The helper itself, this test, and a test of how a relative export path resolves in the working directory. */
    private static final Set<String> MAY_NAME_THE_WORKING_DIRECTORY =
            Set.of("RepoFiles.java", "RepositoryLookupTest.java", "ExportDirectoryTest.java");

    /**
     * What a search starts from: the working directory, its parent, or a checkout folder or a Markdown file
     * of the repository root read relative to either.
     */
    private static final Pattern LOOKUP = Pattern.compile(
            "Paths?\\s*\\.\\s*(?:of|get)\\s*\\(\\s*\"(?:\"|\\.{1,2}[\"/]|(?:net\\.vheerden|testdata|docs|tools|\\.github|[A-Z]+\\.md)\\b)"
            + "|new\\s+(?:java\\.io\\.)?File\\s*\\(\\s*\"(?:\"|\\.{1,2}[\"/]|(?:net\\.vheerden|testdata|docs|tools|[A-Z]+\\.md)\\b)"
            + "|\"user\\.dir\""
            + "|\"\\.\\./(?:net\\.vheerden|testdata|docs|tools|\\.github|[A-Z]+\\.md)"
            + "|\\{\\s*\"\\.\\.?\"\\s*,");

    @Test
    public void onlyRepoFilesShouldSearchForTheCheckout() {
        List<String> files = RepoFiles.under(TESTS, ".java");
        assertTrue("only " + files.size() + " test sources found", files.size() > 500);
        List<String> lookups = new ArrayList<>();
        for (String file : files) {
            if (!MAY_NAME_THE_WORKING_DIRECTORY.contains(file.substring(file.lastIndexOf('/') + 1))) {
                for (String lookup : lookupsIn(RepoFiles.read(file))) {
                    lookups.add(file + ": " + lookup);
                }
            }
        }
        assertEquals("read the checkout with RepoFiles.root(), path(), read() or under() instead", List.of(), lookups);
    }

    /** The shapes the tests used before they shared the helper, each of which the check has to see. */
    @Test
    public void everyFormerLookupShouldBeSeen() {
        for (String source : List.of(
                "Path dir = Path.of(\"\").toAbsolutePath();\nwhile (dir != null) { dir = dir.getParent(); }",
                "java.nio.file.Path dir = java.nio.file.Paths.get(\"\").toAbsolutePath();",
                "for (String c : new String[] {\n    \"net.vheerden.archi.mcp/src\", \"../net.vheerden.archi.mcp/src\"}) {",
                "for (String root : new String[] {\"..\", \".\"}) {",
                "new Path[] {Paths.get(repoPath), Paths.get(\"..\", repoPath)}",
                "Path dir = Path.of(\"testdata\");",
                "Path dir = Path.of(\"net.vheerden.archi.mcp.tests\", \"testdata\");",
                "File dir = new File(\".\").getAbsoluteFile();",
                "Path dir = Path.of(System.getProperty(\"user.dir\"));")) {
            assertEquals(source, false, lookupsIn(source).isEmpty());
        }
        List<String> pages = RepoFiles.under("", ".md").stream().filter(page -> !page.contains("/")).toList();
        assertTrue(String.valueOf(pages), pages.contains("README.md") && pages.contains("CHANGELOG.md"));
        for (String page : pages) {
            for (String source : List.of("Path.of(\"" + page + "\")", "Path.of(\"../" + page + "\")",
                    "new File(\"" + page + "\")", "List.of(\"../" + page + "\")")) {
                assertEquals(source, false, lookupsIn(source).isEmpty());
            }
        }
        assertEquals("a path of its own is no search for the checkout", List.of(),
                lookupsIn("temp.getRoot().toPath().resolve(\"..\"); keystore.getParent(); Path.of(\"real\", \"actual.p12\");"));
    }

    private static List<String> lookupsIn(String source) {
        List<String> found = new ArrayList<>();
        Matcher m = LOOKUP.matcher(source);
        while (m.find()) {
            found.add(m.group().replaceAll("\\s+", " "));
        }
        return found;
    }
}
