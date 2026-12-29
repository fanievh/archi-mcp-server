package net.vheerden.archi.mcp.ui;

import java.io.IOException;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

import org.eclipse.core.runtime.preferences.InstanceScope;
import org.eclipse.jface.dialogs.IMessageProvider;
import org.eclipse.jface.fieldassist.ControlDecoration;
import org.eclipse.jface.fieldassist.FieldDecoration;
import org.eclipse.jface.fieldassist.FieldDecorationRegistry;
import org.eclipse.jface.preference.BooleanFieldEditor;
import org.eclipse.jface.preference.ComboFieldEditor;
import org.eclipse.jface.preference.DirectoryFieldEditor;
import org.eclipse.jface.preference.FieldEditorPreferencePage;
import org.eclipse.jface.preference.FileFieldEditor;
import org.eclipse.jface.preference.IntegerFieldEditor;
import org.eclipse.jface.preference.IPersistentPreferenceStore;
import org.eclipse.jface.preference.IPreferenceStore;
import org.eclipse.swt.SWT;
import org.eclipse.jface.util.PropertyChangeEvent;
import org.eclipse.swt.dnd.Clipboard;
import org.eclipse.swt.dnd.TextTransfer;
import org.eclipse.swt.dnd.Transfer;
import org.eclipse.swt.events.SelectionAdapter;
import org.eclipse.swt.events.SelectionEvent;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Text;
import org.eclipse.ui.IWorkbench;
import org.eclipse.ui.IWorkbenchPreferencePage;
import org.eclipse.ui.preferences.ScopedPreferenceStore;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import net.vheerden.archi.mcp.McpPlugin;
import net.vheerden.archi.mcp.server.BearerTokenStore;
import net.vheerden.archi.mcp.server.CertificateGenerator;
import net.vheerden.archi.mcp.server.KeystorePasswordStore;
import net.vheerden.archi.mcp.server.BindExposure;

/**
 * Preferences page for MCP Server configuration.
 * Accessible via Window &gt; Preferences &gt; MCP Server.
 */
