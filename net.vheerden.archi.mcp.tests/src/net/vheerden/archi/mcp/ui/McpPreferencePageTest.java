package net.vheerden.archi.mcp.ui;

import static org.junit.Assert.*;

import java.io.FileInputStream;
import java.io.IOException;
import java.security.KeyStore;
import java.util.function.Consumer;

import org.eclipse.jface.preference.FieldEditorPreferencePage;
import org.eclipse.jface.preference.PreferenceStore;
import org.eclipse.ui.IWorkbenchPreferencePage;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import net.vheerden.archi.mcp.McpPlugin;
import net.vheerden.archi.mcp.RepoFiles;
import net.vheerden.archi.mcp.server.CertificateGenerator;
import net.vheerden.archi.mcp.server.KeystorePasswordStore;

/**
 * Unit tests for {@link McpPreferencePage}.
 *
 * <p>Tests structural properties of the preference page that can be verified
 * without Eclipse workbench runtime. Full UI integration testing (page renders,
 * fields display, persistence works) is covered by Task 7 manual validation.</p>
 */
public class McpPreferencePageTest {

    @Test
    public void shouldOfferTheFullRepliesSetting_asACheckboxThatAppliesAtTheNextStart() throws Exception {
        assertTrue(McpPreferencePage.FULL_REPLIES_LABEL.contains("applies when the server next starts"));
        String page = pageSource();
        assertTrue(page.contains("new BooleanFieldEditor(McpPlugin.PREF_FULL_REPLIES, FULL_REPLIES_LABEL, parent)"));
    }

    @Test
    public void shouldShowThePortTheServerUses_whenTheStoredPortIsNotOne() throws Exception {
        // The server falls back to its default for a port it cannot use; a field showing the stored
        // text would tell the owner the server listens somewhere it does not.
        assertEquals("18090", McpPreferencePage.portShown("abc", 18090));
        assertEquals("18090", McpPreferencePage.portShown("70000", 18090));
        assertEquals("18090", McpPreferencePage.portShown("", 18090));
        assertEquals("a usable stored port is shown as stored", "8443", McpPreferencePage.portShown("8443", 8443));
        assertTrue(pageSource().contains("portShown(portEditor.getStringValue(), McpPlugin.getDefault().getServerPort())"));
    }

    @Test
    public void shouldRestoreTheInterruptAndFail_whenCertificateGenerationIsInterrupted() {
        InterruptedException interrupt = new InterruptedException("stopped");
        Thread.interrupted();
        IOException thrown = null;
        try {
            McpPreferencePage.generateCertificate(keeper -> {
                throw interrupt;
            }, result -> { });
        } catch (IOException e) {
            thrown = e;
        }
        // Thread.interrupted() also clears the status, so no later test inherits it.
        assertTrue("The interrupt status should be set again after the call", Thread.interrupted());
        assertNotNull("An interrupted generation should surface as a failure", thrown);
        assertSame(interrupt, thrown.getCause());
    }

    @Test
    public void shouldReturnTheGeneratedCertificate_whenGenerationSucceeds() throws IOException {
        CertificateGenerator.Result result = new CertificateGenerator.Result("/k.p12", "pw");

        assertSame(result, McpPreferencePage.generateCertificate(keeper -> result, kept -> { }));
        assertFalse(Thread.currentThread().isInterrupted());
    }

    @Test
    public void shouldGenerateTheCertificateThroughTheInterruptSeam() throws IOException {
        String page = pageSource();
        assertTrue(page.contains("generateCertificate(CertificateGenerator::generate,"));
        assertFalse("The page must not call the generator around the seam",
                page.contains("CertificateGenerator.generate("));
    }

    // ---- a new keystore, its path and its password are saved together, or not at all ----

