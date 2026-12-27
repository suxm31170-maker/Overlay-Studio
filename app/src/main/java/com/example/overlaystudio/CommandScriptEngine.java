package com.example.overlaystudio;

import org.mozilla.javascript.Context;
import org.mozilla.javascript.ContextAction;
import org.mozilla.javascript.ContextFactory;
import org.mozilla.javascript.EvaluatorException;
import org.mozilla.javascript.Function;
import org.mozilla.javascript.Script;
import org.mozilla.javascript.Scriptable;
import org.mozilla.javascript.ScriptableObject;

public final class CommandScriptEngine {
    private static final long SCRIPT_TIME_LIMIT_NANOS = 300_000_000L;
    private static final int MAX_SCRIPT_LENGTH = 30_000;
    private static final int MAX_PREVIEW_LENGTH = 1_800;

    private CommandScriptEngine() { }

    public interface Host {
        void toast(String message);
        void setText(String text);
        void setColor(String color);
        void setOpacity(double opacity);
        void addButton(String label, Runnable action);
        void clearButtons();
        void reset();
    }

    public static final class Session {
        private final Scriptable scope;
        private final OverlayApi api;
        private boolean enabled;

        private Session(Scriptable scope, OverlayApi api) {
            this.scope = scope;
            this.api = api;
        }

        public synchronized void enable() throws Exception {
            if (enabled) return;
            api.setActive(true);
            try {
                callHook("onEnable");
                enabled = true;
            } catch (Exception error) {
                api.setActive(false);
                throw error;
            }
        }

        public synchronized void disable() throws Exception {
            if (!enabled) return;
            try {
                callHook("onDisable");
            } finally {
                enabled = false;
                api.setActive(false);
            }
        }

        private void callHook(final String name) throws Exception {
            runWithContext(cx -> {
                Object value = ScriptableObject.getProperty(scope, name);
                if (value instanceof Function) {
                    ((Function) value).call(cx, scope, scope, new Object[0]);
                }
                return null;
            });
        }
    }

    public static void validate(final String code) throws Exception {
        if (code == null) {
            throw new IllegalArgumentException("The script is empty.");
        }
        if (code.length() > MAX_SCRIPT_LENGTH) {
            throw new IllegalArgumentException(
                    "The script is too long (maximum 30,000 characters).");
        }
        if (code.trim().isEmpty()) {
            throw new IllegalArgumentException("The script is empty.");
        }

        runWithContext(cx -> {
            cx.compileString(code, "OverlayStudioCommand.js", 1, null);
            return null;
        });
    }

    public static Session create(final String code, final Host host) throws Exception {
        validate(code);
        if (host == null) throw new IllegalArgumentException("A command host is required.");

        return runWithContext(cx -> {
            ScriptableObject scope = cx.initSafeStandardObjects();
            try {
                ScriptableObject.defineClass(scope, OverlayApi.class);
            } catch (ReflectiveOperationException error) {
                throw new IllegalStateException(
                        "Could not initialize the command API.", error);
            }

            Object apiObject = cx.newObject(scope, "OverlayApi");
            OverlayApi api = (OverlayApi) apiObject;
            api.setHost(host);
            ScriptableObject.putProperty(scope, "overlay", api);

            Script script = cx.compileString(code, "OverlayStudioCommand.js", 1, null);
            script.exec(cx, scope);
            return new Session(scope, api);
        });
    }

    public static String preview(String code) throws Exception {
        final StringBuilder output = new StringBuilder();
        Host previewHost = new Host() {
            @Override
            public void toast(String message) {
                appendPreview(output, "Toast: " + message);
            }

            @Override
            public void setText(String text) {
                appendPreview(output, "Toolbox text: " + text);
            }

            @Override
            public void setColor(String color) {
                appendPreview(output, "Toolbox colour: " + color);
            }

            @Override
            public void setOpacity(double opacity) {
                appendPreview(output, "Toolbox opacity: " + opacity);
            }

            @Override
            public void addButton(String label, Runnable action) {
                appendPreview(output, "Floating button: " + label);
            }

            @Override
            public void clearButtons() {
                appendPreview(output, "Custom buttons cleared");
            }

            @Override
            public void reset() {
                appendPreview(output, "Command effects reset");
            }
        };

        Session session = create(code, previewHost);
        session.enable();
        session.disable();

        if (output.length() == 0) {
            return "Test completed. No visible overlay actions were produced.";
        }
        return "Test completed in an isolated preview. Nothing was changed on your overlay.\n\n"
                + output;
    }

