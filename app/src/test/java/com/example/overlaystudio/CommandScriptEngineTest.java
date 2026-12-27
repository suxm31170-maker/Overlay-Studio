package com.example.overlaystudio;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

public class CommandScriptEngineTest {
    private static final class RecordingHost implements CommandScriptEngine.Host {
        final List<String> messages = new ArrayList<>();
        final List<Runnable> buttons = new ArrayList<>();
        final List<String> buttonLabels = new ArrayList<>();

        @Override
        public void toast(String message) {
            messages.add(message);
        }

        @Override
        public void setText(String text) {
            messages.add("text:" + text);
        }

        @Override
        public void setColor(String color) {
            messages.add("color:" + color);
        }

        @Override
        public void setOpacity(double opacity) {
            messages.add("opacity:" + opacity);
        }

        @Override
        public void addButton(String label, Runnable action) {
            buttonLabels.add(label);
            buttons.add(action);
        }

        @Override
        public void clearButtons() {
            buttons.clear();
            buttonLabels.clear();
        }

        @Override
        public void reset() {
            messages.add("reset");
            clearButtons();
        }
    }

    @Test
    public void validateAcceptsNormalCommand() throws Exception {
        CommandScriptEngine.validate(
                "function onEnable() { overlay.setText('Enabled'); }");
    }

    @Test
    public void validateRejectsEmptyScript() {
        try {
            CommandScriptEngine.validate("   ");
            fail("An empty script should be rejected.");
        } catch (Exception expected) {
            assertTrue(expected.getMessage().contains("empty"));
        }
    }

    @Test
    public void validateRejectsScriptOverSizeLimit() {
        StringBuilder code = new StringBuilder();
        for (int i = 0; i < 30_001; i++) code.append(' ');
        try {
            CommandScriptEngine.validate(code.toString());
            fail("An oversized script should be rejected.");
        } catch (Exception expected) {
            assertTrue(expected.getMessage().contains("30,000"));
        }
    }

    @Test
    public void enableAndDisableHooksRunOnlyOnce() throws Exception {
        RecordingHost host = new RecordingHost();
        CommandScriptEngine.Session session = CommandScriptEngine.create(
                "function onEnable() { overlay.toast('enabled'); }" +
                "function onDisable() { overlay.toast('disabled'); }",
                host);

        session.enable();
        session.enable();
        session.disable();
        session.disable();

        assertEquals(2, host.messages.size());
        assertEquals("enabled", host.messages.get(0));
        assertEquals("disabled", host.messages.get(1));
    }

    @Test
    public void customButtonCanUseItsScriptsSavedState() throws Exception {
        RecordingHost host = new RecordingHost();
        CommandScriptEngine.Session session = CommandScriptEngine.create(
                "var clicks = 0;" +
                "function onEnable() {" +
                " overlay.addButton('Add', function() {" +
                "  clicks++;" +
                "  overlay.toast('Count ' + clicks);" +
                " });" +
                "}",
                host);

        session.enable();
        assertEquals(1, host.buttons.size());
        assertEquals("Add", host.buttonLabels.get(0));

        host.buttons.get(0).run();
        assertEquals("Count 1", host.messages.get(0));
    }

    @Test
    public void oldButtonCallbacksStopWorkingAfterCommandIsDisabled() throws Exception {
        RecordingHost host = new RecordingHost();
        CommandScriptEngine.Session session = CommandScriptEngine.create(
                "var clicks = 0;" +
                "function onEnable() {" +
                " overlay.addButton('Add', function() {" +
                "  clicks++;" +
                "  overlay.toast('Count ' + clicks);" +
                " });" +
                "}",
                host);

        session.enable();
        Runnable oldButton = host.buttons.get(0);
        oldButton.run();
        session.disable();
        oldButton.run();

        assertEquals(1, host.messages.size());
        assertEquals("Count 1", host.messages.get(0));
    }

    @Test
    public void javaPackagesAreNotExposedToScripts() throws Exception {
        RecordingHost host = new RecordingHost();
        CommandScriptEngine.Session session = CommandScriptEngine.create(
                "function onEnable() {" +
                " overlay.toast(typeof Packages + ':' + typeof Java);" +
                "}",
                host);

        session.enable();
        assertEquals("undefined:undefined", host.messages.get(0));
    }

    @Test
    public void previewRunsInAnIsolatedHost() throws Exception {
        String result = CommandScriptEngine.preview(
                "function onEnable() {" +
                " overlay.setText('Preview only');" +
                " overlay.addButton('Demo', function() {});" +
                "}");
        assertTrue(result.contains("isolated preview"));
        assertTrue(result.contains("Preview only"));
        assertTrue(result.contains("Demo"));
        assertFalse(result.contains("Exception"));
    }

    @Test
    public void infiniteLoopIsStoppedByExecutionLimit() throws Exception {
        CommandScriptEngine.Session session = CommandScriptEngine.create(
                "function onEnable() { while (true) { } }",
                new RecordingHost());

        try {
            session.enable();
            fail("An infinite loop should be stopped.");
        } catch (Exception expected) {
            assertTrue(expected.getMessage().contains("300 ms"));
        }
    }
    @Test
    public void opacityIsClampedToSafeRange() throws Exception {
        RecordingHost host = new RecordingHost();
        CommandScriptEngine.Session session = CommandScriptEngine.create(
                "function onEnable() {" +
                " overlay.setOpacity(10);" +
                " overlay.setOpacity(-5);" +
                "}",
                host);

        session.enable();
        assertEquals("opacity:1.0", host.messages.get(0));
        assertEquals("opacity:0.15", host.messages.get(1));
    }

    @Test
    public void invalidColourIsRejectedBeforeItCanAffectTheOverlay() throws Exception {
        RecordingHost host = new RecordingHost();
        CommandScriptEngine.Session session = CommandScriptEngine.create(
                "function onEnable() { overlay.setColor('not-a-colour'); }",
                host);

        try {
            session.enable();
            fail("Invalid colours should be rejected.");
        } catch (Exception expected) {
            assertTrue(expected.getMessage().contains("hex colour"));
        }
        assertTrue(host.messages.isEmpty());
    }

    @Test
    public void failedEnableDisablesCallbacksAlreadyCreatedByThatCommand() throws Exception {
        RecordingHost host = new RecordingHost();
        CommandScriptEngine.Session session = CommandScriptEngine.create(
                "function onEnable() {" +
                " overlay.addButton('Do thing', function() { overlay.toast('ran'); });" +
                " throw new Error('activation failed');" +
                "}",
                host);

        try {
            session.enable();
            fail("An enable hook that throws should fail.");
        } catch (Exception expected) {
            assertTrue(expected.getMessage().contains("activation failed"));
        }

        assertEquals(1, host.buttons.size());
        host.buttons.get(0).run();
        assertTrue(host.messages.isEmpty());
    }

    @Test
    public void failedDisableStillDeactivatesOldButtonCallbacks() throws Exception {
        RecordingHost host = new RecordingHost();
        CommandScriptEngine.Session session = CommandScriptEngine.create(
                "function onEnable() {" +
                " overlay.addButton('Do thing', function() { overlay.toast('ran'); });" +
                "}" +
                "function onDisable() { throw new Error('cleanup failed'); }",
                host);

        session.enable();
        Runnable oldButton = host.buttons.get(0);
        try {
            session.disable();
            fail("A throwing disable hook should report its error.");
        } catch (Exception expected) {
            assertTrue(expected.getMessage().contains("cleanup failed"));
        }

        oldButton.run();
        assertTrue(host.messages.isEmpty());
    }

}
