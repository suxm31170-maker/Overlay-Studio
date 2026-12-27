package com.example.overlaystudio;

import android.app.Activity;
import android.os.Bundle;
import android.text.InputType;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

public class CommandEditorActivity extends Activity {
    public static final String EXTRA_COMMAND_ID = "command_id";

    private EditText nameInput;
    private EditText codeInput;
    private String commandId;
    private CommandStore.Command existingCommand;

    private int dp(float value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        commandId = getIntent().getStringExtra(EXTRA_COMMAND_ID);
        if (commandId != null) {
            existingCommand = CommandStore.find(this, commandId);
        }

        ScrollView scroll = new ScrollView(this);
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(dp(20), dp(24), dp(20), dp(24));
        scroll.addView(layout);

        TextView title = new TextView(this);
        title.setText(existingCommand == null ? "New command" : "Edit command");
        title.setTextSize(26);
        title.setTypeface(null, Typeface.BOLD);
        layout.addView(title);

        TextView nameLabel = new TextView(this);
        nameLabel.setText("COMMAND NAME");
        nameLabel.setTextSize(12);
        nameLabel.setPadding(0, dp(22), 0, dp(6));
        layout.addView(nameLabel);

        nameInput = new EditText(this);
        nameInput.setSingleLine(true);
        nameInput.setHint("Example: Custom button");
        layout.addView(nameInput, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(52)));

        TextView codeLabel = new TextView(this);
        codeLabel.setText("JAVASCRIPT CODE");
        codeLabel.setTextSize(12);
        codeLabel.setPadding(0, dp(20), 0, dp(6));
        layout.addView(codeLabel);

        TextView help = new TextView(this);
        help.setText(
                "The code is saved on this phone. Define onEnable() for when the switch turns ON, " +
                "and onDisable() for when it turns OFF. Both functions are optional. " +
                "Scripts can only use the Overlay Studio API shown below."
        );
        help.setTextSize(14);
        layout.addView(help);

        codeInput = new EditText(this);
        codeInput.setGravity(Gravity.TOP | Gravity.START);
        codeInput.setInputType(InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        codeInput.setTypeface(Typeface.MONOSPACE);
        codeInput.setTextSize(13);
        codeInput.setMinLines(14);
        codeInput.setPadding(dp(12), dp(12), dp(12), dp(12));
        codeInput.setHorizontallyScrolling(false);
        LinearLayout.LayoutParams codeParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(340));
        codeParams.topMargin = dp(10);
        layout.addView(codeInput, codeParams);

        TextView apiHelp = new TextView(this);
        apiHelp.setText(
                "AVAILABLE COMMANDS\n" +
                "overlay.toast(\"Message\")\n" +
                "overlay.setText(\"Text shown in the toolbox\")\n" +
                "overlay.setColor(\"#263F70\")\n" +
                "overlay.setOpacity(0.8)\n" +
                "overlay.addButton(\"Button name\", function() { overlay.toast(\"Pressed!\"); })\n" +
                "overlay.clearButtons()\n" +
                "overlay.reset()"
        );
        apiHelp.setTextSize(13);
        apiHelp.setTypeface(Typeface.MONOSPACE);
        apiHelp.setPadding(0, dp(16), 0, dp(18));
        layout.addView(apiHelp);

        Button saveButton = new Button(this);
        saveButton.setText("Save command");
        layout.addView(saveButton, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(52)));

        Button cancelButton = new Button(this);
        cancelButton.setText("Cancel");
        layout.addView(cancelButton, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(48)));

        if (existingCommand != null) {
            nameInput.setText(existingCommand.name);
            codeInput.setText(existingCommand.code);
        } else {
            nameInput.setText("Command " + (CommandStore.getAll(this).size() + 1));
            codeInput.setText(defaultCode());
        }

        saveButton.setOnClickListener(v -> saveCommand());
        cancelButton.setOnClickListener(v -> finish());

        setContentView(scroll);
    }

    private String defaultCode() {
        return "function onEnable() {\n" +
                "    overlay.setText(\"My command is ON\");\n" +
                "    overlay.setColor(\"#263F70\");\n" +
                "    overlay.addButton(\"Test button\", function() {\n" +
                "        overlay.toast(\"Hello from my command!\");\n" +
                "    });\n" +
                "}\n\n" +
                "function onDisable() {\n" +
                "    overlay.reset();\n" +
                "}\n";
    }

    private void saveCommand() {
        String name = nameInput.getText().toString().trim();
        String code = codeInput.getText().toString();

        if (name.isEmpty()) {
            nameInput.setError("Enter a command name.");
            return;
        }
        if (name.length() > 40) {
            nameInput.setError("Use 40 characters or fewer.");
            return;
        }

        try {
            CommandScriptEngine.validate(code);
        } catch (Exception error) {
            Toast.makeText(this,
                    "Code error: " + (error.getMessage() == null
                            ? "Could not validate script." : error.getMessage()),
                    Toast.LENGTH_LONG).show();
            return;
        }

        String id = existingCommand == null ? null : existingCommand.id;
        boolean enabled = existingCommand != null && existingCommand.enabled;
        CommandStore.save(this, new CommandStore.Command(id, name, code, enabled));
        Toast.makeText(this, "Command saved.", Toast.LENGTH_SHORT).show();
        finish();
    }
}