    /** Cancel closes the page without saving it, so what is on disk is what the generation itself saved. */
    @Test(timeout = 60_000)
    public void shouldSaveThePathWithThePassword_beforeThePagesOk() throws Exception {
        PreferenceStore store = preferences("/custom/previous.p12");
        String[] stored = {"previous-password"};

        CertificateGenerator.Result result = generateInto(store, password -> stored[0] = password);

        assertEquals("the saved path is the new keystore's", result.keystorePath(), savedPath());
        assertEquals("and so is the stored password", result.password(), stored[0]);
        assertOpens(result.keystorePath(), stored[0]);
    }

    @Test(timeout = 60_000)
    public void shouldKeepTheKeystoreItsPathAndItsPassword_whenThePasswordCannotBeStored() throws Exception {
        String keystore = temp.getRoot().toPath().resolve("keystore.p12").toString();
        String password = CertificateGenerator.generate(keystore).password();
        PreferenceStore store = preferences("/custom/previous.p12");
        RuntimeException refused = new KeystorePasswordStore.KeystorePasswordStoreException("refused");

        try {
            generateInto(store, ignored -> {
                assertEquals("fixture: the new path was saved first", keystore, savedPath());
                throw refused;
            });
            fail("The storage failure must reach the page, which then shows no success");
        } catch (KeystorePasswordStore.KeystorePasswordStoreException e) {
            assertSame(refused, e);
        }

        assertOpens(keystore, password);
        assertEquals("/custom/previous.p12", store.getString(McpPlugin.PREF_KEYSTORE_PATH));
        assertEquals("/custom/previous.p12", savedPath());
    }

    @Test(timeout = 60_000)
    public void shouldStoreNoPassword_whenThePathCannotBeSaved() throws Exception {
        PreferenceStore store = new PreferenceStore(temp.getRoot().toPath().resolve("no-such-folder/x").toString());
        String[] stored = {"previous-password"};

        try {
            generateInto(store, password -> stored[0] = password);
            fail("A path that cannot be saved must fail the generation");
        } catch (IOException expected) {
            // the preference file cannot be written
        }

        assertEquals("previous-password", stored[0]);
        assertFalse("no keystore is left without its password",
                java.nio.file.Files.exists(temp.getRoot().toPath().resolve("keystore.p12")));
    }

    /** The fields and the success message come after everything that can fail. */
    @Test
    public void shouldTouchTheFieldsAndReportSuccess_onlyAfterEverythingWasSaved() throws Exception {
        String page = pageSource();
        int saved = page.indexOf("saveKeystore(generated, getPreferenceStore(), pathBefore,");
        assertTrue(saved > 0);
        assertTrue(page.indexOf("keystorePathEditor.setStringValue(") > saved);
        assertTrue(page.indexOf("setKeystorePasswordField(result.password())") > saved);
        assertTrue(page.indexOf("\"Certificate Generated\"") > saved);
    }

    @Rule
    public TemporaryFolder temp = new TemporaryFolder();

    private CertificateGenerator.Result generateInto(PreferenceStore store, Consumer<String> passwords)
            throws IOException {
        String keystore = temp.getRoot().toPath().resolve("keystore.p12").toString();
        return McpPreferencePage.generateCertificate(keeper -> CertificateGenerator.generate(keystore, keeper),
                result -> McpPreferencePage.saveKeystore(result, store,
                        store.getString(McpPlugin.PREF_KEYSTORE_PATH), passwords));
    }

    private PreferenceStore preferences(String keystorePath) throws IOException {
        PreferenceStore store = new PreferenceStore(temp.getRoot().toPath().resolve("prefs").toString());
        store.setValue(McpPlugin.PREF_KEYSTORE_PATH, keystorePath);
        store.save();
        return store;
    }

    /** The path a fresh start would read. */
    private String savedPath() {
        try {
            PreferenceStore onDisk = new PreferenceStore(temp.getRoot().toPath().resolve("prefs").toString());
            onDisk.load();
            return onDisk.getString(McpPlugin.PREF_KEYSTORE_PATH);
        } catch (IOException e) {
            throw new AssertionError(e);
        }
    }

    private static void assertOpens(String keystore, String password) throws Exception {
        KeyStore opened = KeyStore.getInstance("PKCS12");
        try (FileInputStream in = new FileInputStream(keystore)) {
            opened.load(in, password.toCharArray());
        }
        assertTrue(opened.containsAlias("archi-mcp"));
    }

