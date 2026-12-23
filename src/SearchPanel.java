import android.content.Context;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

public final class SearchPanel extends LinearLayout {

    public interface Listener {
        void onQueryChanged();
        void onNext();
        void onPrevious();
        void onReplace();
        void onReplaceAll();
        void onClose();
    }

    private final Listener listener;
    private final EditText queryInput;
    private final EditText replaceInput;
    private final TextView countLabel;
    private final TextView caseChip;
    private final TextView wordChip;
    private final TextView regexChip;
    private ThemeManager themes;
    public boolean caseSensitive;
    public boolean wholeWord;
    public boolean regex;

    public SearchPanel(Context context, AppSettings settings, Listener listener) {
        super(context);
        this.listener = listener;
        caseSensitive = settings.searchCaseSensitive;
        wholeWord = settings.searchWholeWord;
        regex = settings.searchRegex;
        setOrientation(VERTICAL);
        setPadding(dp(8), dp(6), dp(8), dp(6));
        LinearLayout first = row();
        queryInput = input("Find");
        first.addView(queryInput, weight());
        countLabel = label("0/0", 12);
        countLabel.setGravity(Gravity.CENTER);
        countLabel.setMinWidth(dp(52));
        first.addView(countLabel);
        first.addView(button("↑", new Runnable() {
            public void run() { listener.onPrevious(); }
        }));
        first.addView(button("↓", new Runnable() {
            public void run() { listener.onNext(); }
        }));
        first.addView(button("✕", new Runnable() {
            public void run() { listener.onClose(); }
        }));
        addView(first);
        LinearLayout second = row();
        replaceInput = input("Replace");
        second.addView(replaceInput, weight());
        second.addView(button("Replace", new Runnable() {
            public void run() { listener.onReplace(); }
        }));
        second.addView(button("All", new Runnable() {
            public void run() { listener.onReplaceAll(); }
        }));
        caseChip = chip("Aa", new Runnable() {
            public void run() { caseSensitive = !caseSensitive; refreshChips(); listener.onQueryChanged(); }
        });
        wordChip = chip("Word", new Runnable() {
            public void run() { wholeWord = !wholeWord; refreshChips(); listener.onQueryChanged(); }
        });
        regexChip = chip(".*", new Runnable() {
            public void run() { regex = !regex; refreshChips(); listener.onQueryChanged(); }
        });
        second.addView(caseChip);
        second.addView(wordChip);
        second.addView(regexChip);
        addView(second);
        TextWatcher watcher = new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            public void onTextChanged(CharSequence s, int a, int b, int c) { }
            public void afterTextChanged(Editable s) { listener.onQueryChanged(); }
        };
        queryInput.addTextChangedListener(watcher);
        setVisibility(GONE);
    }

    public void applyTheme(ThemeManager themes) {
        this.themes = themes;
        AppTheme theme = themes.theme();
        setBackgroundColor(theme.surface);
        queryInput.setTextColor(theme.text);
        queryInput.setHintTextColor(theme.muted);
        queryInput.setBackground(themes.inputBackground());
        replaceInput.setTextColor(theme.text);
        replaceInput.setHintTextColor(theme.muted);
        replaceInput.setBackground(themes.inputBackground());
        countLabel.setTextColor(theme.muted);
        refreshChips();
        for (int i = 0; i < getChildCount(); i++) {
            View child = getChildAt(i);
            if (child instanceof LinearLayout) {
                LinearLayout row = (LinearLayout) child;
                for (int j = 0; j < row.getChildCount(); j++) {
                    View item = row.getChildAt(j);
                    if (item instanceof TextView && !(item instanceof EditText)
                            && item != countLabel && item != caseChip
                            && item != wordChip && item != regexChip) {
                        ((TextView) item).setTextColor(theme.text);
                    }
                }
            }
        }
    }

    public void show(String initialQuery) {
        setVisibility(VISIBLE);
        if (initialQuery != null && !initialQuery.isEmpty()) {
            queryInput.setText(initialQuery);
            queryInput.setSelection(queryInput.length());
        }
        queryInput.requestFocus();
        listener.onQueryChanged();
    }

    public void hide() {
        setVisibility(GONE);
    }

    public boolean isShowing() {
        return getVisibility() == VISIBLE;
    }

    public String query() {
        return queryInput.getText().toString();
    }

    public String replacement() {
        return replaceInput.getText().toString();
    }

    public SearchEngine.Options options() {
        String query = query();
        if (wholeWord && !query.isEmpty()) {
            query = regex ? "\\b(?:" + query + ")\\b"
                    : "\\b" + SearchEngine.quoteLiteral(query) + "\\b";
            return new SearchEngine.Options(query, caseSensitive, true);
        }
        return new SearchEngine.Options(query, caseSensitive, regex);
    }

    public void setCount(int current, int total, String error) {
        if (error != null && !error.isEmpty()) {
            countLabel.setText("!");
            if (themes != null) countLabel.setTextColor(themes.theme().error);
        } else {
            countLabel.setText(total == 0 ? "0/0" : (current + 1) + "/" + total);
            if (themes != null) countLabel.setTextColor(themes.theme().muted);
        }
    }

    private void refreshChips() {
        styleChip(caseChip, caseSensitive);
        styleChip(wordChip, wholeWord);
        styleChip(regexChip, regex);
    }

    private void styleChip(TextView chip, boolean active) {
        if (themes == null) return;
        AppTheme theme = themes.theme();
        chip.setTextColor(active ? theme.onAccent : theme.muted);
        chip.setBackground(themes.roundedBackground(
                active ? theme.accent : theme.surfaceVariant, theme.border, 8f));
    }

    private LinearLayout row() {
        LinearLayout row = new LinearLayout(getContext());
        row.setOrientation(HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        return row;
    }

    private LayoutParams weight() {
        return new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
    }

    private EditText input(String hint) {
        EditText input = new EditText(getContext());
        input.setHint(hint);
        input.setSingleLine(true);
        input.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        input.setTextSize(14);
        input.setPadding(dp(10), dp(7), dp(10), dp(7));
        return input;
    }

    private TextView label(String text, float size) {
        TextView view = new TextView(getContext());
        view.setText(text);
        view.setTextSize(size);
        return view;
    }

    private TextView button(String text, final Runnable action) {
        TextView view = label(text, 14);
        view.setGravity(Gravity.CENTER);
        view.setPadding(dp(10), dp(8), dp(10), dp(8));
        view.setClickable(true);
        view.setOnClickListener(new OnClickListener() {
            public void onClick(View v) { action.run(); }
        });
        return view;
    }

    private TextView chip(String text, Runnable action) {
        TextView view = button(text, action);
        LayoutParams params = new LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.leftMargin = dp(4);
        view.setLayoutParams(params);
        view.setPadding(dp(8), dp(5), dp(8), dp(5));
        return view;
    }

    private int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
