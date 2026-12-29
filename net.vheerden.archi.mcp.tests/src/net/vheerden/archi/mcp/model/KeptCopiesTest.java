package net.vheerden.archi.mcp.model;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

/** Pins when a copy is kept, which copies stay, and that a file put back is the file that was there. */
public class KeptCopiesTest {

    @Rule
    public TemporaryFolder temp = new TemporaryFolder();

    private Path state;
    private Path file;
    private KeptCopies copies;

    @Before
    public void setUp() throws IOException {
        state = temp.newFolder("state").toPath();
        file = temp.newFolder("work").toPath().resolve("my bank.archimate");
        copies = newCopies();
        write("one");
    }

    /** As a restarted server has it. The clock stands still, so order can come only from the number. */
    private KeptCopies newCopies() {
        return new KeptCopies(() -> state, () -> LocalDateTime.of(2030, 1, 2, 3, 4, 5));
    }

    private void write(String content) throws IOException {
        Files.writeString(file, content);
    }

    /** One agent save that writes {@code content}; answers the copy it kept. */
    private Path agentSaves(String content) throws IOException {
        Path kept = copies.keepModel(file);
        write(content);
        copies.savedByAgent(file);
        return kept;
    }

    private static List<String> contents(Path folder) throws IOException {
        List<String> read = new ArrayList<>();
        try (Stream<Path> entries = Files.list(folder)) {
            for (Path entry : entries.sorted().toList()) {
                read.add(Files.readString(entry));
            }
        }
        return read;
    }

    @Test
    public void shouldCopyBeforeTheFirstSaveAndAfterAPersonsSave_butNotBetweenAgentSaves() throws IOException {
        Path first = agentSaves("two");
        Path second = agentSaves("three");
        write("a person's");
        Path third = agentSaves("four");

        assertEquals("one", Files.readString(first));
        assertNull("the version on disk was an agent's", second);
        assertEquals("a person's", Files.readString(third));
        assertTrue(first.getFileName().toString(),
                first.getFileName().toString().matches("000001_20300102-030405_my_bank\\.archimate"));
    }

    @Test
    public void shouldRememberTheAgentsSave_acrossARestart() throws IOException {
        agentSaves("two");
        copies = newCopies();

        assertNull(agentSaves("three"));
    }

    @Test
    public void shouldKeepTheNewestThree_andLeaveOtherFilesCopiesAlone() throws IOException {
        Path other = temp.newFolder("other").toPath().resolve("my bank.archimate");
        Files.writeString(other, "other");
        Path otherCopy = copies.keepModel(other);
        Path last = null;
        for (int i = 1; i <= 5; i++) {
            write("person " + i);
            last = agentSaves("agent " + i);
        }

        assertEquals(List.of("person 3", "person 4", "person 5"), contents(last.getParent()));
        assertEquals("other", Files.readString(otherCopy));
        assertNotEquals("same name, another folder", otherCopy.getParent(), last.getParent());
    }

    @Test
    public void shouldUseTheNewestCopyAgain_soFailingRetriesPushNothingOut() throws IOException {
        Path first = copies.keepModel(file);
        for (int i = 0; i < 5; i++) {
            assertEquals(first, copies.keepModel(file));
        }

        assertEquals(List.of("one"), contents(first.getParent()));
    }

    @Test
    public void shouldFail_whenThereIsNowhereToKeepTheCopy() throws IOException {
        Path blocked = Files.createFile(state.resolve("a-file"));
        for (Path folder : new Path[] { null, blocked }) {
            try {
                new KeptCopies(() -> folder).keepModel(file);
                fail("a copy that was not made must not pass as one that was not due");
            } catch (IOException expected) {
                assertNotNull(expected);
            }
        }
        assertEquals("one", Files.readString(file));
    }

    @Test
    public void shouldKeepSetsOfImages_apartFromTheModelCopies() throws IOException {
        Path image = Files.writeString(file.resolveSibling("a.png"), "pixels");
        assertNull(copies.keepImages(file, List.of()));

        Path model = copies.keepModel(file);
        Path set = copies.keepImages(file, List.of(image));
        assertEquals("an unchanged set is used again", set, copies.keepImages(file, List.of(image)));
        for (int i = 1; i <= 4; i++) {
            Files.writeString(image, "pixels " + i);
            set = copies.keepImages(file, List.of(image));
        }
        copies.savedByAgent(file);

        assertEquals("pixels 4", Files.readString(set.resolve("a.png")));
        try (Stream<Path> sets = Files.list(set.getParent())) {
            assertEquals(3, sets.count());
        }
        assertTrue("image sets do not push model copies out", Files.exists(model));
    }

    @Test
    public void shouldPutATruncatedFileBack_throughALink() throws IOException {
        Path link = Files.createSymbolicLink(file.resolveSibling("link.archimate"), file);
        Path snapshot = copies.snapshot(link);
        Files.write(link, new byte[0]);

        KeptCopies.restore(snapshot, link);

        assertEquals("one", Files.readString(file));
        assertTrue(Files.isSymbolicLink(link));
    }
}