    @Test
    public void shouldBeInstantiable_whenCreated() {
        McpPreferencePage page = new McpPreferencePage();
        assertNotNull("Page should be instantiable", page);
    }

    @Test
    public void shouldHaveCorrectDescription_whenCreated() {
        McpPreferencePage page = new McpPreferencePage();
        assertEquals("Configuration settings for the ArchiMate MCP Server.", page.getDescription());
    }

    @Test
    public void shouldExtendFieldEditorPreferencePage() {
        McpPreferencePage page = new McpPreferencePage();
        assertTrue("Should extend FieldEditorPreferencePage",
                page instanceof FieldEditorPreferencePage);
    }

    @Test
    public void shouldImplementIWorkbenchPreferencePage() {
        McpPreferencePage page = new McpPreferencePage();
        assertTrue("Should implement IWorkbenchPreferencePage",
                page instanceof IWorkbenchPreferencePage);
    }

    @Test
    public void shouldUseGridLayout() {
        // FieldEditorPreferencePage uses GRID or FLAT layout
        // Constructor calls super(GRID), which we can verify via description being set
        // (Description is only shown in GRID layout mode)
        McpPreferencePage page = new McpPreferencePage();
        assertNotNull("Description should be set (implies GRID layout)", page.getDescription());
    }

    @Test
    public void shouldSayTheReadOnlySettingAppliesAtTheNextStart() {
        assertTrue(McpPreferencePage.READ_ONLY_LABEL, McpPreferencePage.READ_ONLY_LABEL.startsWith("&Read-only"));
        assertTrue(McpPreferencePage.READ_ONLY_LABEL,
                McpPreferencePage.READ_ONLY_LABEL.contains("applies when the server next starts"));
    }

    @Test
    public void shouldBindTheReadOnlyCheckboxToItsKey() throws java.io.IOException {
        String page = pageSource();
        assertTrue("the page binds a checkbox to the read-only key with its label",
                page.contains("new BooleanFieldEditor(McpPlugin.PREF_READ_ONLY, READ_ONLY_LABEL, parent)"));
        assertEquals("mcp.server.readOnly", net.vheerden.archi.mcp.McpPlugin.PREF_READ_ONLY);
    }

    @Test
    public void shouldLabelTheImageSourcesCheckbox_andSayItAppliesAtTheNextStart() {
        String label = McpPreferencePage.ALLOW_SERVER_IMAGE_SOURCES_LABEL;
        assertTrue(label, label.contains("&file paths and URLs, and exported files,"));
        assertTrue(label, label.contains("reachable from other machines"));
        assertTrue(label, label.contains("applies when the server next starts"));
    }

    @Test
    public void shouldOfferTheImageSourcesCheckboxOnlyForAValidBindReachableFromOtherMachines() {
        assertFalse(McpPreferencePage.isExposedValidBind("127.0.0.1"));
        assertFalse(McpPreferencePage.isExposedValidBind("localhost"));
        assertFalse(McpPreferencePage.isExposedValidBind("::1"));
        assertFalse("an invalid bind", McpPreferencePage.isExposedValidBind("999.1.1.1"));
        assertFalse("half typed", McpPreferencePage.isExposedValidBind("192.168."));
        assertFalse("reachable, but not an address this page accepts", McpPreferencePage.isExposedValidBind("::"));
        assertFalse(McpPreferencePage.isExposedValidBind(""));
        assertFalse(McpPreferencePage.isExposedValidBind(null));
        assertTrue(McpPreferencePage.isExposedValidBind("0.0.0.0"));
        assertTrue(McpPreferencePage.isExposedValidBind("192.168.1.10"));
    }

