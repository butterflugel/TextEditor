package com.butterflugel.pocketpad;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.*;
import android.database.Cursor;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.*;
import android.provider.OpenableColumns;
import android.text.*;
import android.text.style.ForegroundColorSpan;
import android.view.*;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.widget.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.*;
import org.commonmark.node.Node;
import org.commonmark.parser.Parser;
import org.commonmark.renderer.html.HtmlRenderer;
import org.json.*;

public class MainActivity extends Activity {
    private static final int REQ_OPEN = 1;
    private static final int REQ_SAVE = 2;
    private static final int MAX_FILE = 5 * 1024 * 1024;
    private int cBg, cSurface, cSurface2, cBorder, cText, cMuted, cAccent, cAccentInk, cAmber, cKw, cStr, cCom, cNum, cTag;
    private boolean dark, previewOpen, findOpen, wrapDefault = true, loading, highlighting;
    private LinearLayout root, tabStrip, actionBar, findBar, statusBar;
    private HorizontalScrollView tabScroll;
    private FrameLayout content;
    private LinearLayout editorRow;
    private TextView lineNums, posText, statsText, wrapFoot, findCount;
    private EditText editor, findInput, replaceInput;
    private WebView preview;
    private Button themeBtn, previewBtn;
    private final List<Button> allBtns = new ArrayList<Button>();
    private final List<Doc> docs = new ArrayList<Doc>();
    private Doc active;
    private int nextId = 1, matchIndex = -1;
    private final List<Integer> matches = new ArrayList<Integer>();
    private SharedPreferences prefs;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private Runnable highlightTask, saveTask;

    static class Doc {
        int id; String name, content, format; boolean dirty, wrap;
        int selStart, selEnd, scrollTop; Uri uri;
        Doc(int id, String name, String content, boolean dirty, String format) {
            this.id = id; this.name = name; this.content = content;
            this.dirty = dirty; this.format = format; this.wrap = true;
        }
    }

    protected void onCreate(Bundle b) {
        super.onCreate(b);
        prefs = getSharedPreferences("pocketpad", MODE_PRIVATE);
        dark = prefs.getBoolean("dark", false);
        wrapDefault = prefs.getBoolean("wrap", true);
        buildUi();
        applyTheme();
        if (!restoreSession()) addDoc(newDoc("untitled.txt", "", false, "txt"));
        handleIntent(getIntent());
        editor.requestFocus();
    }

    protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        setIntent(i);
        handleIntent(i);
    }

    protected void onPause() {
        super.onPause();
        syncActive();
        saveSession();
    }

    public void onBackPressed() {
        if (previewOpen) { closePreview(); return; }
        if (findOpen) { closeFind(); return; }
        super.onBackPressed();
    }

    private void handleIntent(Intent i) {
        if (i == null) return;
        String a = i.getAction();
        if (Intent.ACTION_VIEW.equals(a) || Intent.ACTION_EDIT.equals(a)) {
            if (i.getData() != null) openUri(i.getData());
        } else if (Intent.ACTION_SEND.equals(a)) {
            String t = i.getStringExtra(Intent.EXTRA_TEXT);
            if (t != null) addDoc(newDoc(uniqueName("shared", "txt"), t, true, "txt"));
        }
    }

    private void buildUi() {
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        tabScroll = new HorizontalScrollView(this);
        tabScroll.setHorizontalScrollBarEnabled(false);
        tabStrip = new LinearLayout(this);
        tabStrip.setOrientation(LinearLayout.HORIZONTAL);
        tabStrip.setPadding(dp(8), dp(8), dp(8), dp(2));
        tabScroll.addView(tabStrip, lp(-2, -2));
        root.addView(tabScroll, lp(-1, -2));
        actionBar = new LinearLayout(this);
        actionBar.setOrientation(LinearLayout.HORIZONTAL);
        actionBar.setPadding(dp(8), dp(6), dp(8), dp(6));
        actionBar.setGravity(Gravity.CENTER_VERTICAL);
        Button openBtn = makeBtn("Open");
        Button saveBtn = makeBtn("Save");
        Button undoBtn = makeBtn("↶");
        Button redoBtn = makeBtn("↷");
        previewBtn = makeBtn("Preview");
        themeBtn = makeBtn("Night");
        Button menuBtn = makeBtn("⋮");
        actionBar.addView(openBtn, weight(1.1f));
        actionBar.addView(saveBtn, weight(1.1f));
        actionBar.addView(undoBtn, weight(0.7f));
        actionBar.addView(redoBtn, weight(0.7f));
        actionBar.addView(previewBtn, weight(1.5f));
        actionBar.addView(themeBtn, weight(1f));
        actionBar.addView(menuBtn, new LinearLayout.LayoutParams(dp(42), dp(40)));
        root.addView(actionBar, lp(-1, -2));
        findBar = new LinearLayout(this);
        findBar.setOrientation(LinearLayout.VERTICAL);
        findBar.setPadding(dp(8), dp(6), dp(8), dp(6));
        findBar.setVisibility(View.GONE);
        LinearLayout fr = new LinearLayout(this);
        findInput = makeInput("Find");
        findCount = new TextView(this);
        findCount.setTextSize(12);
        findCount.setGravity(Gravity.CENTER);
        Button prevM = makeBtn("↑"), nextM = makeBtn("↓"), closeF = makeBtn("×");
        fr.addView(findInput, new LinearLayout.LayoutParams(0, dp(40), 1f));
        fr.addView(findCount, new LinearLayout.LayoutParams(dp(58), dp(40)));
        fr.addView(prevM, new LinearLayout.LayoutParams(dp(42), dp(40)));
        fr.addView(nextM, new LinearLayout.LayoutParams(dp(42), dp(40)));
        fr.addView(closeF, new LinearLayout.LayoutParams(dp(42), dp(40)));
        findBar.addView(fr);
        LinearLayout rr = new LinearLayout(this);
        rr.setPadding(0, dp(5), 0, 0);
        replaceInput = makeInput("Replace with");
        Button repBtn = makeBtn("Replace"), repAllBtn = makeBtn("All");
        rr.addView(replaceInput, new LinearLayout.LayoutParams(0, dp(40), 1f));
        rr.addView(repBtn, new LinearLayout.LayoutParams(dp(86), dp(40)));
        rr.addView(repAllBtn, new LinearLayout.LayoutParams(dp(54), dp(40)));
        findBar.addView(rr);
        root.addView(findBar, lp(-1, -2));
        content = new FrameLayout(this);
        editorRow = new LinearLayout(this);
        editorRow.setOrientation(LinearLayout.HORIZONTAL);
        lineNums = new TextView(this);
        lineNums.setTypeface(Typeface.MONOSPACE);
        lineNums.setTextSize(12);
        lineNums.setGravity(Gravity.TOP | Gravity.END);
        lineNums.setPadding(dp(8), dp(14), dp(8), dp(40));
        lineNums.setLineSpacing(0, 1.25f);
        editor = new EditText(this);
        editor.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        editor.setTypeface(Typeface.MONOSPACE);
        editor.setTextSize(14);
        editor.setLineSpacing(0, 1.25f);
        editor.setGravity(Gravity.TOP | Gravity.START);
        editor.setPadding(dp(10), dp(14), dp(14), dp(40));
        editor.setBackgroundColor(0);
        editorRow.addView(lineNums, new LinearLayout.LayoutParams(dp(48), -1));
        editorRow.addView(editor, new LinearLayout.LayoutParams(0, -1, 1f));
        preview = new WebView(this);
        preview.setVisibility(View.GONE);
        WebSettings ws = preview.getSettings();
        ws.setJavaScriptEnabled(true);
        ws.setDomStorageEnabled(true);
        ws.setBuiltInZoomControls(true);
        ws.setDisplayZoomControls(false);
        content.addView(editorRow, new FrameLayout.LayoutParams(-1, -1));
        content.addView(preview, new FrameLayout.LayoutParams(-1, -1));
        root.addView(content, new LinearLayout.LayoutParams(-1, 0, 1f));
        statusBar = new LinearLayout(this);
        statusBar.setOrientation(LinearLayout.HORIZONTAL);
        statusBar.setPadding(dp(12), dp(7), dp(12), dp(7));
        posText = new TextView(this); posText.setTextSize(12);
        statsText = new TextView(this); statsText.setTextSize(12); statsText.setPadding(dp(12), 0, 0, 0);
        wrapFoot = new TextView(this); wrapFoot.setTextSize(12); wrapFoot.setGravity(Gravity.END);
        statusBar.addView(posText);
        statusBar.addView(statsText);
        statusBar.addView(wrapFoot, new LinearLayout.LayoutParams(0, -2, 1f));
        root.addView(statusBar, lp(-1, -2));
        setContentView(root);
        openBtn.setOnClickListener(v -> pickOpen());
        saveBtn.setOnClickListener(v -> saveDoc());
        undoBtn.setOnClickListener(v -> editor.onTextContextMenuItem(android.R.id.undo));
        redoBtn.setOnClickListener(v -> editor.onTextContextMenuItem(android.R.id.redo));
        previewBtn.setOnClickListener(v -> { if (previewOpen) closePreview(); else openPreview(); });
        themeBtn.setOnClickListener(v -> toggleTheme());
        menuBtn.setOnClickListener(v -> showMenu(v));
        prevM.setOnClickListener(v -> stepMatch(-1));
        nextM.setOnClickListener(v -> stepMatch(1));
        closeF.setOnClickListener(v -> closeFind());
        repBtn.setOnClickListener(v -> replaceOne());
        repAllBtn.setOnClickListener(v -> replaceAll());
        findInput.addTextChangedListener(new SimpleWatcher() {
            public void onTextChanged(CharSequence s, int a, int b, int c) { computeMatches(true); }
        });
        editor.addTextChangedListener(new TextWatcher() {
            private String inserted = "";
            private int insertAt = -1;
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            public void onTextChanged(CharSequence s, int a, int b, int c) {
                inserted = c > 0 ? s.subSequence(a, a + c).toString() : "";
                insertAt = a;
                if (!loading && !highlighting) onEditorChanged();
            }
            public void afterTextChanged(Editable s) {
                if (loading || highlighting || inserted.length() != 1 || insertAt < 0) return;
                char ch = inserted.charAt(0);
                inserted = "";
                if (ch == '\n') {
                    String text = s.toString();
                    int lineStart = text.lastIndexOf('\n', insertAt - 1) + 1;
                    String prev = text.substring(lineStart, insertAt);
                    String indent = prev.replaceAll("^(\\s*).*$", "$1");
                    if (prev.trim().endsWith("{") || prev.trim().endsWith("(") || prev.trim().endsWith("[")) indent += "  ";
                    if (indent.length() > 0) {
                        loading = true;
                        s.insert(insertAt + 1, indent);
                        loading = false;
                        editor.setSelection(insertAt + 1 + indent.length());
                    }
                } else if ("([{".indexOf(ch) >= 0) {
                    String close = ch == '(' ? ")" : ch == '[' ? "]" : "}";
                    loading = true;
                    s.insert(insertAt + 1, close);
                    loading = false;
                    editor.setSelection(insertAt + 1);
                } else if (ch == '"' || ch == '\'' || ch == '`') {
                    if (insertAt + 1 >= s.length() || s.charAt(insertAt + 1) != ch) {
                        loading = true;
                        s.insert(insertAt + 1, String.valueOf(ch));
                        loading = false;
                        editor.setSelection(insertAt + 1);
                    }
                }
            }
        });
        editor.setOnClickListener(v -> updatePos());
        editor.setOnScrollChangeListener((v, x, y, ox, oy) -> lineNums.scrollTo(0, y));
        editor.setOnKeyListener((v, code, e) -> {
            if (e.getAction() == KeyEvent.ACTION_DOWN && code == KeyEvent.KEYCODE_TAB) {
                handleTab(e.isShiftPressed());
                return true;
            }
            return false;
        });
    }

    abstract static class SimpleWatcher implements TextWatcher {
        public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
        public void afterTextChanged(Editable s) {}
    }

    private Doc newDoc(String name, String content, boolean dirty, String format) {
        Doc d = new Doc(nextId++, name, content, dirty, format);
        d.wrap = wrapDefault;
        return d;
    }

    private void addDoc(Doc d) {
        syncActive();
        docs.add(d);
        active = d;
        loadActive();
        scheduleSave();
    }

    private void syncActive() {
        if (active == null || editor == null) return;
        active.content = editor.getText().toString();
        active.selStart = Math.max(0, editor.getSelectionStart());
        active.selEnd = Math.max(0, editor.getSelectionEnd());
        active.scrollTop = editor.getScrollY();
    }

    private void loadActive() {
        loading = true;
        editor.setText(active.content);
        editor.setHorizontallyScrolling(!active.wrap);
        int len = active.content.length();
        editor.setSelection(Math.min(active.selStart, len), Math.min(active.selEnd, len));
        editor.scrollTo(0, active.scrollTop);
        lineNums.scrollTo(0, active.scrollTop);
        loading = false;
        renderTabs();
        updatePos();
        updateStats();
        updateLineNums();
        scheduleHighlight();
    }

    private void switchDoc(Doc d) {
        if (d == active) return;
        if (previewOpen) closePreview();
        syncActive();
        active = d;
        loadActive();
        scheduleSave();
    }

    private void closeDoc(Doc d) {
        if (d == active) syncActive();
        if (d.dirty && d.content.length() > 0) {
            confirm("Close " + d.name, "This document has unsaved changes. Close it anyway?", "Close", () -> doClose(d));
            return;
        }
        doClose(d);
    }

    private void doClose(Doc d) {
        int idx = docs.indexOf(d);
        boolean was = d == active;
        docs.remove(d);
        if (docs.isEmpty()) {
            Doc f = newDoc("untitled.txt", "", false, "txt");
            docs.add(f);
            active = f;
            loadActive();
        } else if (was) {
            active = docs.get(Math.min(idx, docs.size() - 1));
            loadActive();
        } else renderTabs();
        scheduleSave();
    }

    private void renderTabs() {
        tabStrip.removeAllViews();
        for (final Doc d : docs) {
            LinearLayout tab = new LinearLayout(this);
            tab.setOrientation(LinearLayout.HORIZONTAL);
            tab.setGravity(Gravity.CENTER_VERTICAL);
            tab.setPadding(dp(11), dp(7), dp(4), dp(7));
            tab.setBackground(round(d == active ? cSurface : cSurface2, d == active ? cAccent : cBorder, 10));
            LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(-2, -2);
            tp.setMargins(0, 0, dp(6), 0);
            TextView dot = new TextView(this);
            dot.setText(d.dirty ? "● " : "");
            dot.setTextColor(cAmber);
            dot.setTextSize(9);
            TextView label = new TextView(this);
            label.setText(d.name);
            label.setTextSize(13);
            label.setTypeface(null, d == active ? Typeface.BOLD : Typeface.NORMAL);
            label.setTextColor(d == active ? cText : cMuted);
            label.setSingleLine(true);
            label.setMaxWidth(dp(150));
            label.setEllipsize(TextUtils.TruncateAt.END);
            Button close = new Button(this);
            close.setText("×");
            close.setTextSize(15);
            close.setPadding(0, 0, 0, 0);
            close.setMinWidth(0); close.setMinimumWidth(0);
            close.setMinHeight(0); close.setMinimumHeight(0);
            close.setBackgroundColor(0);
            close.setTextColor(cMuted);
            tab.addView(dot);
            tab.addView(label);
            tab.addView(close, new LinearLayout.LayoutParams(dp(28), dp(28)));
            tab.setOnClickListener(v -> switchDoc(d));
            close.setOnClickListener(v -> closeDoc(d));
            tabStrip.addView(tab, tp);
        }
        Button plus = new Button(this);
        plus.setText("+");
        plus.setTextSize(19);
        plus.setPadding(0, 0, 0, 0);
        plus.setMinWidth(0); plus.setMinimumWidth(0);
        plus.setBackground(round(cSurface2, cBorder, 10));
        plus.setTextColor(cText);
        plus.setOnClickListener(v -> addDoc(newDoc(uniqueName("untitled", "txt"), "", false, "txt")));
        tabStrip.addView(plus, new LinearLayout.LayoutParams(dp(40), dp(40)));
        updateWrapFoot();
    }

    private boolean hasName(String n) {
        for (Doc d : docs) if (d.name.equals(n)) return true;
        return false;
    }

    private String uniqueName(String base, String ext) {
        String n = base + "." + ext;
        int i = 2;
        while (hasName(n)) { n = base + "-" + i + "." + ext; i++; }
        return n;
    }

    private void onEditorChanged() {
        if (active == null) return;
        if (!active.dirty) { active.dirty = true; renderTabs(); }
        updatePos();
        updateStats();
        updateLineNums();
        if (findOpen) computeMatches(false);
        scheduleHighlight();
        scheduleSave();
    }

    private void updatePos() {
        int cur = Math.max(0, editor.getSelectionStart());
        String t = editor.getText().toString();
        cur = Math.min(cur, t.length());
        int line = 1;
        for (int i = 0; i < cur; i++) if (t.charAt(i) == '\n') line++;
        int ls = t.lastIndexOf('\n', cur - 1) + 1;
        posText.setText("Ln " + line + ", Col " + (cur - ls + 1));
    }

    private void updateStats() {
        String t = editor.getText().toString();
        int lines = t.isEmpty() ? 0 : 1;
        for (int i = 0; i < t.length(); i++) if (t.charAt(i) == '\n') lines++;
        statsText.setText(lines + (lines == 1 ? " line" : " lines") + " · " + t.length() + " chars · " + active.format.toUpperCase());
    }

    private void updateLineNums() {
        String t = editor.getText().toString();
        int lines = 1;
        for (int i = 0; i < t.length(); i++) if (t.charAt(i) == '\n') lines++;
        StringBuilder sb = new StringBuilder();
        for (int i = 1; i <= lines; i++) { if (i > 1) sb.append('\n'); sb.append(i); }
        lineNums.setText(sb.toString());
    }

    private void updateWrapFoot() {
        if (active != null) wrapFoot.setText(active.wrap ? "Wrap on" : "Wrap off");
    }

    private void handleTab(boolean shift) {
        int start = editor.getSelectionStart(), end = editor.getSelectionEnd();
        String text = editor.getText().toString();
        if (start == end && !shift) { editor.getText().replace(start, end, "  "); return; }
        int ls = text.lastIndexOf('\n', start - 1) + 1;
        String block = text.substring(ls, end);
        String changed = shift ? block.replaceAll("(?m)^ {1,2}", "") : block.replaceAll("(?m)^", "  ");
        editor.getText().replace(ls, end, changed);
        editor.setSelection(ls + changed.length());
    }

    private void scheduleHighlight() {
        if (highlightTask != null) handler.removeCallbacks(highlightTask);
        highlightTask = () -> applyHighlight();
        handler.postDelayed(highlightTask, 250);
    }

    private void applyHighlight() {
        if (active == null || active.format.equals("txt")) return;
        Editable e = editor.getText();
        if (e.length() > 60000) return;
        highlighting = true;
        ForegroundColorSpan[] old = e.getSpans(0, e.length(), ForegroundColorSpan.class);
        for (ForegroundColorSpan s : old) e.removeSpan(s);
        String t = e.toString();
        if (active.format.equals("html")) {
            span(e, t, "<!--[\\s\\S]*?-->", cCom);
            span(e, t, "</?[a-zA-Z][^>\\s]*", cTag);
            span(e, t, "\\s[a-zA-Z-]+(?==)", cKw);
            span(e, t, "\"[^\"]*\"|'[^']*'", cStr);
        } else if (active.format.equals("css")) {
            span(e, t, "/\\*[\\s\\S]*?\\*/", cCom);
            span(e, t, "[.#]?[a-zA-Z][\\w-]*(?=\\s*\\{)", cTag);
            span(e, t, "[a-zA-Z-]+(?=\\s*:)", cKw);
            span(e, t, "\"[^\"]*\"|'[^']*'", cStr);
            span(e, t, "#[0-9a-fA-F]{3,8}\\b|\\b\\d+(\\.\\d+)?(px|em|rem|%|vh|vw|s|ms)?\\b", cNum);
        } else if (active.format.equals("md")) {
            span(e, t, "(?m)^#{1,6} .*$", cTag);
            span(e, t, "\\*\\*[^*]+\\*\\*|`[^`]+`", cStr);
            span(e, t, "\\[[^\\]]+\\]\\([^)]+\\)", cKw);
        } else {
            span(e, t, "/\\*[\\s\\S]*?\\*/", cCom);
            span(e, t, "\"(?:\\\\.|[^\"\\\\])*\"|'(?:\\\\.|[^'\\\\])*'|`(?:\\\\.|[^`\\\\])*`", cStr);
            span(e, t, "\\b(const|let|var|function|return|if|else|for|while|class|new|import|from|export|default|await|async|true|false|null|undefined|this)\\b", cKw);
            span(e, t, "\\b\\d+(\\.\\d+)?\\b", cNum);
            if (active.format.equals("json")) span(e, t, "\"[^\"]+\"(?=\\s*:)", cTag);
        }
        highlighting = false;
    }

    private void span(Editable e, String t, String regex, int color) {
        Matcher m = Pattern.compile(regex).matcher(t);
        while (m.find()) e.setSpan(new ForegroundColorSpan(color), m.start(), m.end(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
    }

    private void toggleTheme() {
        dark = !dark;
        prefs.edit().putBoolean("dark", dark).apply();
        applyTheme();
        renderTabs();
        scheduleHighlight();
    }

    private void applyTheme() {
        if (dark) {
            cBg = 0xFF0F1116; cSurface = 0xFF171B24; cSurface2 = 0xFF1E2430; cBorder = 0xFF2A3140;
            cText = 0xFFE7E9F0; cMuted = 0xFF8F97AB; cAccent = 0xFF4C8DFF; cAccentInk = 0xFFFFFFFF;
            cAmber = 0xFFE2C08D; cKw = 0xFFC792EA; cStr = 0xFFC3E88D; cCom = 0xFF697098; cNum = 0xFFF78C6C; cTag = 0xFF82AAFF;
        } else {
            cBg = 0xFFF4F6F9; cSurface = 0xFFFFFFFF; cSurface2 = 0xFFECEFF4; cBorder = 0xFFD7DCE6;
            cText = 0xFF171A21; cMuted = 0xFF667085; cAccent = 0xFF2563EB; cAccentInk = 0xFFFFFFFF;
            cAmber = 0xFFB7791F; cKw = 0xFF7C3AED; cStr = 0xFF15803D; cCom = 0xFF94A3B8; cNum = 0xFFEA580C; cTag = 0xFF2563EB;
        }
        root.setBackgroundColor(cBg);
        tabScroll.setBackgroundColor(cBg);
        actionBar.setBackgroundColor(cSurface);
        findBar.setBackgroundColor(cSurface);
        statusBar.setBackgroundColor(cSurface);
        editorRow.setBackgroundColor(cBg);
        lineNums.setBackgroundColor(cSurface);
        lineNums.setTextColor(cMuted);
        editor.setTextColor(cText);
        editor.setHintTextColor(cMuted);
        posText.setTextColor(cMuted);
        statsText.setTextColor(cMuted);
        wrapFoot.setTextColor(cMuted);
        findCount.setTextColor(cMuted);
        for (EditText in : new EditText[]{findInput, replaceInput}) {
            in.setBackground(round(cSurface2, cBorder, 9));
            in.setTextColor(cText);
            in.setHintTextColor(cMuted);
        }
        for (Button b : allBtns) styleBtn(b, b == previewBtn && previewOpen);
        themeBtn.setText(dark ? "Day" : "Night");
        getWindow().setStatusBarColor(cSurface);
        getWindow().setNavigationBarColor(cSurface);
    }

    private GradientDrawable round(int fill, int stroke, int radius) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(dp(radius));
        g.setStroke(dp(1), stroke);
        return g;
    }

    private void styleBtn(Button b, boolean primary) {
        b.setBackground(round(primary ? cAccent : cSurface2, primary ? cAccent : cBorder, 9));
        b.setTextColor(primary ? cAccentInk : cText);
    }

    private void pickOpen() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("*/*");
        i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
        startActivityForResult(i, REQ_OPEN);
    }

    private void saveDoc() {
        if (active == null) return;
        syncActive();
        if (active.uri != null) {
            try {
                writeUri(active.uri, active.content);
                active.dirty = false;
                renderTabs();
                saveSession();
                toast("Saved " + active.name);
                return;
            } catch (Exception e) { active.uri = null; }
        }
        Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType(mimeFor(active.format));
        i.putExtra(Intent.EXTRA_TITLE, active.name);
        startActivityForResult(i, REQ_SAVE);
    }

    private void writeUri(Uri uri, String text) throws Exception {
        OutputStream out = getContentResolver().openOutputStream(uri, "wt");
        out.write(text.getBytes(StandardCharsets.UTF_8));
        out.close();
    }

    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (res != RESULT_OK || data == null) return;
        if (req == REQ_OPEN) {
            List<Uri> uris = new ArrayList<Uri>();
            if (data.getClipData() != null) {
                for (int k = 0; k < data.getClipData().getItemCount(); k++) uris.add(data.getClipData().getItemAt(k).getUri());
            } else if (data.getData() != null) uris.add(data.getData());
            for (Uri u : uris) openUri(u);
        } else if (req == REQ_SAVE) {
            Uri uri = data.getData();
            if (uri == null || active == null) return;
            try {
                takePerm(uri, true);
                writeUri(uri, active.content);
                active.uri = uri;
                String name = displayName(uri);
                if (name != null) {
                    active.name = name;
                    String f = formatFromExt(extOf(name));
                    if (f != null) active.format = f;
                }
                active.dirty = false;
                renderTabs();
                updateStats();
                saveSession();
                toast("Saved " + active.name);
            } catch (Exception e) { toast("Save failed"); }
        }
    }

    private void takePerm(Uri uri, boolean write) {
        try {
            int flags = Intent.FLAG_GRANT_READ_URI_PERMISSION;
            if (write) flags |= Intent.FLAG_GRANT_WRITE_URI_PERMISSION;
            getContentResolver().takePersistableUriPermission(uri, flags);
        } catch (Exception ignored) {}
    }

    private String displayName(Uri uri) {
        Cursor c = null;
        try {
            c = getContentResolver().query(uri, null, null, null, null);
            if (c != null && c.moveToFirst()) {
                int idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (idx >= 0) return c.getString(idx);
            }
        } catch (Exception ignored) {
        } finally { if (c != null) c.close(); }
        String seg = uri.getLastPathSegment();
        if (seg != null && seg.contains("/")) seg = seg.substring(seg.lastIndexOf('/') + 1);
        return seg;
    }

    private void openUri(Uri uri) {
        takePerm(uri, true);
        try {
            InputStream in = getContentResolver().openInputStream(uri);
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) {
                bos.write(buf, 0, n);
                if (bos.size() > MAX_FILE) { in.close(); toast("File too large (max 5MB)"); return; }
            }
            in.close();
            String text = new String(bos.toByteArray(), StandardCharsets.UTF_8);
            if (text.indexOf('\0') >= 0) { toast("Looks binary"); return; }
            String name = displayName(uri);
            if (name == null || name.isEmpty()) name = uniqueName("untitled", "txt");
            String format = detectFormat(name, text);
            if (extOf(name).isEmpty()) name = name + "." + format;
            if (hasName(name)) name = uniqueName(name.replaceAll("\\.[^.]+$", ""), extOf(name));
            Doc d = newDoc(name, text, false, format);
            d.uri = uri;
            addDoc(d);
            toast("Opened " + name);
        } catch (Exception e) { toast("Could not open file"); }
    }

    private void openPreview() {
        if (active == null) return;
        syncActive();
        String html;
        if (active.format.equals("html")) html = active.content;
        else if (active.format.equals("md")) {
            Parser parser = Parser.builder().build();
            Node doc = parser.parse(active.content);
            String body = HtmlRenderer.builder().build().render(doc);
            html = wrapHtml(body);
        } else if (active.format.equals("json")) {
            String pretty = active.content;
            try { pretty = new JSONObject(active.content).toString(2); }
            catch (Exception e) {
                try { pretty = new JSONArray(active.content).toString(2); } catch (Exception ignored) {}
            }
            html = wrapHtml("<pre>" + escape(pretty) + "</pre>");
        } else html = wrapHtml("<pre>" + escape(active.content) + "</pre>");
        preview.loadDataWithBaseURL(null, html, "text/html", "UTF-8", null);
        preview.setVisibility(View.VISIBLE);
        editorRow.setVisibility(View.GONE);
        previewOpen = true;
        previewBtn.setText("Edit");
        styleBtn(previewBtn, true);
    }

    private String wrapHtml(String body) {
        String bg = dark ? "#0F1116" : "#FFFFFF";
        String fg = dark ? "#E7E9F0" : "#171A21";
        String code = dark ? "#1E2430" : "#ECEFF4";
        return "<html><head><meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">"
            + "<style>body{font-family:sans-serif;background:" + bg + ";color:" + fg + ";padding:18px;line-height:1.6;word-wrap:break-word}"
            + "pre,code{font-family:monospace;background:" + code + ";border-radius:8px}"
            + "pre{padding:14px;overflow:auto;white-space:pre-wrap}code{padding:2px 5px}"
            + "img{max-width:100%}a{color:#4C8DFF}table{border-collapse:collapse}td,th{border:1px solid #888;padding:6px}</style></head><body>"
            + body + "</body></html>";
    }

    private String escape(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    private void closePreview() {
        preview.setVisibility(View.GONE);
        editorRow.setVisibility(View.VISIBLE);
        previewOpen = false;
        previewBtn.setText("Preview");
        styleBtn(previewBtn, false);
        editor.requestFocus();
    }

    private void openFind() {
        findOpen = true;
        findBar.setVisibility(View.VISIBLE);
        int s = editor.getSelectionStart(), e = editor.getSelectionEnd();
        String t = editor.getText().toString();
        if (e > s && !t.substring(s, e).contains("\n")) findInput.setText(t.substring(s, e));
        findInput.requestFocus();
        computeMatches(true);
    }

    private void closeFind() {
        findOpen = false;
        findBar.setVisibility(View.GONE);
        editor.requestFocus();
    }

    private void computeMatches(boolean jump) {
        String q = findInput.getText().toString();
        matches.clear();
        if (!q.isEmpty()) {
            String lower = editor.getText().toString().toLowerCase();
            String needle = q.toLowerCase();
            int at = lower.indexOf(needle);
            while (at >= 0) {
                matches.add(at);
                at = lower.indexOf(needle, at + Math.max(needle.length(), 1));
            }
        }
        if (jump && !matches.isEmpty()) {
            matchIndex = 0;
            int cur = editor.getSelectionStart();
            for (int i = 0; i < matches.size(); i++) if (matches.get(i) >= cur) { matchIndex = i; break; }
            showMatch();
        } else {
            if (matchIndex >= matches.size()) matchIndex = matches.size() - 1;
            updateFindCount();
        }
    }

    private void updateFindCount() {
        findCount.setText((matches.isEmpty() ? 0 : matchIndex + 1) + " / " + matches.size());
    }

    private void showMatch() {
        if (matchIndex < 0 || matchIndex >= matches.size()) { updateFindCount(); return; }
        int start = matches.get(matchIndex);
        int len = findInput.getText().length();
        editor.requestFocus();
        editor.setSelection(start, Math.min(start + len, editor.getText().length()));
        updateFindCount();
        updatePos();
    }

    private void stepMatch(int dir) {
        if (matches.isEmpty()) { computeMatches(true); return; }
        matchIndex = matchIndex < 0 ? (dir > 0 ? 0 : matches.size() - 1) : (matchIndex + dir + matches.size()) % matches.size();
        showMatch();
    }

    private void replaceOne() {
        if (matchIndex < 0 || matches.isEmpty()) return;
        int start = matches.get(matchIndex);
        int len = findInput.getText().length();
        editor.getText().replace(start, Math.min(start + len, editor.getText().length()), replaceInput.getText().toString());
        computeMatches(false);
        if (!matches.isEmpty()) {
            matchIndex = Math.min(Math.max(matchIndex, 0), matches.size() - 1);
            showMatch();
        } else toast("No more matches");
    }

    private void replaceAll() {
        String q = findInput.getText().toString();
        if (q.isEmpty()) return;
        computeMatches(false);
        if (matches.isEmpty()) { toast("No matches"); return; }
        String text = editor.getText().toString();
        String rep = replaceInput.getText().toString();
        String lower = text.toLowerCase(), needle = q.toLowerCase();
        StringBuilder sb = new StringBuilder();
        int last = 0, at = lower.indexOf(needle), count = 0;
        while (at >= 0) {
            sb.append(text, last, at);
            sb.append(rep);
            last = at + needle.length();
            at = lower.indexOf(needle, last);
            count++;
        }
        sb.append(text, last, text.length());
        loading = true;
        editor.setText(sb.toString());
        loading = false;
        onEditorChanged();
        computeMatches(false);
        toast("Replaced " + count + (count == 1 ? " match" : " matches"));
    }

    private void showMenu(View anchor) {
        if (active == null) return;
        syncActive();
        PopupMenu pm = new PopupMenu(this, anchor);
        Menu m = pm.getMenu();
        m.add(0, 1, 0, "New document");
        m.add(0, 2, 0, "Rename");
        m.add(0, 3, 0, "Find & replace");
        m.add(0, 4, 0, "Word wrap: " + (active.wrap ? "On" : "Off"));
        m.add(0, 5, 0, "Format: " + active.format.toUpperCase());
        m.add(0, 6, 0, "Duplicate");
        m.add(0, 7, 0, "Save as");
        m.add(0, 8, 0, "Copy all");
        m.add(0, 9, 0, "Clear");
        m.add(0, 10, 0, "Close document");
        pm.setOnMenuItemClickListener(item -> {
            switch (item.getItemId()) {
                case 1: addDoc(newDoc(uniqueName("untitled", "txt"), "", false, "txt")); return true;
                case 2: renameDoc(); return true;
                case 3: openFind(); return true;
                case 4:
                    active.wrap = !active.wrap;
                    wrapDefault = active.wrap;
                    prefs.edit().putBoolean("wrap", wrapDefault).apply();
                    editor.setHorizontallyScrolling(!active.wrap);
                    updateWrapFoot();
                    scheduleSave();
                    return true;
                case 5: pickFormat(); return true;
                case 6: duplicateDoc(); return true;
                case 7: active.uri = null; saveDoc(); return true;
                case 8: copyAll(); return true;
                case 9: clearDoc(); return true;
                case 10: closeDoc(active); return true;
            }
            return false;
        });
        pm.show();
    }

    private void renameDoc() {
        final EditText input = new EditText(this);
        input.setText(active.name);
        input.setSingleLine(true);
        input.setSelection(active.name.length());
        new AlertDialog.Builder(this)
            .setTitle("Rename document")
            .setView(input)
            .setPositiveButton("Rename", (di, w) -> {
                String name = input.getText().toString().trim().replaceAll("[\\\\/:*?\"<>|]", "-");
                if (name.isEmpty()) return;
                if (hasName(name) && !name.equals(active.name)) { toast("Name already used"); return; }
                active.name = name;
                String f = formatFromExt(extOf(name));
                if (f != null) active.format = f;
                active.dirty = true;
                renderTabs();
                updateStats();
                scheduleHighlight();
                scheduleSave();
            })
            .setNegativeButton("Cancel", null)
            .show();
    }

    private void pickFormat() {
        final String[] fmts = {"txt", "html", "css", "js", "json", "md"};
        new AlertDialog.Builder(this)
            .setTitle("Document format")
            .setItems(fmts, (di, which) -> {
                String f = fmts[which];
                String name = active.name.replaceAll("\\.[^.]+$", "") + "." + f;
                if (hasName(name) && !name.equals(active.name)) { toast("Name already used"); return; }
                active.name = name;
                active.format = f;
                active.dirty = true;
                renderTabs();
                updateStats();
                scheduleHighlight();
                scheduleSave();
            })
            .show();
    }

    private void duplicateDoc() {
        syncActive();
        String ext = extOf(active.name);
        if (ext.isEmpty()) ext = active.format;
        Doc copy = newDoc(uniqueName(active.name.replaceAll("\\.[^.]+$", "") + "-copy", ext), active.content, true, active.format);
        copy.wrap = active.wrap;
        addDoc(copy);
        toast("Duplicated");
    }

    private void copyAll() {
        android.content.ClipboardManager cm = (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
        cm.setPrimaryClip(ClipData.newPlainText("PocketPad", editor.getText().toString()));
        toast("Copied");
    }

    private void clearDoc() {
        if (editor.getText().length() == 0) return;
        confirm("Clear " + active.name, "Delete all text in this document?", "Clear", () -> editor.setText(""));
    }

    private void confirm(String title, String text, String ok, Runnable onOk) {
        new AlertDialog.Builder(this)
            .setTitle(title)
            .setMessage(text)
            .setPositiveButton(ok, (d, w) -> onOk.run())
            .setNegativeButton("Cancel", null)
            .show();
    }

    private void scheduleSave() {
        if (saveTask != null) handler.removeCallbacks(saveTask);
        saveTask = () -> { syncActive(); saveSession(); };
        handler.postDelayed(saveTask, 800);
    }

    private void saveSession() {
        try {
            JSONArray arr = new JSONArray();
            for (Doc d : docs) {
                JSONObject o = new JSONObject();
                o.put("name", d.name);
                o.put("content", d.content);
                o.put("format", d.format);
                o.put("dirty", d.dirty);
                o.put("wrap", d.wrap);
                o.put("sel", d.selStart);
                o.put("uri", d.uri == null ? "" : d.uri.toString());
                arr.put(o);
            }
            JSONObject rootObj = new JSONObject();
            rootObj.put("active", docs.indexOf(active));
            rootObj.put("docs", arr);
            FileOutputStream fos = openFileOutput("session.json", MODE_PRIVATE);
            fos.write(rootObj.toString().getBytes(StandardCharsets.UTF_8));
            fos.close();
        } catch (Exception ignored) {}
    }

    private boolean restoreSession() {
        try {
            File f = new File(getFilesDir(), "session.json");
            if (!f.exists()) return false;
            FileInputStream fis = openFileInput("session.json");
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = fis.read(buf)) > 0) bos.write(buf, 0, n);
            fis.close();
            JSONObject rootObj = new JSONObject(new String(bos.toByteArray(), StandardCharsets.UTF_8));
            JSONArray arr = rootObj.getJSONArray("docs");
            if (arr.length() == 0) return false;
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                Doc d = newDoc(o.optString("name", "untitled.txt"), o.optString("content", ""), o.optBoolean("dirty", false), o.optString("format", "txt"));
                d.wrap = o.optBoolean("wrap", wrapDefault);
                d.selStart = o.optInt("sel", 0);
                d.selEnd = d.selStart;
                String u = o.optString("uri", "");
                if (!u.isEmpty()) d.uri = Uri.parse(u);
                docs.add(d);
            }
            int idx = Math.min(Math.max(rootObj.optInt("active", 0), 0), docs.size() - 1);
            active = docs.get(idx);
            loadActive();
            return true;
        } catch (Exception e) { return false; }
    }

    private String extOf(String name) {
        int at = name.lastIndexOf('.');
        return at > 0 ? name.substring(at + 1).toLowerCase() : "";
    }

    private String formatFromExt(String ext) {
        if (ext == null) return null;
        switch (ext) {
            case "html": case "htm": return "html";
            case "css": return "css";
            case "js": case "mjs": case "cjs": return "js";
            case "json": return "json";
            case "md": case "markdown": return "md";
            case "txt": return "txt";
        }
        return null;
    }

    private String mimeFor(String fmt) {
        switch (fmt) {
            case "html": return "text/html";
            case "css": return "text/css";
            case "js": return "text/javascript";
            case "json": return "application/json";
            case "md": return "text/markdown";
            default: return "text/plain";
        }
    }

    private String detectFormat(String name, String content) {
        String f = formatFromExt(extOf(name));
        if (f != null && !f.equals("txt")) return f;
        String head = content.trim();
        if (head.length() > 2000) head = head.substring(0, 2000);
        String low = head.toLowerCase();
        if (low.startsWith("<!doctype html") || low.startsWith("<html")) return "html";
        if (head.startsWith("{") || head.startsWith("[")) {
            try { new JSONObject(head); return "json"; } catch (Exception e) {}
            try { new JSONArray(head); return "json"; } catch (Exception e) {}
        }
        if (head.startsWith("#") || head.startsWith("```")) return "md";
        if (head.startsWith("import ") || head.startsWith("function ") || head.startsWith("const ")
            || head.startsWith("let ") || head.startsWith("var ") || head.startsWith("class ")) return "js";
        return "txt";
    }

    private Button makeBtn(String text) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextSize(13);
        b.setPadding(dp(4), 0, dp(4), 0);
        b.setMinWidth(0); b.setMinimumWidth(0);
        b.setMinHeight(dp(40)); b.setMinimumHeight(dp(40));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2, dp(40));
        p.setMargins(dp(2), 0, dp(2), 0);
        b.setLayoutParams(p);
        allBtns.add(b);
        return b;
    }

    private EditText makeInput(String hint) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setSingleLine(true);
        e.setTextSize(14);
        e.setPadding(dp(11), 0, dp(11), 0);
        return e;
    }

    private LinearLayout.LayoutParams lp(int w, int h) {
        return new LinearLayout.LayoutParams(w, h);
    }

    private LinearLayout.LayoutParams weight(float w) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, dp(40), w);
        p.setMargins(dp(2), 0, dp(2), 0);
        return p;
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }

    private void toast(String msg) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
    }
}
