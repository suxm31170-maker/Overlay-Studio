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
    public static final int MAX_COMMANDS = 30;
    public static final int MAX_NAME_LENGTH = 40;
    public static final int MAX_CODE_LENGTH = 30_000;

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
            for (int i = 0; i < array.length() && commands.size() < MAX_COMMANDS; i++) {
                JSONObject item = array.optJSONObject(i);
                if (item == null) continue;

                String id = item.optString("id", "").trim();
                String name = item.optString("name", "Untitled command").trim();
                String code = item.optString("code", "");
                boolean enabled = item.optBoolean("enabled", false);

                if (id.isEmpty() || name.isEmpty()
                        || name.length() > MAX_NAME_LENGTH
                        || code.length() > MAX_CODE_LENGTH) {
                    continue;
                }

                commands.add(new Command(id, name, code, enabled));
            }
        } catch (Exception ignored) {
            // Keep the app usable if saved data is malformed.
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

    public static boolean save(Context context, Command command) {
        if (command == null) throw new IllegalArgumentException("Command is missing.");

        String name = command.name == null ? "" : command.name.trim();
        String code = command.code == null ? "" : command.code;
        if (name.isEmpty()) throw new IllegalArgumentException("Enter a command name.");
        if (name.length() > MAX_NAME_LENGTH) {
            throw new IllegalArgumentException("Command names must be 40 characters or fewer.");
        }
        if (code.trim().isEmpty()) throw new IllegalArgumentException("The script is empty.");
        if (code.length() > MAX_CODE_LENGTH) {
            throw new IllegalArgumentException("Scripts must be 30,000 characters or fewer.");
        }

        if (command.id == null || command.id.trim().isEmpty()) {
            command.id = UUID.randomUUID().toString();
        }
        command.name = name;
        command.code = code;

        List<Command> commands = getAll(context);
        boolean replaced = false;

        for (int i = 0; i < commands.size(); i++) {
            if (commands.get(i).id.equals(command.id)) {
                commands.set(i, command);
                replaced = true;
                break;
            }
        }

        if (!replaced) {
            if (commands.size() >= MAX_COMMANDS) {
                throw new IllegalStateException(
                        "You can save up to 30 commands. Delete one before adding another.");
            }
            commands.add(command);
        }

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
            return preferences(context).edit()
                    .putString(KEY_COMMANDS, array.toString())
                    .commit();
        } catch (Exception error) {
            return false;
        }
    }

    public static boolean setEnabled(Context context, String id, boolean enabled) {
        Command command = find(context, id);
        if (command == null) return false;
        command.enabled = enabled;
        return save(context, command);
    }

    public static boolean delete(Context context, String id) {
        if (id == null) return false;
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
            return preferences(context).edit()
                    .putString(KEY_COMMANDS, array.toString())
                    .commit();
        } catch (Exception error) {
            return false;
        }
    }

    public static boolean hasEnabled(Context context) {
        for (Command command : getAll(context)) {
            if (command.enabled) return true;
        }
        return false;
    }
}