    private static void appendPreview(StringBuilder output, String line) {
        if (output.length() >= MAX_PREVIEW_LENGTH) return;
        if (output.length() > 0) output.append('\n');
        int remaining = MAX_PREVIEW_LENGTH - output.length();
        output.append(line.length() <= remaining
                ? line : line.substring(0, remaining));
    }

    private static void invoke(final Function function, final Scriptable scope)
            throws Exception {
        runWithContext(cx -> {
            function.call(cx, scope, scope, new Object[0]);
            return null;
        });
    }

    private static <T> T runWithContext(ContextAction<T> action) {
        final long deadlineNanos = System.nanoTime() + SCRIPT_TIME_LIMIT_NANOS;

        ContextFactory factory = new ContextFactory() {
            @Override
            protected Context makeContext() {
                Context cx = super.makeContext();
                cx.setLanguageVersion(Context.VERSION_ES6);
                cx.setOptimizationLevel(-1);
                cx.setInstructionObserverThreshold(10_000);
                cx.setClassShutter(className -> false);
                return cx;
            }

            @Override
            protected void observeInstructionCount(Context cx, int instructionCount) {
                if (System.nanoTime() - deadlineNanos > 0L) {
                    throw new EvaluatorException(
                            "Script stopped because it exceeded the 300 ms execution limit.");
                }
            }
        };

        return factory.call(action);
    }

    private static boolean isSupportedColor(String color) {
        return color != null
                && (color.matches("#[0-9a-fA-F]{6}")
                || color.matches("#[0-9a-fA-F]{8}"));
    }

    public static class OverlayApi extends ScriptableObject {
        private Host host;
        private boolean active;

        public OverlayApi() { }

        @Override
        public String getClassName() {
            return "OverlayApi";
        }

        private void setHost(Host host) {
            this.host = host;
        }

        private void setActive(boolean active) {
            this.active = active;
        }

        public void jsFunction_toast(String message) {
            if (active && host != null) host.toast(limit(message, 120));
        }

        public void jsFunction_setText(String text) {
            if (active && host != null) host.setText(limit(text, 120));
        }

        public void jsFunction_setColor(String color) {
            if (!active || host == null) return;
            String safeColor = limit(color, 24);
            if (!isSupportedColor(safeColor)) {
                throw new IllegalArgumentException(
                        "Use a hex colour such as #263F70 or #FF263F70.");
            }
            host.setColor(safeColor);
        }

        public void jsFunction_setOpacity(double opacity) {
            if (!active || host == null) return;
            double safeOpacity = Double.isNaN(opacity) || Double.isInfinite(opacity)
                    ? 1.0 : Math.max(0.15, Math.min(1.0, opacity));
            host.setOpacity(safeOpacity);
        }

        public void jsFunction_addButton(String label, Function callback) {
            if (!active || host == null || callback == null) return;
            final Scriptable scope = getParentScope();
            final String safeLabel = limit(label, 24);
            host.addButton(safeLabel, () -> {
                if (!active) return;
                try {
                    invoke(callback, scope);
                } catch (Exception error) {
                    if (active && host != null) {
                        host.toast("Button script error: " + safeMessage(error));
                    }
                }
            });
        }

        public void jsFunction_clearButtons() {
            if (active && host != null) host.clearButtons();
        }

        public void jsFunction_reset() {
            if (active && host != null) host.reset();
        }

        private static String limit(String value, int max) {
            if (value == null) return "";
            String cleaned = value.trim();
            return cleaned.length() <= max ? cleaned : cleaned.substring(0, max);
        }

        private static String safeMessage(Throwable error) {
            String message = error.getMessage();
            return message == null || message.trim().isEmpty()
                    ? "Unknown error" : limit(message, 100);
        }
    }
}
