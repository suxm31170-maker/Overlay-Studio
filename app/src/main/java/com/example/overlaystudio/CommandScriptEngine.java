package com.example.overlaystudio;

import android.os.SystemClock;

import org.mozilla.javascript.Context;
import org.mozilla.javascript.ContextAction;
import org.mozilla.javascript.ContextFactory;
import org.mozilla.javascript.EvaluatorException;
import org.mozilla.javascript.Function;
import org.mozilla.javascript.Script;
import org.mozilla.javascript.Scriptable;
import org.mozilla.javascript.ScriptableObject;

public final class CommandScriptEngine {
    private static final long SCRIPT_TIME_LIMIT_MS = 300L;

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

        private Session(Scriptable scope) {
            this.scope = scope;
        }

        public void enable() throws Exception {
            callHook("onEnable");
        }

        public void disable() throws Exception {
            callHook("onDisable");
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
        if (code == null || code.trim().isEmpty()) {
            throw new IllegalArgumentException("The script is empty.");
        }
        if (code.length() > 30000) {
            throw new IllegalArgumentException("The script is too long (maximum 30,000 characters).");
        }

        runWithContext(cx -> {
            cx.compileString(code, "OverlayStudioCommand.js", 1, null);
            return null;
        });
    }

    public static Session create(final String code, final Host host) throws Exception {
        return runWithContext(cx -> {
            ScriptableObject scope = cx.initSafeStandardObjects();
            try {
                ScriptableObject.defineClass(scope, OverlayApi.class);
            } catch (ReflectiveOperationException error) {
                throw new IllegalStateException("Could not initialize the command API.", error);
            }

            Object apiObject = cx.newObject(scope, "OverlayApi");
            OverlayApi api = (OverlayApi) apiObject;
            api.setHost(host);
            ScriptableObject.putProperty(scope, "overlay", api);

            Script script = cx.compileString(code, "OverlayStudioCommand.js", 1, null);
            script.exec(cx, scope);
            return new Session(scope);
        });
    }

    private static void invoke(final Function function, final Scriptable scope) throws Exception {
        runWithContext(cx -> {
            function.call(cx, scope, scope, new Object[0]);
            return null;
        });
    }

    private static <T> T runWithContext(ContextAction<T> action) {
        final long deadline = SystemClock.elapsedRealtime() + SCRIPT_TIME_LIMIT_MS;

        ContextFactory factory = new ContextFactory() {
            @Override
            protected Context makeContext() {
                Context cx = super.makeContext();
                cx.setLanguageVersion(Context.VERSION_ES6);
                cx.setOptimizationLevel(-1);
                cx.setInstructionObserverThreshold(10000);
                cx.setClassShutter(className -> false);
                return cx;
            }

            @Override
            protected void observeInstructionCount(Context cx, int instructionCount) {
                if (SystemClock.elapsedRealtime() > deadline) {
                    throw new EvaluatorException(
                            "Script stopped because it exceeded the 300 ms execution limit.");
                }
            }
        };

        return factory.call(action);
    }

    public static class OverlayApi extends ScriptableObject {
        private Host host;

        public OverlayApi() { }

        @Override
        public String getClassName() {
            return "OverlayApi";
        }

        private void setHost(Host host) {
            this.host = host;
        }

        public void jsFunction_toast(String message) {
            if (host != null) host.toast(limit(message, 120));
        }

        public void jsFunction_setText(String text) {
            if (host != null) host.setText(limit(text, 120));
        }

        public void jsFunction_setColor(String color) {
            if (host != null) host.setColor(limit(color, 24));
        }

        public void jsFunction_setOpacity(double opacity) {
            if (host != null) host.setOpacity(opacity);
        }

        public void jsFunction_addButton(String label, Function callback) {
            if (host == null || callback == null) return;
            final Scriptable scope = getParentScope();
            final String safeLabel = limit(label, 24);
            host.addButton(safeLabel, () -> {
                try {
                    invoke(callback, scope);
                } catch (Exception error) {
                    host.toast("Button script error: " + safeMessage(error));
                }
            });
        }

        public void jsFunction_clearButtons() {
            if (host != null) host.clearButtons();
        }

        public void jsFunction_reset() {
            if (host != null) host.reset();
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