    @Test
    public void shouldBindTheImageSourcesCheckboxDirectlyUnderTheBindAddress() throws java.io.IOException {
        String page = pageSource();
        int bind = page.indexOf("addField(bindAddressEditor);");
        int checkbox = page.indexOf("allowServerImageSourcesEditor = new BooleanFieldEditor(");
        int next = page.indexOf("McpPlugin.PREF_AUTO_START");
        assertTrue(bind > 0 && checkbox > bind && next > checkbox);
        assertTrue(page.contains("McpPlugin.PREF_ALLOW_SERVER_IMAGE_SOURCES, ALLOW_SERVER_IMAGE_SOURCES_LABEL, parent);"));
        assertEquals("mcp.server.allowServerImageSources",
                net.vheerden.archi.mcp.McpPlugin.PREF_ALLOW_SERVER_IMAGE_SOURCES);
    }

    @Test
    public void shouldFollowTheBindText_andOnlyEverGreyTheImageSourcesCheckbox() throws java.io.IOException {
        String page = pageSource();
        String updater = page.substring(page.indexOf("private void updateImageSourcesEnabled() {"));
        updater = updater.substring(0, updater.indexOf("\n    }\n") + 6);
        assertTrue(updater, updater.contains("allowServerImageSourcesEditor.setEnabled("
                + "isExposedValidBind(bindAddressEditor.getStringValue()), fieldParent);"));
        for (String writes : new String[] {"setBooleanValue", "loadDefault", "store()", "setValue(", "load()"}) {
            assertFalse("greying the checkbox never changes its value: " + writes, updater.contains(writes));
        }
        String initialize = page.substring(page.indexOf("protected void initialize() {"));
        initialize = initialize.substring(0, initialize.indexOf("\n    }\n"));
        assertTrue(initialize.contains("updateImageSourcesEnabled();"));
        String change = page.substring(page.indexOf("} else if (event.getSource() == bindAddressEditor) {"));
        change = change.substring(0, change.indexOf("\n        }"));
        assertTrue(change, change.contains("updateImageSourcesEnabled();"));
        String defaults = page.substring(page.indexOf("protected void performDefaults() {"));
        defaults = defaults.substring(0, defaults.indexOf("\n    }\n"));
        assertTrue(defaults.contains("updateImageSourcesEnabled();"));
    }

    private static final String BASE = "This bind address exposes the MCP Server to other devices on your network: any "
            + "device that can reach this machine can call its tools.";
    private static final String CLOSE = " Only bind to a non-loopback address on a trusted network, or enable "
            + "bearer-token authentication below to require a secret on every request.";
    private static final String CHANGES = " That includes changing and deleting model content.";
    private static final String READ_ONLY = " The server is read-only, so those tools can read the model but not change it.";
    private static final String FILES = " Image file paths, URLs and exported files are allowed too, so a caller can "
            + "read files this machine can see and write exports to its disk.";

    @Test
    public void shouldSayWhatAnExposedServerOffers_forEachReadOnlyAndFileAccessSetting() {
        assertEquals(BASE + CHANGES + CLOSE, McpPreferencePage.exposureWarningText(false, false));
        assertEquals(BASE + CHANGES + FILES + CLOSE, McpPreferencePage.exposureWarningText(false, true));
        assertEquals(BASE + READ_ONLY + CLOSE, McpPreferencePage.exposureWarningText(true, false));
        assertEquals("a read-only server writes no files and imports no images, so the setting changes nothing",
                BASE + READ_ONLY + CLOSE, McpPreferencePage.exposureWarningText(true, true));
    }

    @Test
    public void shouldClaimFileAccessOnlyWhileTheSettingAllowsIt_onAServerThatCanChangeTheModel() {
        for (boolean readOnly : new boolean[] {false, true}) {
            for (boolean allow : new boolean[] {false, true}) {
                String text = McpPreferencePage.exposureWarningText(readOnly, allow);
                assertFalse(text, text.contains("file read/write"));
                assertEquals(text, !readOnly && allow, text.contains("files"));
                assertFalse("no tool count", text.matches(".*\\d.*"));
            }
        }
    }