public class McpPreferencePage extends FieldEditorPreferencePage
        implements IWorkbenchPreferencePage {

    private static final Logger logger = LoggerFactory.getLogger(McpPreferencePage.class);

    private static final String[][] LOG_LEVELS = {
        {"DEBUG", "DEBUG"},
        {"INFO", "INFO"},
        {"WARN", "WARN"},
        {"ERROR", "ERROR"}
    };

    /** Placeholder shown in the token field when no token has been generated yet. */
    private static final String TOKEN_PLACEHOLDER = "—";

    /** The read-only checkbox's label. The server reads the setting once as it starts. */
    static final String READ_ONLY_LABEL =
            "&Read-only: offer only tools that cannot change the model (applies when the server next starts)";

    /** The full-replies checkbox's label. The server reads the setting once as it starts. */
    static final String FULL_REPLIES_LABEL =
            "F&ull replies: keep next steps, timing and unchanged fields in every reply (applies when the "
                    + "server next starts)";

    /** The checkbox that makes every save an agent asks for wait for approval. The server reads it at every save. */
    static final String ASK_BEFORE_SAVING_LABEL =
            "Always ask before sa&ving a model to disk, even with approval mode off";

    /** The folder field's label. Refusals to save name it, so an agent can tell its user what to set. */
    static final String MODELS_FOLDER_LABEL = "Mo&dels folder (where agents may save new models):";

    static final String STOP_ASKING_TITLE = "Stop asking before saves?";

    static final String STOP_ASKING_TEXT =
            "While approval mode is off, an agent will then be able to save a model to disk without asking you. "
                    + "A save replaces the model's file, includes every unsaved change in the model, yours too, "
                    + "and cannot be undone.\n\nStop asking?";

    /** The image-sources checkbox's label. The server reads the setting once as it starts. */
    static final String ALLOW_SERVER_IMAGE_SOURCES_LABEL =
            "Allow image &file paths and URLs, and exported files, when the server is reachable from other "
                    + "machines (applies when the server next starts)";

    /**
     * The amber exposure warning, a pure function of the page's own two settings so it says what this
     * exposed server will offer and nothing more. Names the stakes in user vocabulary, not security
     * jargon. Deliberately category-phrased with no hard-coded tool count (the count is
     * registry-derived and in flux; a literal here would rot). It claims file access only while the
     * image-sources setting allows it on a server that can act on it: a read-only server writes no
     * files and does not import images, so there the setting changes nothing and the warning says
     * nothing about files. The closing sentence points the user at the Authentication section as a
     * mitigation.
     *
     * @param readOnly              the page's Read-only setting
     * @param allowServerFileAccess the page's image-sources setting
     */
    static String exposureWarningText(boolean readOnly, boolean allowServerFileAccess) {
        StringBuilder text = new StringBuilder(
                "This bind address exposes the MCP Server to other devices on your network: any device that "
                + "can reach this machine can call its tools.");
        if (readOnly) {
            text.append(" The server is read-only, so those tools can read the model but not change it.");
        } else {
            text.append(" That includes changing and deleting model content.");
            if (allowServerFileAccess) {
                text.append(" Image file paths, URLs and exported files are allowed too, so a caller can read "
                        + "files this machine can see and write exports to its disk.");
            }
        }
        return text.append(" Only bind to a non-loopback address on a trusted network, or enable bearer-token "
                + "authentication below to require a secret on every request.").toString();
    }

    /**
     * Exposure copy once a token mitigates it (blue/INFORMATION). The bind is still non-loopback, but
     * every request now needs a valid token, so the framing softens from warning to advisory and
     * recommends TLS (the token travels in cleartext on a plain-HTTP LAN bind).
     */
    private static final String EXPOSURE_MITIGATED_TEXT =
            "This bind address exposes the MCP Server to other devices on your network, but "
            + "bearer-token authentication is enabled, so every request must present a valid token. "
            + "Consider enabling TLS below so the token is not sent in cleartext on the network.";

    /** Inline note under the Authentication section. */
    private static final String AUTH_SECTION_NOTE =
            "Generating or regenerating the token invalidates any client still using the old token — "
            + "you must update each client's Authorization header. On a non-loopback bind, also enable "
            + "TLS so the token is not sent in cleartext.";

    // Tri-state exposure banner: NONE (loopback), AMBER (exposed, no token mitigation),
    // BLUE (exposed but token-mitigated). Replaces the prior boolean so blue/amber/none transitions
    // stay idempotent across the multiple events a single keystroke or toggle can fire.
    private static final int EXPOSURE_NONE = 0;
    private static final int EXPOSURE_AMBER = 1;
    private static final int EXPOSURE_BLUE = 2;

    /** The Read-only checkbox: the amber warning says what a read-only server offers. */
    private BooleanFieldEditor readOnlyEditor;

    private AskBeforeSavingEditor askBeforeSavingEditor;

    private IpAddressFieldEditor bindAddressEditor;

    private IntegerFieldEditor portEditor;
    /** Offered only while the bind address is a valid one reachable from other machines. */
    private BooleanFieldEditor allowServerImageSourcesEditor;
    private ControlDecoration bindExposureDecoration;
    /** Tracks which exposure banner is currently shown, so updates are idempotent. */
    private int exposureState = EXPOSURE_NONE;
    /** The banner text currently shown, so a settings change that rewrites the amber text still refreshes it. */
    private String exposureText;
    private BooleanFieldEditor tlsEnabledEditor;
    private FileFieldEditor keystorePathEditor;
    /**
     * Masked, secure-storage-backed keystore-password field. NOT a field editor —
     * it is not bound to any plain-store key; its value lives only in Equinox secure storage via
     * {@link KeystorePasswordStore}, loaded on open and persisted in {@link #performOk()}.
     */
    private Text keystorePasswordText;
    private Button generateButton;
    private Composite fieldParent;

    // --- Authentication section (token half of the auth audit finding) ---
    private BooleanFieldEditor authEnabledEditor;
    private Text tokenText;
    private Button copyButton;
    private Button regenerateButton;
    private Clipboard clipboard;
    /** Cached current token (or null), refreshed from secure storage; drives Copy/enablement. */
    private String currentToken;

    public McpPreferencePage() {
        super(GRID);
        setDescription("Configuration settings for the ArchiMate MCP Server.");
    }

    @Override
    public void init(IWorkbench workbench) {
        setPreferenceStore(new ScopedPreferenceStore(InstanceScope.INSTANCE, McpPlugin.PLUGIN_ID));
    }

    @Override
    protected void createFieldEditors() {
        Composite parent = getFieldEditorParent();
        this.fieldParent = parent;

        IntegerFieldEditor port = new IntegerFieldEditor(
                McpPlugin.PREF_PORT, "&Port:", parent, 5);
        port.setValidRange(1, 65535);
        addField(port);
        portEditor = port;

        bindAddressEditor = new IpAddressFieldEditor(
                McpPlugin.PREF_BIND_ADDRESS, "&Bind address:", parent);
        addField(bindAddressEditor);

        // Warning field decoration on the bind-address text control — shown only when the bind is
        // a valid, non-loopback (exposed) value. Created hidden; toggled by updateExposureWarning().
        Text bindText = bindAddressEditor.getBindTextControl();
        if (bindText != null) {
            bindExposureDecoration = new ControlDecoration(bindText, SWT.LEFT | SWT.TOP);
            FieldDecoration warnDec = FieldDecorationRegistry.getDefault()
                    .getFieldDecoration(FieldDecorationRegistry.DEC_WARNING);
            bindExposureDecoration.setImage(warnDec.getImage());
            bindExposureDecoration.setDescriptionText(exposureWarningText(false, false));
            bindExposureDecoration.hide();
        }

        allowServerImageSourcesEditor = new BooleanFieldEditor(
                McpPlugin.PREF_ALLOW_SERVER_IMAGE_SOURCES, ALLOW_SERVER_IMAGE_SOURCES_LABEL, parent);
        addField(allowServerImageSourcesEditor);

        addField(new BooleanFieldEditor(
                McpPlugin.PREF_AUTO_START, "&Auto-start on launch", parent));

        addField(new ComboFieldEditor(
                McpPlugin.PREF_LOG_LEVEL, "&Log level:", LOG_LEVELS, parent));

        readOnlyEditor = new BooleanFieldEditor(McpPlugin.PREF_READ_ONLY, READ_ONLY_LABEL, parent);
        addField(readOnlyEditor);

        addField(new BooleanFieldEditor(McpPlugin.PREF_FULL_REPLIES, FULL_REPLIES_LABEL, parent));

        askBeforeSavingEditor = new AskBeforeSavingEditor(parent);
        addField(askBeforeSavingEditor);

        addField(new DirectoryFieldEditor(McpPlugin.PREF_MODELS_FOLDER, MODELS_FOLDER_LABEL, parent));

        // --- TLS Section separator ---
        Label separator = new Label(parent, SWT.SEPARATOR | SWT.HORIZONTAL);
        separator.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false, 3, 1));

        Label tlsLabel = new Label(parent, SWT.NONE);
        tlsLabel.setText("TLS / HTTPS");
        tlsLabel.setLayoutData(new GridData(SWT.LEFT, SWT.CENTER, false, false, 3, 1));

        tlsEnabledEditor = new BooleanFieldEditor(
                McpPlugin.PREF_TLS_ENABLED, "Enable &TLS (HTTPS)", parent);
        addField(tlsEnabledEditor);

        keystorePathEditor = new FileFieldEditor(
                McpPlugin.PREF_KEYSTORE_PATH, "&Keystore file:", parent);
        keystorePathEditor.setFileExtensions(new String[]{"*.p12", "*.pfx", "*.jks", "*.*"});
        addField(keystorePathEditor);

        // Keystore password: a MASKED, secure-storage-backed field. Unlike the other
        // TLS controls it is NOT a field editor — it is not bound to a plain-store pref key, so the
        // secret never lands in .metadata cleartext. Modelled on the bearer-token tokenRow
        // (a 3-col composite spanning the page), but EDITABLE + MASKED rather than read-only.
        Composite keystorePwRow = new Composite(parent, SWT.NONE);
        keystorePwRow.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false, 3, 1));
        keystorePwRow.setLayout(new GridLayout(2, false));

        Label keystorePwCaption = new Label(keystorePwRow, SWT.NONE);
        keystorePwCaption.setText("Keystore password:");

        keystorePasswordText = new Text(keystorePwRow, SWT.PASSWORD | SWT.BORDER | SWT.SINGLE);
        keystorePasswordText.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        // Load the current value on open: secure storage first, legacy-plain fallback for a
        // not-yet-migrated config. An unreadable store maps to empty + WARN, never a crash.
        setKeystorePasswordField(currentKeystorePasswordOrEmpty());

        // Generate Self-Signed Certificate button — own row spanning all columns
        Composite buttonRow = new Composite(parent, SWT.NONE);
        buttonRow.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false, 3, 1));
        buttonRow.setLayout(new GridLayout(1, false));
        generateButton = new Button(buttonRow, SWT.PUSH);
        generateButton.setText("Generate Self-Signed Certificate...");
        generateButton.addSelectionListener(new SelectionAdapter() {
            @Override
            public void widgetSelected(SelectionEvent e) {
                generateSelfSignedCertificate();
            }
        });

        // --- Authentication Section (opt-in bearer token; mirrors the TLS section block) ---
        Label authSeparator = new Label(parent, SWT.SEPARATOR | SWT.HORIZONTAL);
        authSeparator.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false, 3, 1));

        Label authLabel = new Label(parent, SWT.NONE);
        authLabel.setText("Authentication");
        authLabel.setLayoutData(new GridData(SWT.LEFT, SWT.CENTER, false, false, 3, 1));

        authEnabledEditor = new BooleanFieldEditor(
                McpPlugin.PREF_AUTH_TOKEN_ENABLED, "Enable bearer-token &authentication", parent);
        addField(authEnabledEditor);

        // Token display + Copy on one row (a 3-column composite spanning all page columns).
        Composite tokenRow = new Composite(parent, SWT.NONE);
        tokenRow.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false, 3, 1));
        tokenRow.setLayout(new GridLayout(3, false));

        Label tokenCaption = new Label(tokenRow, SWT.NONE);
        tokenCaption.setText("Token:");

        // Read-only so the user can see/select/copy but never edit the secret in place.
        tokenText = new Text(tokenRow, SWT.READ_ONLY | SWT.BORDER | SWT.SINGLE);
        tokenText.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));

        copyButton = new Button(tokenRow, SWT.PUSH);
        copyButton.setText("Cop&y");
        copyButton.addSelectionListener(new SelectionAdapter() {
            @Override
            public void widgetSelected(SelectionEvent e) {
                copyTokenToClipboard();
            }
        });

        // Generate / Regenerate button — own row, mirroring the certificate button.
        Composite authButtonRow = new Composite(parent, SWT.NONE);
        authButtonRow.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false, 3, 1));
        authButtonRow.setLayout(new GridLayout(1, false));
        regenerateButton = new Button(authButtonRow, SWT.PUSH);
        regenerateButton.setText("Generate / Regenerate token...");
        regenerateButton.addSelectionListener(new SelectionAdapter() {
            @Override
            public void widgetSelected(SelectionEvent e) {
                generateOrRegenerateToken();
            }
        });

        Label authNote = new Label(parent, SWT.WRAP);
        authNote.setText(AUTH_SECTION_NOTE);
        GridData authNoteData = new GridData(SWT.FILL, SWT.CENTER, true, false, 3, 1);
        authNoteData.widthHint = 380; // wrap to the page width rather than stretching the dialog
        authNote.setLayoutData(authNoteData);

        clipboard = new Clipboard(parent.getDisplay());
        refreshTokenDisplay();
    }

    @Override
    protected void initialize() {
        super.initialize();
        if (McpPlugin.getDefault() != null) { // the port the server uses, where the stored text is not one
            portEditor.setStringValue(portShown(portEditor.getStringValue(), McpPlugin.getDefault().getServerPort()));
        }
        if (asksBeforeSaving()) { // the setting the server uses, where the stored text is not one
            askBeforeSavingEditor.tick();
        }
        updateTlsFieldsEnabled();
        updateAuthFieldsEnabled();
        // Reflect the stored bind value on page open (warning present immediately if the
        // stored bind is already non-loopback; absent for the default 127.0.0.1).
        updateExposureWarning();
        updateImageSourcesEnabled();
    }

    /**
     * What the port field shows: the stored text when it is a port, else the port the server falls
     * back to and listens on, so the page never shows a value the server is not using.
     */
    static String portShown(String stored, int effective) {
        try {
            int port = Integer.parseInt(stored == null ? "" : stored.trim());
            if (port >= 1 && port <= 65535) {
                return stored.trim();
            }
        } catch (NumberFormatException e) {
            // not a number: the server uses its fallback
        }
        return String.valueOf(effective);
    }

    @Override
    public void propertyChange(PropertyChangeEvent event) {
        super.propertyChange(event);
        if (event.getSource() == tlsEnabledEditor) {
            updateTlsFieldsEnabled();
        } else if (event.getSource() == authEnabledEditor) {
            // Ticking Enable with no token auto-generates one; disabling keeps the token
            // (re-enabling reuses it). Then refresh control enablement and re-evaluate the
            // exposure banner (auth-on with a token softens amber -> blue).
            if (Boolean.TRUE.equals(event.getNewValue()) && currentTokenOrNull() == null) {
                ensureTokenGenerated();
            }
            updateAuthFieldsEnabled();
            updateExposureWarning();
        } else if (event.getSource() == bindAddressEditor) {
            // Recompute on every bind-address change (value or validity). updateExposureWarning()
            // self-gates on validity, so partial/invalid input never shows the banner.
            updateExposureWarning();
            updateImageSourcesEnabled();
        } else if (event.getSource() == readOnlyEditor || event.getSource() == allowServerImageSourcesEditor) {
            // The amber text says what the exposed server offers, which these two settings decide.
            updateExposureWarning();
        }
    }

    @Override
    protected void performDefaults() {
        super.performDefaults();
        // Restore Defaults reloads the (loopback) default bind and the auth-disabled default; keep
        // the dependent UI in sync. The token itself is NOT cleared (it lives in secure storage, is
        // not a field-editor default) so re-enabling reuses it.
        refreshTokenDisplay();
        updateAuthFieldsEnabled();
        updateExposureWarning();
        updateImageSourcesEnabled();
    }

    @Override
    public boolean performOk() {
        // Asked here rather than when the box is unticked: Restore Defaults can untick it too, where an
        // administrator preset it off, and nothing changes until the page is applied.
        if (askBeforeSavingEditor != null && !mayStore(asksBeforeSaving(), askBeforeSavingEditor.getBooleanValue(),
                () -> org.eclipse.jface.dialogs.MessageDialog.openConfirm(getShell(), STOP_ASKING_TITLE,
                        STOP_ASKING_TEXT))) {
            askBeforeSavingEditor.tick();
            return false; // the page stays open with the box ticked again, and nothing was stored
        }
        boolean ok = super.performOk();
        // Persist the keystore password to secure storage (never the plain store). super.performOk()
        // has already stored every FIELD EDITOR (port, path, TLS flag …); the password is not one of
        // them, so this is the only place it is written — and it goes to KeystorePasswordStore.
        // If the secure write fails, keep the dialog OPEN (return false) so the user is not misled into
        // thinking the password saved — they can Cancel to discard, or fix secure storage and retry.
        boolean passwordSaved = persistKeystorePassword();
        return ok && passwordSaved;
    }

    /**
     * Whether the page may store its value of the ask-before-saving setting: always, unless that turns the
     * setting off, which a person must confirm.
     */
    static boolean mayStore(boolean asksNow, boolean asksAfterwards, BooleanSupplier confirm) {
        return !asksNow || asksAfterwards || confirm.getAsBoolean();
    }

    /** The setting as the server reads it, which for an unusable stored value is on. */
    private static boolean asksBeforeSaving() {
        McpPlugin plugin = McpPlugin.getDefault();
        return plugin == null || plugin.isAskBeforeSaving();
    }

    /** The ask-before-saving checkbox, which the page can tick again. */
    static final class AskBeforeSavingEditor extends BooleanFieldEditor {

        private final Composite parent;

        AskBeforeSavingEditor(Composite parent) {
            super(McpPlugin.PREF_ASK_BEFORE_SAVING, ASK_BEFORE_SAVING_LABEL, parent);
            this.parent = parent;
        }

        void tick() {
            if (!getBooleanValue()) {
                setPresentsDefaultValue(false); // or the page would store a preset "off" in its place
                getChangeControl(parent).setSelection(true);
            }
        }
    }

    /**
     * Persists the masked field's value to secure storage and ensures the secret is not left in the
     * plain store: non-blank → {@link KeystorePasswordStore#set}; blank → clear. On a
     * durable success the legacy plain key is cleared too, so a {@code grep} of {@code .prefs} shows
     * no password regardless of migration timing. On a storage failure the legacy plain value is left
     * untouched (no data loss) and a value-free error dialog is shown.
     *
     * @return {@code true} if the value was persisted (or there is nothing to persist); {@code false}
     *         if a storage failure prevented the save (so {@link #performOk()} keeps the dialog open)
     */
    private boolean persistKeystorePassword() {
        if (keystorePasswordText == null || keystorePasswordText.isDisposed()) {
            return true;
        }
        String value = keystorePasswordText.getText();
        try {
            if (value == null || value.isBlank()) {
                KeystorePasswordStore.clear();
            } else {
                KeystorePasswordStore.set(value);
            }
        } catch (RuntimeException e) {
            // Leave the plain store exactly as it was (no data loss); surface a value-free error and
            // report failure so the prefs dialog does not silently close on an unsaved password.
            showKeystoreStorageError(e);
            return false;
        }
        // Durable secure write/clear confirmed → make sure the secret is not also in the plain store.
        clearLegacyPlainKeystorePassword();
        return true;
    }

    /**
     * Clears the legacy plain {@code PREF_KEYSTORE_PASSWORD} value from the instance-scope preference
     * store and flushes it to disk, so a {@code grep} sees nothing immediately after OK. Setting
     * it to the empty default removes the on-disk entry. Never writes a password value.
     */
    private void clearLegacyPlainKeystorePassword() {
        var store = getPreferenceStore();
        store.setValue(McpPlugin.PREF_KEYSTORE_PASSWORD, McpPlugin.DEFAULT_KEYSTORE_PASSWORD);
        if (store instanceof IPersistentPreferenceStore persistent && persistent.needsSaving()) {
            try {
                persistent.save();
            } catch (IOException e) {
                logger.warn("Could not flush the cleared legacy keystore password to the preference store", e);
            }
        }
    }

    /**
     * Reads the current keystore password for display: secure storage first, then a
     * legacy-plain fallback so a not-yet-migrated config still shows its value. An unreadable secure
     * store maps to the legacy/empty value with a WARN — never a crash, never an echoed value.
     *
     * @return the current password, or empty string if none is set or the store is unreadable
     */
    private String currentKeystorePasswordOrEmpty() {
        try {
            String pw = KeystorePasswordStore.get();
            if (pw != null && !pw.isBlank()) {
                return pw;
            }
        } catch (KeystorePasswordStore.KeystorePasswordStoreException e) {
            logger.warn("Could not read keystore password from secure storage for display", e);
        }
        McpPlugin plugin = McpPlugin.getDefault();
        return plugin != null ? plugin.getLegacyKeystorePassword() : "";
    }

    /** Null/disposed-safe setter for the masked keystore-password field. */
    private void setKeystorePasswordField(String value) {
        if (keystorePasswordText != null && !keystorePasswordText.isDisposed()) {
            keystorePasswordText.setText(value != null ? value : "");
        }
    }

    private void showKeystoreStorageError(Throwable e) {
        // Log the full exception for diagnosis, but keep the dialog a fixed, value-free string:
        // a future/odd secure-storage layer could embed the value-that-failed-to-encrypt in its
        // message, so we never echo arbitrary throwable text here.
        logger.error("Keystore-password secure-storage operation failed", e);
        org.eclipse.jface.dialogs.MessageDialog.openError(
                getShell(),
                "Secure storage unavailable",
                "Could not store the keystore password. Secure storage could not be unlocked — its "
                + "OS-protected master password could not be obtained (e.g. a missing or locked entry "
                + "in the macOS Keychain or Windows Credential Store). Your existing TLS configuration "
                + "is unchanged. To reset secure storage, see \"Troubleshooting: secure storage\" in "
                + "the README. Full details are in the .metadata/.log file in your Archi workspace.");
    }

    @Override
    public void dispose() {
        // The ControlDecoration also self-disposes via the text control's dispose listener; this
        // makes the lifecycle explicit and releases the hover shell deterministically.
        if (bindExposureDecoration != null) {
            bindExposureDecoration.dispose();
            bindExposureDecoration = null;
        }
        if (clipboard != null) {
            clipboard.dispose();
            clipboard = null;
        }
        super.dispose();
    }

    /**
     * Shows the exposure warning (page-top banner + field decoration) <em>iff</em> the bind
     * address is a valid, exposed value — i.e. exactly when the server's Origin/Host guard stops
     * enforcing for that bind.
     *
     * <p>Self-gates on validity: a syntactically invalid bind is left to the existing
     * {@link IpAddressFieldEditor} error state and shows no exposure banner. Loopback literals
     * ({@code 127.x}, {@code localhost}) classify as safe instantly, so there is no transient
     * flicker while typing them. The exposure decision reads the server's own {@link BindExposure}
     * classification, so the warning can never drift from enforcement. The amber text follows the
     * Read-only and image-sources settings ({@link #exposureWarningText}).</p>
     */
    private void updateExposureWarning() {
        if (bindAddressEditor == null) {
            return;
        }
        // getStringValue() reads the text control directly, so it reflects the current widget text
        // for both the VALUE and IS_VALID events a single keystroke may fire.
        boolean exposed = isExposedValidBind(bindAddressEditor.getStringValue());

        // Tri-state: none if loopback; blue if exposed-but-token-mitigated; amber otherwise.
        int newState = !exposed ? EXPOSURE_NONE : (isTokenMitigated() ? EXPOSURE_BLUE : EXPOSURE_AMBER);

        String newText = switch (newState) {
            case EXPOSURE_AMBER -> exposureWarningText(readOnlyEditor != null && readOnlyEditor.getBooleanValue(),
                    allowServerImageSourcesEditor != null && allowServerImageSourcesEditor.getBooleanValue());
            case EXPOSURE_BLUE -> EXPOSURE_MITIGATED_TEXT;
            default -> null;
        };

        // Idempotent: only touch the page message channel when the banner actually changes. A keystroke
        // can fire both VALUE and IS_VALID events, and an auth toggle re-enters here too; without
        // this guard each recompute would needlessly disturb the page description.
        if (newState == exposureState && java.util.Objects.equals(newText, exposureText)) {
            return;
        }
        exposureState = newState;
        exposureText = newText;

        switch (newState) {
            case EXPOSURE_AMBER -> setMessage(newText, IMessageProvider.WARNING);
            case EXPOSURE_BLUE -> setMessage(newText, IMessageProvider.INFORMATION);
            // Clear only our banner. This does not touch the validator's error message
            // (setErrorMessage is a separate channel that takes display precedence), so the validator wins.
            default -> setMessage(null, IMessageProvider.NONE);
        }
        if (bindExposureDecoration != null) {
            if (newState == EXPOSURE_AMBER) {
                bindExposureDecoration.setDescriptionText(newText);
            }
            // The field-level warning icon marks an UNMITIGATED exposure only; once a token mitigates
            // it (blue), hide the warning decoration so it does not contradict the advisory banner.
            if (newState == EXPOSURE_AMBER) {
                bindExposureDecoration.show();
            } else {
                bindExposureDecoration.hide();
            }
        }
    }

    private void updateTlsFieldsEnabled() {
        boolean enabled = tlsEnabledEditor.getBooleanValue();
        keystorePathEditor.setEnabled(enabled, fieldParent);
        setControlEnabled(keystorePasswordText, enabled);
        if (generateButton != null && !generateButton.isDisposed()) {
            generateButton.setEnabled(enabled);
        }
    }

    /**
     * Enables/disables the token controls off the auth checkbox (mirrors
     * {@link #updateTlsFieldsEnabled()}). Copy is additionally gated on a token actually existing.
     */
    private void updateAuthFieldsEnabled() {
        if (authEnabledEditor == null) {
            return;
        }
        boolean enabled = authEnabledEditor.getBooleanValue();
        setControlEnabled(tokenText, enabled);
        setControlEnabled(regenerateButton, enabled);
        setControlEnabled(copyButton, enabled && currentToken != null);
    }

    /** True when the exposure is mitigated by an enabled-and-set token (drives amber→blue, Task 6). */
    private boolean isTokenMitigated() {
        return authEnabledEditor != null
                && authEnabledEditor.getBooleanValue()
                && currentTokenOrNull() != null;
    }

    /**
     * Reads the current token from secure storage, caching it and updating the read-only display
     * (the actual token when one exists, the {@value #TOKEN_PLACEHOLDER} placeholder otherwise).
     */
    private void refreshTokenDisplay() {
        currentToken = currentTokenOrNull();
        if (tokenText != null && !tokenText.isDisposed()) {
            tokenText.setText(currentToken != null ? currentToken : TOKEN_PLACEHOLDER);
        }
    }

    /**
     * Reads the stored token, mapping a missing/unreadable store to {@code null} (the UI shows the
     * placeholder rather than crashing). A genuine storage failure is logged and surfaced to the
     * user only on a write/generate action, never on a passive read.
     *
     * @return the token, or null if none is set or the store is unreadable
     */
    private String currentTokenOrNull() {
        try {
            String token = BearerTokenStore.getToken();
            return (token != null && !token.isBlank()) ? token : null;
        } catch (BearerTokenStore.BearerTokenStoreException e) {
            logger.warn("Could not read bearer token from secure storage for display", e);
            return null;
        }
    }

    /** Generates and persists a token (used by the auto-generate-on-enable path), refreshing the UI. */
    private void ensureTokenGenerated() {
        try {
            BearerTokenStore.setToken(BearerTokenStore.generate());
        } catch (RuntimeException e) {
            showStorageError(e);
        }
        refreshTokenDisplay();
    }

    /**
     * Generate-or-regenerate button handler. With no token, generates one. With an existing
     * token, confirms first (regeneration is destructive — it invalidates existing clients), matching
     * the certificate-generation modal-confirm precedent.
     */
    private void generateOrRegenerateToken() {
        boolean hasToken = currentTokenOrNull() != null;
        if (hasToken) {
            boolean ok = org.eclipse.jface.dialogs.MessageDialog.openConfirm(
                    getShell(),
                    "Regenerate token?",
                    "Regenerating replaces the current bearer token. Every client still using the old "
                    + "token will be rejected (401) until you update its Authorization header.\n\n"
                    + "Continue?");
            if (!ok) {
                return;
            }
        }
        try {
            BearerTokenStore.setToken(BearerTokenStore.generate());
        } catch (RuntimeException e) {
            showStorageError(e);
            // Re-sync the display with whatever is actually in storage (the write failed, so the
            // prior token is unchanged) — keeps this path consistent with ensureTokenGenerated().
            refreshTokenDisplay();
            updateAuthFieldsEnabled();
            return;
        }
        refreshTokenDisplay();
        updateAuthFieldsEnabled();
        updateExposureWarning();
    }

    /** Copies the current token to the system clipboard. No-op when no token is set. */
    private void copyTokenToClipboard() {
        if (currentToken == null || clipboard == null) {
            return;
        }
        clipboard.setContents(new Object[]{currentToken}, new Transfer[]{TextTransfer.getInstance()});
    }

    private void showStorageError(Throwable e) {
        // Log the full exception (with cause) for diagnosis, but do NOT echo the underlying
        // exception's getMessage() into the user-visible dialog: a future/odd secure-storage layer
        // could embed the value-that-failed-to-encrypt in its message, and surfacing arbitrary
        // throwable text here would risk leaking it. The dialog stays a fixed, token-free string.
        logger.error("Bearer-token secure-storage operation failed", e);
        org.eclipse.jface.dialogs.MessageDialog.openError(
                getShell(),
                "Secure storage unavailable",
                "Could not store the bearer token. Secure storage could not be unlocked — its "
                + "OS-protected master password could not be obtained (e.g. a missing or locked entry "
                + "in the macOS Keychain or Windows Credential Store). Authentication cannot be "
                + "configured until secure storage is available. To reset secure storage, see "
                + "\"Troubleshooting: secure storage\" in the README. Full details are in the "
                + ".metadata/.log file in your Archi workspace.");
    }

    /**
     * True when {@code bind} is a valid address that makes the server reachable from other machines. The
     * exposure warning and the image-sources checkbox both use it, and it reads the server's own
     * {@link BindExposure} classification, so neither can disagree with what the server does for that bind.
     */
    static boolean isExposedValidBind(String bind) {
        return IpAddressFieldEditor.isValidAddress(bind) && BindExposure.of(bind).warnsOperator();
    }

    /**
     * Offers the image-sources checkbox only while the bind address is one the setting applies to. Greying
     * it never changes its value, so flipping the bind to loopback and back keeps the setting.
     */
    private void updateImageSourcesEnabled() {
        if (allowServerImageSourcesEditor == null || bindAddressEditor == null) {
            return;
        }
        allowServerImageSourcesEditor.setEnabled(isExposedValidBind(bindAddressEditor.getStringValue()), fieldParent);
    }

    /** Null-safe, disposed-safe enable toggle for a plain SWT control. */
    private static void setControlEnabled(Control control, boolean enabled) {
        if (control != null && !control.isDisposed()) {
            control.setEnabled(enabled);
        }
    }

    /** Produces a certificate; {@link CertificateGenerator#generate(CertificateGenerator.Keeper)} in production. */
    @FunctionalInterface
    interface CertificateSource {
        CertificateGenerator.Result generate(CertificateGenerator.Keeper keeper)
                throws IOException, InterruptedException;
    }

    /**
     * Runs {@code source} with {@code keeper}, turning an interrupt into a generation failure. The interrupt status the
     * throw cleared is set again, so the UI thread's owner still sees it.
     *
     * @throws IOException if generation fails or is interrupted (the interrupt is the cause)
     */
    static CertificateGenerator.Result generateCertificate(CertificateSource source,
            CertificateGenerator.Keeper keeper) throws IOException {
        try {
            return source.generate(keeper);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Certificate generation was interrupted", e);
        }
    }

    /**
     * Saves a new keystore's path in {@code store} and its password through {@code passwordStore}, so the
     * two always belong to one keystore: neither waits for the page's OK, and Cancel undoes neither. The
     * password goes last, because putting back a preference is surer than a second write to secure storage.
     * When either cannot be saved, the path is put back to {@code pathBefore} and the failure thrown.
     */
    static void saveKeystore(CertificateGenerator.Result result, IPreferenceStore store, String pathBefore,
            Consumer<String> passwordStore) throws IOException {
        try {
            savePath(store, result.keystorePath());
            passwordStore.accept(result.password());
        } catch (IOException | RuntimeException failure) {
            try {
                savePath(store, pathBefore);
            } catch (IOException e) {
                IOException stuck = new IOException("The new keystore could not be saved, and the previous "
                        + "keystore path could not be written back to the preferences", failure);
                stuck.addSuppressed(e);
                throw stuck;
            }
            throw failure;
        }
    }

    private static void savePath(IPreferenceStore store, String path) throws IOException {
        store.setValue(McpPlugin.PREF_KEYSTORE_PATH, path);
        if (store instanceof IPersistentPreferenceStore persistent && persistent.needsSaving()) {
            persistent.save();
        }
    }

    private void generateSelfSignedCertificate() {
        Display display = Display.getCurrent();
        String pathBefore = McpPlugin.getDefault().getKeystorePath();
        try {
            // Everything that can fail runs before the fields change: on a failure the previous keystore,
            // its path and its password are all still in place, and the page still shows them.
            CertificateGenerator.Result result = generateCertificate(CertificateGenerator::generate,
                    generated -> saveKeystore(generated, getPreferenceStore(), pathBefore,
                            KeystorePasswordStore::set));
            // The secret is in secure storage now, so a legacy plain value must not stay in cleartext.
            clearLegacyPlainKeystorePassword();
            keystorePathEditor.setStringValue(result.keystorePath());
            setKeystorePasswordField(result.password());

            org.eclipse.jface.dialogs.MessageDialog.openInformation(
                    display.getActiveShell(),
                    "Certificate Generated",
                    "Self-signed certificate generated successfully.\n\n"
                    + "Keystore: " + result.keystorePath() + "\n"
                    + "Valid for 365 days.\n\n"
                    + "Enable TLS and restart the server to use HTTPS.");

            logger.info("Self-signed certificate generated at {}", result.keystorePath());
        } catch (KeystorePasswordStore.KeystorePasswordStoreException storageEx) {
            showKeystoreStorageError(storageEx);
        } catch (Exception ex) {
            // Do NOT echo ex.getMessage() into the dialog: the message can carry values this code
            // does not control. A keytool failure folds the child process's own output into the
            // IOException, and process-launch failures can quote the offending argument or
            // environment value back at us. Neither is text this code shapes or bounds, so the
            // dialog stays a fixed, value-free string and the detail goes to the log.
            logger.error("Failed to generate self-signed certificate", ex);
            org.eclipse.jface.dialogs.MessageDialog.openError(
                    display.getActiveShell(),
                    "Certificate Generation Failed",
                    "Could not generate the self-signed certificate. Check the .metadata/.log file in "
                    + "your Archi workspace for details.");
        }
    }
}
