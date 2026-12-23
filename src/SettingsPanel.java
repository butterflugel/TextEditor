import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CompoundButton;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;

import java.util.Locale;

public final class SettingsPanel extends ScrollView {

    public interface Listener {
        void onSettingsChanged(AppSettings settings);

        void onExportSettings();

        void onImportSettings();

        void onResetSettings();
    }

    private interface ToggleCallback {
        void onToggle(boolean checked);
    }

    private interface StepperCallback {
        String onStep(int direction);
    }

    private interface ClickCallback {
        void onClick();
    }

    private final ThemeManager themeManager;
    private final Listener listener;
    private final LinearLayout content;
    private boolean rebuilding;

    public SettingsPanel(Context context, ThemeManager themeManager, Listener listener) {
        super(context);
        this.themeManager = themeManager;
        this.listener = listener;
        setFillViewport(true);
        content = new LinearLayout(context);
        content.setOrientation(LinearLayout.VERTICAL);
        int padding = dp(16);
        content.setPadding(padding, padding, padding, dp(32));
        addView(content, new LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        rebuild();
    }

    public void rebuild() {
        if (rebuilding) {
            return;
        }
        rebuilding = true;
        try {
            content.removeAllViews();
            AppTheme theme = themeManager.theme();
            setBackgroundColor(theme.background);
            buildHeader();
            buildAppearance();
            buildEditor();
            buildFiles();
            buildPreviewAndSearch();
            buildBehaviour();
            buildStorage();
        } finally {
            rebuilding = false;
        }
    }

    private AppSettings settings() {
        return themeManager.settings();
    }

    private AppTheme theme() {
        return themeManager.theme();
    }

    private void changed() {
        themeManager.settingsChanged();
        if (listener != null) {
            listener.onSettingsChanged(settings());
        }
    }

    private void buildHeader() {
        TextView title = text("Settings", 24, theme().text, true);
        content.addView(title);
        String subtitle = theme().label
                + (settings().followSystemTheme ? " · following system" : "");
        TextView subtitleView = text(subtitle, 13, theme().muted, false);
        subtitleView.setPadding(0, dp(2), 0, dp(18));
        content.addView(subtitleView);
    }

    private void buildAppearance() {
        section("Appearance");
        HorizontalScrollView scroller = new HorizontalScrollView(getContext());
        scroller.setHorizontalScrollBarEnabled(false);
        LinearLayout row = new LinearLayout(getContext());
        row.setOrientation(LinearLayout.HORIZONTAL);
        for (AppTheme candidate : AppTheme.all()) {
            row.addView(themeCard(candidate));
        }
        scroller.addView(row);
        LinearLayout.LayoutParams scrollerParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        scrollerParams.bottomMargin = dp(12);
        content.addView(scroller, scrollerParams);

        LinearLayout card = card();
        toggleRow(card, "Follow system theme",
                "Use " + AppTheme.byId(settings().lightThemeId).label
                        + " in light mode and "
                        + AppTheme.byId(settings().darkThemeId).label + " in dark mode",
                settings().followSystemTheme, new ToggleCallback() {
                    @Override
                    public void onToggle(boolean checked) {
                        themeManager.setFollowSystemTheme(checked);
                        if (listener != null) {
                            listener.onSettingsChanged(settings());
                        }
                        rebuild();
                    }
                });
        divider(card);
        choiceRow(card, "Font family", settings().fontFamily.label,
                new ClickCallback() {
                    @Override
                    public void onClick() {
                        chooseFontFamily();
                    }
                });
        divider(card);
        stepperRow(card, "Line height",
                formatMultiplier(settings().lineHeightMultiplier),
                new StepperCallback() {
                    @Override
                    public String onStep(int direction) {
                        settings().lineHeightMultiplier += direction * 0.05f;
                        settings().normalize();
                        changed();
                        return formatMultiplier(settings().lineHeightMultiplier);
                    }
                });
        content.addView(card);
    }

    private View themeCard(final AppTheme candidate) {
        boolean selected = candidate.id.equals(theme().id);
        LinearLayout card = new LinearLayout(getContext());
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(10), dp(10), dp(10), dp(10));
        GradientDrawable background = themeManager.roundedBackground(
                candidate.surface, selected ? candidate.accent : candidate.border, 14f);
        if (selected) {
            background.setStroke(dp(2), candidate.accent);
        }
        card.setBackground(background);
        card.setClickable(true);
        card.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View view) {
                themeManager.setThemeId(candidate.id);
                if (listener != null) {
                    listener.onSettingsChanged(settings());
                }
                rebuild();
            }
        });

        TextView sample = new TextView(getContext());
        sample.setText("Aa");
        sample.setTextSize(22);
        sample.setTextColor(candidate.text);
        sample.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        sample.setGravity(Gravity.CENTER);
        sample.setBackground(themeManager.roundedBackground(
                candidate.editorBackground, candidate.border, 10f));
        card.addView(sample, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(52)));

        View accentBar = new View(getContext());
        accentBar.setBackgroundColor(candidate.accent);
        LinearLayout.LayoutParams barParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(4));
        barParams.topMargin = dp(8);
        card.addView(accentBar, barParams);

        TextView label = new TextView(getContext());
        label.setText(candidate.label + (selected ? " ✓" : ""));
        label.setTextSize(13);
        label.setTextColor(candidate.text);
        label.setGravity(Gravity.CENTER);
        label.setPadding(0, dp(7), 0, 0);
        card.addView(label);

        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                dp(104), ViewGroup.LayoutParams.WRAP_CONTENT);
        params.rightMargin = dp(10);
        card.setLayoutParams(params);
        return card;
    }

    private void buildEditor() {
        section("Editor");
        LinearLayout card = card();
        stepperRow(card, "Font size",
                Math.round(settings().editor.fontSizeSp) + " sp",
                new StepperCallback() {
                    @Override
                    public String onStep(int direction) {
                        settings().editor.fontSizeSp = EditorSettings.clampFontSize(
                                settings().editor.fontSizeSp + direction);
                        changed();
                        return Math.round(settings().editor.fontSizeSp) + " sp";
                    }
                });
        divider(card);
        stepperRow(card, "Tab width", String.valueOf(settings().editor.tabWidth),
                new StepperCallback() {
                    @Override
                    public String onStep(int direction) {
                        settings().editor.tabWidth = EditorSettings.clampTabWidth(
                                settings().editor.tabWidth + direction);
                        changed();
                        return String.valueOf(settings().editor.tabWidth);
                    }
                });
        divider(card);
        toggleRow(card, "Use tabs", "Insert a tab character instead of spaces",
                settings().editor.useTabs, new ToggleCallback() {
                    @Override
                    public void onToggle(boolean checked) {
                        settings().editor.useTabs = checked;
                        changed();
                    }
                });
        divider(card);
        toggleRow(card, "Wrap text", "Wrap long lines to the screen width",
                settings().editor.wrapText, new ToggleCallback() {
                    @Override
                    public void onToggle(boolean checked) {
                        settings().editor.wrapText = checked;
                        changed();
                    }
                });
        divider(card);
        toggleRow(card, "Line numbers", "Show the gutter",
                settings().editor.showLineNumbers, new ToggleCallback() {
                    @Override
                    public void onToggle(boolean checked) {
                        settings().editor.showLineNumbers = checked;
                        changed();
                    }
                });
        divider(card);
        toggleRow(card, "Highlight current line", "",
                settings().editor.highlightCurrentLine, new ToggleCallback() {
                    @Override
                    public void onToggle(boolean checked) {
                        settings().editor.highlightCurrentLine = checked;
                        changed();
                    }
                });
        divider(card);
        toggleRow(card, "Auto indent", "Keep indentation on new lines",
                settings().editor.autoIndent, new ToggleCallback() {
                    @Override
                    public void onToggle(boolean checked) {
                        settings().editor.autoIndent = checked;
                        changed();
                    }
                });
        divider(card);
        toggleRow(card, "Auto close pairs", "Brackets and quotes",
                settings().editor.autoClosePairs, new ToggleCallback() {
                    @Override
                    public void onToggle(boolean checked) {
                        settings().editor.autoClosePairs = checked;
                        changed();
                    }
                });
        divider(card);
        toggleRow(card, "Auto close angle brackets", "For HTML and XML tags",
                settings().editor.autoCloseAngleBrackets, new ToggleCallback() {
                    @Override
                    public void onToggle(boolean checked) {
                        settings().editor.autoCloseAngleBrackets = checked;
                        changed();
                    }
                });
        divider(card);
        toggleRow(card, "Indent after colon", "For Python and YAML blocks",
                settings().editor.indentAfterColon, new ToggleCallback() {
                    @Override
                    public void onToggle(boolean checked) {
                        settings().editor.indentAfterColon = checked;
                        changed();
                    }
                });
        content.addView(card);
    }

    private void buildFiles() {
        section("Files and session");
        LinearLayout card = card();
        toggleRow(card, "Restore session", "Reopen tabs on launch",
                settings().restoreSession, new ToggleCallback() {
                    @Override
                    public void onToggle(boolean checked) {
                        settings().restoreSession = checked;
                        changed();
                    }
                });
        divider(card);
        toggleRow(card, "Autosave session",
                "Keep tab state and unsaved text in the app folder",
                settings().autosaveSession, new ToggleCallback() {
                    @Override
                    public void onToggle(boolean checked) {
                        settings().autosaveSession = checked;
                        changed();
                    }
                });
        divider(card);
        stepperRow(card, "Autosave interval",
                settings().autosaveIntervalSeconds + " s",
                new StepperCallback() {
                    @Override
                    public String onStep(int direction) {
                        int[] steps = {5, 10, 15, 30, 60, 120, 300};
                        int index = 0;
                        for (int i = 0; i < steps.length; i++) {
                            if (steps[i] <= settings().autosaveIntervalSeconds) {
                                index = i;
                            }
                        }
                        index = Math.max(0, Math.min(steps.length - 1, index + direction));
                        settings().autosaveIntervalSeconds = steps[index];
                        changed();
                        return settings().autosaveIntervalSeconds + " s";
                    }
                });
        divider(card);
        toggleRow(card, "Confirm closing dirty tabs", "",
                settings().confirmCloseDirty, new ToggleCallback() {
                    @Override
                    public void onToggle(boolean checked) {
                        settings().confirmCloseDirty = checked;
                        changed();
                    }
                });
        divider(card);
        choiceRow(card, "New file type",
                DocKind.fromId(settings().defaultKindId).label(),
                new ClickCallback() {
                    @Override
                    public void onClick() {
                        chooseDefaultKind();
                    }
                });
        divider(card);
        choiceRow(card, "Default encoding", settings().defaultCharset,
                new ClickCallback() {
                    @Override
                    public void onClick() {
                        chooseCharset();
                    }
                });
        divider(card);
        choiceRow(card, "Default line ending",
                lineEndingLabel(settings().defaultLineEnding),
                new ClickCallback() {
                    @Override
                    public void onClick() {
                        chooseLineEnding();
                    }
                });
        divider(card);
        toggleRow(card, "Write BOM by default", "Byte order mark for new files",
                settings().defaultBom, new ToggleCallback() {
                    @Override
                    public void onToggle(boolean checked) {
                        settings().defaultBom = checked;
                        changed();
                    }
                });
        content.addView(card);
    }

    private void buildPreviewAndSearch() {
        section("Preview and search");
        LinearLayout card = card();
        toggleRow(card, "Preview follows editor theme", "",
                settings().previewFollowEditorTheme, new ToggleCallback() {
                    @Override
                    public void onToggle(boolean checked) {
                        settings().previewFollowEditorTheme = checked;
                        changed();
                    }
                });
        divider(card);
        toggleRow(card, "Preview debug by default",
                "Show asset and console panel when preview opens",
                settings().previewDebugDefault, new ToggleCallback() {
                    @Override
                    public void onToggle(boolean checked) {
                        settings().previewDebugDefault = checked;
                        changed();
                    }
                });
        divider(card);
        toggleRow(card, "Search: match case", "Default for new searches",
                settings().searchCaseSensitive, new ToggleCallback() {
                    @Override
                    public void onToggle(boolean checked) {
                        settings().searchCaseSensitive = checked;
                        changed();
                    }
                });
        divider(card);
        toggleRow(card, "Search: whole word", "",
                settings().searchWholeWord, new ToggleCallback() {
                    @Override
                    public void onToggle(boolean checked) {
                        settings().searchWholeWord = checked;
                        changed();
                    }
                });
        divider(card);
        toggleRow(card, "Search: regex", "",
                settings().searchRegex, new ToggleCallback() {
                    @Override
                    public void onToggle(boolean checked) {
                        settings().searchRegex = checked;
                        changed();
                    }
                });
        content.addView(card);
    }

    private void buildBehaviour() {
        section("Behaviour");
        LinearLayout card = card();
        toggleRow(card, "Keep screen on", "While the editor is open",
                settings().keepScreenOn, new ToggleCallback() {
                    @Override
                    public void onToggle(boolean checked) {
                        settings().keepScreenOn = checked;
                        changed();
                    }
                });
        divider(card);
        toggleRow(card, "Haptic feedback", "",
                settings().hapticFeedback, new ToggleCallback() {
                    @Override
                    public void onToggle(boolean checked) {
                        settings().hapticFeedback = checked;
                        changed();
                    }
                });
        divider(card);
        toggleRow(card, "Animations", "",
                settings().animations, new ToggleCallback() {
                    @Override
                    public void onToggle(boolean checked) {
                        settings().animations = checked;
                        changed();
                    }
                });
        content.addView(card);
    }

    private void buildStorage() {
        section("Storage");
        LinearLayout card = card();
        String path = themeManager.store().file().getAbsolutePath();
        infoRow(card, "Settings file", path);
        String loadError = themeManager.store().lastLoadError();
        if (!loadError.isEmpty()) {
            divider(card);
            infoRow(card, "Last load", loadError);
        }
        divider(card);
        buttonRow(card, "Export settings", "Save a JSON copy where you choose",
                "Export", new ClickCallback() {
                    @Override
                    public void onClick() {
                        if (listener != null) {
                            listener.onExportSettings();
                        }
                    }
                });
        divider(card);
        buttonRow(card, "Import settings", "Replace settings from a JSON file",
                "Import", new ClickCallback() {
                    @Override
                    public void onClick() {
                        if (listener != null) {
                            listener.onImportSettings();
                        }
                    }
                });
        divider(card);
        int historyCount = themeManager.store().searchHistory().size();
        buttonRow(card, "Search history", historyCount + " saved searches",
                "Clear", new ClickCallback() {
                    @Override
                    public void onClick() {
                        themeManager.store().clearSearchHistory();
                        rebuild();
                    }
                });
        divider(card);
        buttonRow(card, "Reset settings", "Defaults, grants and history cleared",
                "Reset", new ClickCallback() {
                    @Override
                    public void onClick() {
                        confirmReset();
                    }
                });
        content.addView(card);
    }

    private void confirmReset() {
        new AlertDialog.Builder(getContext())
                .setTitle("Reset settings?")
                .setMessage("Theme, editor settings, preview folder grants "
                        + "and search history will be cleared. Your files "
                        + "and open tabs are not touched.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Reset", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        themeManager.store().resetAll();
                        themeManager.settingsChanged();
                        if (listener != null) {
                            listener.onResetSettings();
                            listener.onSettingsChanged(settings());
                        }
                        rebuild();
                    }
                })
                .show();
    }

    private void chooseFontFamily() {
        final AppSettings.FontFamily[] families = AppSettings.FontFamily.values();
        String[] labels = new String[families.length];
        int checked = 0;
        for (int i = 0; i < families.length; i++) {
            labels[i] = families[i].label;
            if (families[i] == settings().fontFamily) {
                checked = i;
            }
        }
        new AlertDialog.Builder(getContext())
                .setTitle("Font family")
                .setSingleChoiceItems(labels, checked,
                        new DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(DialogInterface dialog, int which) {
                                settings().fontFamily = families[which];
                                changed();
                                dialog.dismiss();
                                rebuild();
                            }
                        })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void chooseDefaultKind() {
        final DocKind[] kinds = {
                DocKind.TEXT, DocKind.MARKDOWN, DocKind.HTML, DocKind.CSS,
                DocKind.JAVASCRIPT, DocKind.JSON, DocKind.PYTHON, DocKind.JAVA
        };
        String[] labels = new String[kinds.length];
        int checked = 0;
        for (int i = 0; i < kinds.length; i++) {
            labels[i] = kinds[i].label();
            if (kinds[i].id().equals(settings().defaultKindId)) {
                checked = i;
            }
        }
        new AlertDialog.Builder(getContext())
                .setTitle("New file type")
                .setSingleChoiceItems(labels, checked,
                        new DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(DialogInterface dialog, int which) {
                                settings().defaultKindId = kinds[which].id();
                                changed();
                                dialog.dismiss();
                                rebuild();
                            }
                        })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void chooseCharset() {
        final String[] charsets = {
                "UTF-8", "UTF-16LE", "UTF-16BE", "ISO-8859-1", "windows-1252"
        };
        int checked = 0;
        for (int i = 0; i < charsets.length; i++) {
            if (charsets[i].equalsIgnoreCase(settings().defaultCharset)) {
                checked = i;
            }
        }
        new AlertDialog.Builder(getContext())
                .setTitle("Default encoding")
                .setSingleChoiceItems(charsets, checked,
                        new DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(DialogInterface dialog, int which) {
                                settings().defaultCharset = charsets[which];
                                changed();
                                dialog.dismiss();
                                rebuild();
                            }
                        })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void chooseLineEnding() {
        final TextCodec.LineEnding[] endings = TextCodec.LineEnding.values();
        String[] labels = new String[endings.length];
        int checked = 0;
        for (int i = 0; i < endings.length; i++) {
            labels[i] = lineEndingLabel(endings[i].name());
            if (endings[i].name().equals(settings().defaultLineEnding)) {
                checked = i;
            }
        }
        new AlertDialog.Builder(getContext())
                .setTitle("Default line ending")
                .setSingleChoiceItems(labels, checked,
                        new DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(DialogInterface dialog, int which) {
                                settings().defaultLineEnding = endings[which].name();
                                changed();
                                dialog.dismiss();
                                rebuild();
                            }
                        })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private static String lineEndingLabel(String name) {
        TextCodec.LineEnding ending = TextCodec.LineEnding.fromName(name);
        switch (ending) {
            case CRLF:
                return "CRLF (Windows)";
            case CR:
                return "CR (old Mac)";
            case LF:
            default:
                return "LF (Unix)";
        }
    }

    private void section(String title) {
        TextView label = text(title.toUpperCase(Locale.US), 12, theme().muted, true);
        label.setPadding(dp(4), dp(6), dp(4), dp(8));
        content.addView(label);
    }

    private LinearLayout card() {
        LinearLayout card = new LinearLayout(getContext());
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(themeManager.cardBackground(false));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        params.bottomMargin = dp(18);
        card.setLayoutParams(params);
        return card;
    }

    private void divider(LinearLayout parent) {
        View divider = new View(getContext());
        divider.setBackgroundColor(theme().divider);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(1)));
        params.leftMargin = dp(14);
        parent.addView(divider, params);
    }

    private LinearLayout row(LinearLayout parent) {
        LinearLayout row = new LinearLayout(getContext());
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(14), dp(11), dp(14), dp(11));
        parent.addView(row);
        return row;
    }

    private LinearLayout textColumn(LinearLayout row, String label, String description) {
        LinearLayout column = new LinearLayout(getContext());
        column.setOrientation(LinearLayout.VERTICAL);
        column.addView(text(label, 15, theme().text, false));
        if (description != null && !description.isEmpty()) {
            TextView descriptionView = text(description, 12.5f, theme().muted, false);
            descriptionView.setPadding(0, dp(2), dp(8), 0);
            column.addView(descriptionView);
        }
        row.addView(column, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        return column;
    }

    private void toggleRow(LinearLayout parent, String label, String description,
                           boolean checked, final ToggleCallback callback) {
        LinearLayout row = row(parent);
        textColumn(row, label, description);
        Switch toggle = new Switch(getContext());
        toggle.setChecked(checked);
        toggle.setThumbTintList(new ColorStateList(
                new int[][]{
                        new int[]{android.R.attr.state_checked},
                        new int[]{}
                },
                new int[]{theme().onAccent, theme().muted}));
        toggle.setTrackTintList(new ColorStateList(
                new int[][]{
                        new int[]{android.R.attr.state_checked},
                        new int[]{}
                },
                new int[]{theme().accent, theme().surfaceVariant}));
        toggle.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton button, boolean isChecked) {
                callback.onToggle(isChecked);
            }
        });
        row.addView(toggle);
        row.setClickable(true);
        row.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View view) {
                toggle.setChecked(!toggle.isChecked());
            }
        });
    }

    private void stepperRow(LinearLayout parent, String label, String value,
                            final StepperCallback callback) {
        LinearLayout row = row(parent);
        textColumn(row, label, "");
        final TextView valueView = text(value, 14, theme().muted, false);
        valueView.setGravity(Gravity.CENTER);
        valueView.setMinWidth(dp(64));
        row.addView(stepperButton("−", new ClickCallback() {
            @Override
            public void onClick() {
                valueView.setText(callback.onStep(-1));
            }
        }));
        row.addView(valueView);
        row.addView(stepperButton("+", new ClickCallback() {
            @Override
            public void onClick() {
                valueView.setText(callback.onStep(1));
            }
        }));
    }

    private TextView stepperButton(String label, final ClickCallback callback) {
        TextView button = text(label, 18, theme().text, true);
        button.setGravity(Gravity.CENTER);
        button.setBackground(themeManager.roundedBackground(
                theme().surfaceVariant, theme().border, 10f));
        button.setClickable(true);
        button.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View view) {
                callback.onClick();
            }
        });
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(dp(40), dp(40));
        button.setLayoutParams(params);
        return button;
    }

    private void choiceRow(LinearLayout parent, String label, String value,
                           final ClickCallback callback) {
        LinearLayout row = row(parent);
        textColumn(row, label, "");
        TextView valueView = text(value + "  ›", 14, theme().accent, false);
        row.addView(valueView);
        row.setClickable(true);
        row.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View view) {
                callback.onClick();
            }
        });
    }

    private void infoRow(LinearLayout parent, String label, String value) {
        LinearLayout row = row(parent);
        LinearLayout column = textColumn(row, label, value);
        column.getChildAt(1).setAlpha(0.85f);
    }

    private void buttonRow(LinearLayout parent, String label, String description,
                           String buttonLabel, final ClickCallback callback) {
        LinearLayout row = row(parent);
        textColumn(row, label, description);
        TextView button = text(buttonLabel, 14, theme().accent, true);
        button.setGravity(Gravity.CENTER);
        button.setPadding(dp(14), dp(8), dp(14), dp(8));
        button.setBackground(themeManager.roundedBackground(
                theme().surfaceVariant, theme().border, 10f));
        button.setClickable(true);
        button.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View view) {
                callback.onClick();
            }
        });
        row.addView(button);
    }

    private TextView text(String value, float sizeSp, int color, boolean bold) {
        TextView view = new TextView(getContext());
        view.setText(value);
        view.setTextSize(sizeSp);
        view.setTextColor(color);
        if (bold) {
            view.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        }
        return view;
    }

    private static String formatMultiplier(float value) {
        return String.format(Locale.US, "%.2f×", value);
    }

    private int dp(float value) {
        return themeManager.dp(value);
    }
}