    @Test
    public void shouldRefreshTheExposureBanner_whenReadOnlyOrFileAccessIsToggled() throws java.io.IOException {
        String page = pageSource();
        String change = page.substring(page.indexOf("public void propertyChange(PropertyChangeEvent event) {"));
        change = change.substring(0, change.indexOf("\n    }\n"));
        String branch = "} else if (event.getSource() == readOnlyEditor || event.getSource() == allowServerImageSourcesEditor) {";
        assertTrue(change, change.contains(branch));
        String body = change.substring(change.indexOf(branch));
        assertTrue(body, body.contains("updateExposureWarning();"));
        assertTrue(page.contains("readOnlyEditor = new BooleanFieldEditor(McpPlugin.PREF_READ_ONLY, READ_ONLY_LABEL, parent);"));
        String updater = page.substring(page.indexOf("private void updateExposureWarning() {"));
        updater = updater.substring(0, updater.indexOf("\n    }\n"));
        assertTrue("the guard lets a text change through", updater.contains(
                "if (newState == exposureState && java.util.Objects.equals(newText, exposureText)) {"));
        assertTrue(updater.contains("exposureWarningText(readOnlyEditor != null && readOnlyEditor.getBooleanValue(),"));
    }

    private static String pageSource() throws java.io.IOException {
        return RepoFiles.read("net.vheerden.archi.mcp/src/net/vheerden/archi/mcp/ui/McpPreferencePage.java");
    }

    // ---- saving a model to disk ----

    @Test
    public void shouldAskOnlyBeforeTheSaveQuestionIsTurnedOff_andKeepItOnWhenCancelled() {
        int[] asked = new int[1];
        java.util.function.BooleanSupplier cancel = () -> {
            asked[0]++;
            return false;
        };
        assertTrue("stays on", McpPreferencePage.mayStore(true, true, cancel));
        assertTrue("goes on", McpPreferencePage.mayStore(false, true, cancel));
        assertTrue("stays off", McpPreferencePage.mayStore(false, false, cancel));
        assertEquals("only turning it off asks", 0, asked[0]);

        assertFalse("cancelled", McpPreferencePage.mayStore(true, false, cancel));
        assertEquals(1, asked[0]);
        assertTrue("confirmed", McpPreferencePage.mayStore(true, false, () -> true));
    }

    /** The question comes before anything on the page is stored, whichever control unticked the box. */
    @Test
    public void shouldAskBeforeStoringAnything_andTickTheBoxAgainWhenCancelled() throws java.io.IOException {
        String ok = pageSource();
        ok = ok.substring(ok.indexOf("public boolean performOk() {"));
        ok = ok.substring(0, ok.indexOf("\n    }\n"));
        int question = ok.indexOf("mayStore(asksBeforeSaving(), askBeforeSavingEditor.getBooleanValue(),");
        assertTrue(ok, question > 0 && question < ok.indexOf("super.performOk()"));
        assertTrue(ok, ok.indexOf("askBeforeSavingEditor.tick();") < ok.indexOf("return false;"));
        assertTrue(McpPreferencePage.STOP_ASKING_TEXT.contains("yours too"));
        assertTrue(McpPreferencePage.STOP_ASKING_TEXT.contains("cannot be undone"));
    }

    /** A refusal names the setting, so the person must find that name on the page. */
    @Test
    public void shouldNameTheModelsFolderFieldAsTheRefusalsDo() throws java.io.IOException {
        assertTrue(McpPreferencePage.MODELS_FOLDER_LABEL.replace("&", "").startsWith("Models folder"));
        assertTrue(java.nio.file.Files.readString(RepoFiles.path(
                "net.vheerden.archi.mcp/src/net/vheerden/archi/mcp/model/ModelFilePath.java"))
                .contains("FOLDER_SETTING = \"Models folder\""));
        assertTrue(pageSource().contains(
                "new DirectoryFieldEditor(McpPlugin.PREF_MODELS_FOLDER, MODELS_FOLDER_LABEL, parent)"));
        assertEquals("mcp.server.modelsFolder", McpPlugin.PREF_MODELS_FOLDER);
        assertEquals("mcp.server.askBeforeSaving", McpPlugin.PREF_ASK_BEFORE_SAVING);
    }
}
