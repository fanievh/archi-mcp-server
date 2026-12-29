package net.vheerden.archi.mcp.ui;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.eclipse.jface.preference.PreferenceStore;
import org.eclipse.swt.SWT;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Shell;
import org.junit.Test;

import net.vheerden.archi.mcp.McpPlugin;

/**
 * Pins that a person who cancels the question keeps the setting on, also after Restore Defaults loaded a preset
 * of off: a field that still presents its default stores the default, whatever its box shows. Needs a display.
 */
public class AskBeforeSavingEditorTest {

    @Test
    public void shouldStoreOn_whenTickedAgainAfterAPresetOfOffWasLoaded() {
        PreferenceStore store = new PreferenceStore();
        store.setDefault(McpPlugin.PREF_ASK_BEFORE_SAVING, false);
        store.setValue(McpPlugin.PREF_ASK_BEFORE_SAVING, true);

        Display.getDefault().syncExec(() -> {
            Shell shell = new Shell(Display.getDefault());
            try {
                McpPreferencePage.AskBeforeSavingEditor editor =
                        new McpPreferencePage.AskBeforeSavingEditor(new Composite(shell, SWT.NONE));
                editor.setPreferenceStore(store);
                editor.load();
                assertTrue(editor.getBooleanValue());
                editor.loadDefault();
                assertFalse("fixture check: the preset is off", editor.getBooleanValue());

                editor.tick();
                editor.store();
            } finally {
                shell.dispose();
            }
        });

        assertTrue(store.getBoolean(McpPlugin.PREF_ASK_BEFORE_SAVING));
    }
}
