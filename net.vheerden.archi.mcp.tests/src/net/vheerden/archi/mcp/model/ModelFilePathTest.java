package net.vheerden.archi.mcp.model;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.List;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

/**
 * Pins which files an agent's save may write. Each link here spells a path inside the models folder and leads
 * out of it, so a check that compares spellings passes them all.
 */
public class ModelFilePathTest {

    @Rule
    public TemporaryFolder temp = new TemporaryFolder();

    private Path root;
    private Path outside;

    @Before
    public void setUp() throws IOException {
        root = temp.newFolder("models").toPath().toRealPath();
        outside = temp.newFolder("outside").toPath().toRealPath();
    }

    private static void refused(String expected, Runnable call) {
        try {
            call.run();
        } catch (ModelAccessException e) {
            assertTrue(e.getMessage(), e.getMessage().contains(expected));
            assertTrue(e.getMessage(), e.getMessage().contains("Nothing was written."));
            return;
        }
        fail("expected a refusal naming: " + expected);
    }

    private void newModelRefused(String name, String expected) {
        refused(expected, () -> ModelFilePath.forNewModel(name, root.toString()));
    }

    // ---- a model that has never been saved ------------------------------------------------------------

    @Test
    public void shouldPlaceANewFileInTheModelsFolder_andInAnExistingSubfolder() throws IOException {
        Files.createDirectory(root.resolve("retail"));

        assertEquals(root.resolve("bank.archimate"), ModelFilePath.forNewModel("bank.archimate", root.toString()));
        assertEquals(root.resolve("retail/bank.archimate"),
                ModelFilePath.forNewModel("retail/bank.archimate", " " + root + " "));
    }

    @Test
    public void shouldNameTheSetting_whenNoFolderIsSet() {
        refused("Models folder", () -> ModelFilePath.forNewModel("bank.archimate", ""));
        refused("Models folder", () -> ModelFilePath.forNewModel("bank.archimate", null));
    }

    @Test
    public void shouldRefuseASettingThatIsNoExistingFolder() throws IOException {
        Path file = Files.createFile(outside.resolve("file"));
        for (String folder : List.of("models", root.resolve("missing").toString(), file.toString())) {
            refused("does not name an existing folder", () -> ModelFilePath.forNewModel("bank.archimate", folder));
        }
    }

    @Test
    public void shouldRefuseANameThatIsMissingOrLeavesTheFolder() {
        newModelRefused(null, "needs a file name");
        newModelRefused("  ", "needs a file name");
        newModelRefused("../bank.archimate", "'..'");
        newModelRefused("a/../../bank.archimate", "'..'");
        newModelRefused(root.resolve("bank.archimate").toString(), "not relative");
        newModelRefused("bank.archi", "does not end in .archimate");
        newModelRefused(".archimate", "does not end in .archimate");
        newModelRefused("bank.archimate\0", "control or invisible");
        newModelRefused("bank\n.archimate", "control or invisible");
        newModelRefused("bank\u202E.archimate", "control or invisible");
        newModelRefused("missing/bank.archimate", "does not exist");
    }

    @Test
    public void shouldRefuseAFileThatExists_andABrokenLinkInItsPlace() throws IOException {
        Files.createFile(root.resolve("taken.archimate"));
        Files.createSymbolicLink(root.resolve("link.archimate"), outside.resolve("not-there.archimate"));
        assertFalse("fixture check: the link reads as absent", Files.exists(root.resolve("link.archimate")));

        newModelRefused("taken.archimate", "already exists");
        newModelRefused("link.archimate", "already exists");
    }

    @Test
    public void shouldRefuseALinkedFolderThatLeadsOut() throws IOException {
        Files.createSymbolicLink(root.resolve("shared"), outside);

        newModelRefused("shared/bank.archimate", "through a link");
    }

    @Test
    public void shouldAllowAModelsFolderThatIsItselfALink() throws IOException {
        Path link = Files.createSymbolicLink(outside.resolve("to-models"), root);

        assertEquals(root.resolve("bank.archimate"), ModelFilePath.forNewModel("bank.archimate", link.toString()));
    }

    @Test
    public void shouldRefuseALinkedImagesFolder_whereArchiWouldWriteImagesBesideTheFile() throws IOException {
        Files.createSymbolicLink(root.resolve("images"), outside);
        assertEquals("without a Git folder Archi writes no images there", root.resolve("bank.archimate"),
                ModelFilePath.forNewModel("bank.archimate", root.toString()));

        Files.createDirectory(root.resolve(".git"));

        newModelRefused("bank.archimate", "images folder");
    }

