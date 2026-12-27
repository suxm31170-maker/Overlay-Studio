package com.example.overlaystudio;

import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextWatcher;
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
    private TextView characterCount;
    private String commandId;
    private CommandStore.Command existingCommand;

    private int dp(float value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }

    private GradientDrawable roundedBackground(int color, int strokeColor) {
        GradientDrawable background = new GradientDrawable();
        background.setColor(color);
        background.setCornerRadius(dp(12));
        background.setStroke(dp(1), strokeColor);
        return background;
    }

    private TextView makeLabel(String value) {
        TextView text = new TextView(this);
        text.setText(value);
        text.setTextSize(12);
        text.setTextColor(Color.rgb(75, 90, 112));
        text.setTypeface(null, Typeface.BOLD);
        return text;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        commandId = getIntent().getStringExtra(EXTRA_COMMAND_ID);
        if (commandId != null) {
            existingCommand = CommandStore.find(this, commandId);
            if (existingCommand == null) {
                Toast.makeText(this, "That command no longer exists.", Toast.LENGTH_LONG).show();
                finish();
                return;
            }
        }

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(Color.rgb(246, 248, 252));

        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(dp(20), dp(24), dp(20), dp(28));
        scroll.addView(layout);

        TextView title = new TextView(this);
        title.setText(existingCommand == null ? "New command" : "Edit command");
        title.setTextSize(27);
        title.setTextColor(Color.rgb(27, 38, 56));
        title.setTypeface(null, Typeface.BOLD);
        layout.addView(title);

        TextView subtitle = new TextView(this);
        subtitle.setText("Write a small script that controls only your Overlay Studio toolbox.");
        subtitle.setTextSize(14);
        subtitle.setTextColor(Color.rgb(85, 99, 120));
        subtitle.setPadding(0, dp(6), 0, dp(18));
        layout.addView(subtitle);

        layout.addView(makeLabel("COMMAND NAME"));
        nameInput = new EditText(this);
        nameInput.setSingleLine(true);
        nameInput.setTextSize(16);
        nameInput.setHint("Example: My game timer");
        nameInput.setFilters(new InputFilter[]{
                new InputFilter.LengthFilter(CommandStore.MAX_NAME_LENGTH)
        });
        nameInput.setPadding(dp(12), 0, dp(12), 0);
        nameInput.setBackground(roundedBackground(Color.WHITE, 0xFFD8DEE8));
        LinearLayout.LayoutParams nameParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(54));
        nameParams.topMargin = dp(8);
        nameParams.bottomMargin = dp(18);
        layout.addView(nameInput, nameParams);

        layout.addView(makeLabel("JAVASCRIPT CODE"));
        TextView help = new TextView(this);
        help.setText(
                "Use onEnable() for the ON switch and onDisable() for OFF. " +
                "Keep setup inside these functions. A script can run for at most 300 ms per action."
        );
        help.setTextSize(14);
        help.setTextColor(Color.rgb(85, 99, 120));
        help.setPadding(0, dp(6), 0, dp(8));
        layout.addView(help);

        codeInput = new EditText(this);
        codeInput.setGravity(Gravity.TOP | Gravity.START);
        codeInput.setInputType(InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
                | InputType.TYPE_TEXT_FLAG_AUTO_CORRECT);
        codeInput.setTypeface(Typeface.MONOSPACE);
        codeInput.setTextSize(13);
        codeInput.setTextColor(Color.rgb(230, 237, 247));
        codeInput.setHintTextColor(Color.rgb(160, 174, 194));
        codeInput.setMinLines(14);
        codeInput.setPadding(dp(12), dp(12), dp(12), dp(12));
        codeInput.setHorizontallyScrolling(false);
        codeInput.setFilters(new InputFilter[]{
                new InputFilter.LengthFilter(CommandStore.MAX_CODE_LENGTH)
        });
        codeInput.setBackground(roundedBackground(0xFF172235, 0xFF31415B));
        LinearLayout.LayoutParams codeParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(330));
        codeParams.topMargin = dp(8);
        layout.addView(codeInput, codeParams);

        characterCount = new TextView(this);
        characterCount.setTextSize(12);
        characterCount.setTextColor(Color.rgb(105, 119, 140));
        characterCount.setGravity(Gravity.END);
        characterCount.setPadding(0, dp(5), 0, dp(16));
        layout.addView(characterCount);

        TextView apiTitle = makeLabel("SCRIPT API");
        apiTitle.setPadding(0, dp(2), 0, dp(6));
        layout.addView(apiTitle);

        TextView apiHelp = new TextView(this);
        apiHelp.setText(
                "overlay.toast(\"Message\")\n" +
                "overlay.setText(\"Text in the toolbox\")\n" +
                "overlay.setColor(\"#263F70\")\n" +
                "overlay.setOpacity(0.8)  // 0.15 to 1.0\n" +
                "overlay.addButton(\"Button\", function() { overlay.toast(\"Pressed\"); })\n" +
                "overlay.clearButtons()\n" +
                "overlay.reset()\n\n" +
                "Limits: 30 saved commands, 30,000 characters per script, " +
                "8 custom buttons per command and 16 visible custom buttons total. " +
                "Scripts cannot access Android, files, the network or other apps."
        );
        apiHelp.setTextSize(12);
        apiHelp.setTextColor(Color.rgb(70, 84, 105));
        apiHelp.setPadding(dp(12), dp(12), dp(12), dp(12));
        apiHelp.setBackground(roundedBackground(Color.WHITE, 0xFFD8DEE8));
        layout.addView(apiHelp);

        Button testButton = new Button(this);
        testButton.setText("Test code");
        LinearLayout.LayoutParams testParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(50));
        testParams.topMargin = dp(18);
        layout.addView(testButton, testParams);

        Button saveButton = new Button(this);
        saveButton.setText("Save command");
        layout.addView(saveButton, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(50)));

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

        codeInput.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) { }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                updateCharacterCount();
            }

            @Override
            public void afterTextChanged(Editable s) { }
        });
        updateCharacterCount();

        testButton.setOnClickListener(v -> testCode());
        saveButton.setOnClickListener(v -> saveCommand());
        cancelButton.setOnClickListener(v -> finish());

        setContentView(scroll);
    }

    private void updateCharacterCount() {
        if (characterCount == null || codeInput == null) return;
        int count = codeInput.getText().length();
        characterCount.setText(count + " / " + CommandStore.MAX_CODE_LENGTH + " characters");
        characterCount.setTextColor(count >= CommandStore.MAX_CODE_LENGTH
                ? Color.rgb(190, 55, 55) : Color.rgb(105, 119, 140));
    }

    private String defaultCode() {
        return "function onEnable() {\n" +
                "    overlay.setText(\"My command is ON\");\n" +
                "    overlay.setColor(\"#263F70\");\n" +
                "    overlay.setOpacity(0.9);\n" +
                "    overlay.addButton(\"Say hello\", function() {\n" +
                "        overlay.toast(\"Hello from Overlay Studio!\");\n" +
                "    });\n" +
                "}\n\n" +
                "function onDisable() {\n" +
                "    overlay.reset();\n" +
                "}\n";
    }

    private void testCode() {
        String code = codeInput.getText().toString();
        try {
            CommandScriptEngine.validate(code);
            String result = CommandScriptEngine.preview(code);
            new AlertDialog.Builder(this)
                    .setTitle("Command test")
                    .setMessage(result)
                    .setPositiveButton("Close", null)
                    .show();
        } catch (Exception error) {
            showError("Test failed", error);
        }
    }

    private void saveCommand() {
        String name = nameInput.getText().toString().trim();
        String code = codeInput.getText().toString();

        if (name.isEmpty()) {
            nameInput.setError("Enter a command name.");
            return;
        }

        try {
            CommandScriptEngine.validate(code);
            String id = existingCommand == null ? null : existingCommand.id;
            boolean enabled = existingCommand != null && existingCommand.enabled;
            boolean saved = CommandStore.save(
                    this, new CommandStore.Command(id, name, code, enabled));
            if (!saved) {
                throw new IllegalStateException("Android could not save the command on this phone.");
            }
            Toast.makeText(this, "Command saved.", Toast.LENGTH_SHORT).show();
            finish();
        } catch (Exception error) {
            showError("Could not save command", error);
        }
    }

    private void showError(String title, Throwable error) {
        String message = error.getMessage();
        if (message == null || message.trim().isEmpty()) {
            message = "An unexpected error occurred.";
        }
        new AlertDialog.Builder(this)
                .setTitle(title)
                .setMessage(message)
                .setPositiveButton("Close", null)
                .show();
    }
}
