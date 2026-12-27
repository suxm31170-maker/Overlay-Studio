package com.example.overlaystudio;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public final class CommandStore {
    private static final String PREFS_NAME = "overlay_studio_commands";
    private static final String KEY_COMMANDS = "commands";

    private CommandStore() { }

    public static final class Command {
        public String id;
        public String name;
        public String code;
        public boolean enabled;

        public Command(String id, String name, String code, boolean enabled) {
            this.id = id;
            this.name = name;
            this.code = code;
            this.enabled = enabled;
        }
    }

    private static SharedPreferences preferences(Context context) {
        return context.getApplicationContext().getSharedPreferences(
                PREFS_NAME, Context.MODE_PRIVATE);
    }

    public static List<Command> getAll(Context context) {
        List<Command> commands = new ArrayList<>();
        String saved = preferences(context).getString(KEY_COMMANDS, "[]");

        try {
            JSONArray array = new JSONArray(saved);
            for (int i = 0; i < array.length(); i++) {
                JSONObject item = array.optJSONObject(i);
                if (item == null) continue;

                String id = item.optString("id", "");
                String name = item.optString("name", "Untitled command");
                String code = item.optString("code", "");
                boolean enabled = item.optBoolean("enabled", false);

                if (!id.isEmpty()) {
                    commands.add(new Command(id, name, code, enabled));
                }
            }
        } catch (Exception ignored) {
            // A damaged preferences value should not prevent the app from opening.
        }

        return commands;
    }

    public static Command find(Context context, String id) {
        if (id == null) return null;
        for (Command command : getAll(context)) {
            if (id.equals(command.id)) return command;
        }
        return null;
    }

    public static void save(Context context, Command command) {
        if (command == null) return;
        if (command.id == null || command.id.trim().isEmpty()) {
            command.id = UUID.randomUUID().toString();
        }

        List<Command> commands = getAll(context);
        boolean replaced = false;

        for (int i = 0; i < commands.size(); i++) {
            if (commands.get(i).id.equals(command.id)) {
                commands.set(i, command);
                replaced = true;
                break;
            }
        }

        if (!replaced) commands.add(command);

        JSONArray array = new JSONArray();
        try {
            for (Command item : commands) {
                JSONObject object = new JSONObject();
                object.put("id", item.id);
                object.put("name", item.name);
                object.put("code", item.code);
                object.put("enabled", item.enabled);
                array.put(object);
            }
            preferences(context).edit().putString(KEY_COMMANDS, array.toString()).apply();
        } catch (Exception ignored) {
            // Values are simple strings and booleans; this is only a final safety guard.
        }
    }

    public static void setEnabled(Context context, String id, boolean enabled) {
        Command command = find(context, id);
        if (command != null) {
            command.enabled = enabled;
            save(context, command);
        }
    }

    public static void delete(Context context, String id) {
        if (id == null) return;
        List<Command> commands = getAll(context);
        JSONArray array = new JSONArray();

        try {
            for (Command command : commands) {
                if (id.equals(command.id)) continue;
                JSONObject object = new JSONObject();
                object.put("id", command.id);
                object.put("name", command.name);
                object.put("code", command.code);
                object.put("enabled", command.enabled);
                array.put(object);
            }
            preferences(context).edit().putString(KEY_COMMANDS, array.toString()).apply();
        } catch (Exception ignored) {
            // Keep the app usable if local data cannot be rewritten.
        }
    }

    public static boolean hasEnabled(Context context) {
        for (Command command : getAll(context)) {
            if (command.enabled) return true;
        }
        return false;
    }
}