    // ---- a model that has a file ------------------------------------------------------------------------

    @Test
    public void shouldSaveToTheModelsOwnFileAnywhere_onAServerOnlyThisMachineReaches() throws IOException {
        Path file = Files.createFile(outside.resolve("bank.archimate"));

        assertEquals(file, ModelFilePath.forExistingFile(file, null, "", false));
    }

    @Test
    public void shouldRefuseANameForAModelThatHasAFile() throws IOException {
        Path file = Files.createFile(root.resolve("bank.archimate"));

        refused("already has a file", () -> ModelFilePath.forExistingFile(file, "bank.archimate", "", false));
        refused("already has a file", () -> ModelFilePath.forExistingFile(file, "", "", false));
    }

    @Test
    public void shouldRefuseAFileThatCannotBeWrittenAsAFile() throws IOException {
        Path folder = Files.createDirectory(root.resolve("folder.archimate"));
        Path broken = Files.createSymbolicLink(root.resolve("broken.archimate"), outside.resolve("gone"));

        refused("not a regular file", () -> ModelFilePath.forExistingFile(folder, null, "", false));
        refused("broken link", () -> ModelFilePath.forExistingFile(broken, null, "", false));
        refused("no longer exists",
                () -> ModelFilePath.forExistingFile(root.resolve("gone/bank.archimate"), null, "", false));
    }

    private void existingRefused(Path file, String folder, String expected) {
        refused(expected, () -> ModelFilePath.forExistingFile(file, null, folder, true));
    }

    @Test
    public void shouldSaveOnlyFilesInTheModelsFolder_onAServerOthersCanReach() throws IOException {
        Path inside = Files.createFile(root.resolve("bank.archimate"));
        Path elsewhere = Files.createFile(outside.resolve("bank.archimate"));
        Path link = Files.createSymbolicLink(root.resolve("link.archimate"), elsewhere);
        Files.createSymbolicLink(root.resolve("shared"), outside);

        assertEquals(inside, ModelFilePath.forExistingFile(inside, null, root.toString(), true));
        existingRefused(inside, "", "none is set");
        existingRefused(elsewhere, root.toString(), "outside the models folder");
        existingRefused(link, root.toString(), "outside the models folder");
        existingRefused(root.resolve("shared/bank.archimate"), root.toString(), "outside the models folder");
    }

    @Test
    public void shouldRefuseLinksThatLeadABackupOrImagesOut_onAServerOthersCanReach() throws IOException {
        Path file = Files.createFile(root.resolve("bank.archimate"));
        Path backup = Files.createSymbolicLink(root.resolve("bank.archimate.bak"), outside.resolve("gone"));
        existingRefused(file, root.toString(), "backup file");
        Files.delete(backup);

        Files.createDirectory(root.resolve(".git"));
        Files.createSymbolicLink(root.resolve("images"), outside);
        existingRefused(file, root.toString(), "images folder");
    }

    // ---- images -------------------------------------------------------------------------------------------

    @Test
    public void shouldRefuseAnImageThatWouldLandOutsideTheImagesFolder() throws IOException {
        Path file = root.resolve("bank.archimate");
        Files.createDirectory(root.resolve("images"));
        Files.createSymbolicLink(root.resolve("images/link.png"), outside.resolve("gone.png"));
        assertTrue(Files.exists(root.resolve("images/link.png"), LinkOption.NOFOLLOW_LINKS));

        ModelFilePath.requireImageTargetsInFolder(file, List.of("images/ok.png"));
        for (String path : List.of("images/../../evil.png", "evil.png", "images/sub/evil.png",
                outside.resolve("evil.png").toString(), "images/link.png")) {
            refused("outside its images folder",
                    () -> ModelFilePath.requireImageTargetsInFolder(file, List.of(path)));
        }
    }

    @Test
    public void shouldTellOneFileFromAnother_whetherOrNotItExists() throws IOException {
        Path file = Files.createFile(root.resolve("bank.archimate"));
        Path link = Files.createSymbolicLink(root.resolve("link.archimate"), file);

        assertTrue(ModelFilePath.sameFile(file, link));
        assertTrue(ModelFilePath.sameFile(root.resolve("New.archimate"), root.resolve("new.archimate")));
        assertFalse(ModelFilePath.sameFile(file, root.resolve("new.archimate")));
    }
}
