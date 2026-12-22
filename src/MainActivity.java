package com.butterflugel.pocketpad;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.InputMethodManager;
import android.webkit.WebView;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

public class MainActivity extends Activity {

    private static final int REQ_OPEN = 1;
    private static final int REQ_SAVE = 2;
    private static final int MAX_FILE = 5 * 1024 * 1024;

    // palette
    private int cBg, cSurface, cSurface2, cBorder, cText, cMuted, cAccent, cAccentInk, cAmber, cRed, cDangerBg;

    private boolean dark = false;
    private boolean previewOpen = false;
    private boolean findOpen = false;
    private boolean wrapDefault = true;

    private LinearLayout root;
    private LinearLayout tabStrip;
    private HorizontalScrollView tabScroll;
    private LinearLayout actionBar;
    private LinearLayout findBar;
    private EditText editor;
    private WebView preview;
    private FrameLayout content;
    private TextView posText, statsText, wrapFoot;
    private EditText findInput, replaceInput;
    private TextView findCount;
    private Button themeBtn;

    private final List<Doc> docs = new ArrayList<>();
    private Doc active = null;
    private int nextId = 1;
    private int matchIndex = -1;
    private final List<Integer> matches = new ArrayList<>();
    private String lowerCache = null;

    private SharedPreferences prefs;

    // ---------- model ----------
    static class Doc {
        int id;
        String name;
        String content;
        boolean dirty;
        String format;
        boolean wrap;
        int selStart, selEnd, scrollTop;
        Uri uri;
        Doc(int id, String name, String content, boolean dirty, String format) {
            this.id = id; this.name = name; this.content = content;
            this.dirty = dirty; this.format = format; this.wrap = true;
        }
    }

    // ---------- lifecycle ----------
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = getSharedPreferences("pocketpad", MODE_PRIVATE);
        dark = prefs.getBoolean("dark", false);
        wrapDefault = prefs.getBoolean("wrap", true);

        buildUi();
        applyTheme();
        addDoc(newDoc("untitled.txt", "", false, "txt"));
        editor.requestFocus();
    }

    @Override
    public void onBackPressed() {
        if (previewOpen) { closePreview(); return; }
        if (findOpen) { closeFind(); return; }
        super.onBackPressed();
    }

    // ---------- UI construction ----------
    private void buildUi() {
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);

        // tab strip
        tabScroll = new HorizontalScrollView(this);
        tabScroll.setHorizontalScrollBarEnabled(false);
        tabStrip = new LinearLayout(this);
        tabStrip.setOrientation(LinearLayout.HORIZONTAL);
        tabStrip.setPadding(dp(6), dp(6), dp(6), 0);
        tabScroll.addView(tabStrip, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(tabScroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // action bar
        actionBar = new LinearLayout(this);
        actionBar.setOrientation(LinearLayout.HORIZONTAL);
        actionBar.setPadding(dp(8), dp(6), dp(8), dp(6));
        actionBar.setGravity(Gravity.CENTER_VERTICAL);

        Button homeBtn = makeBtn("Home");
        Button endBtn = makeBtn("End");
        Button openBtn = makeBtn("Open");
        Button saveBtn = makeBtn("Save");
        Button prevBtn = makeBtn("Preview");
        themeBtn = makeBtn("Night");
        Button menuBtn = makeBtn("⋮");
        menuBtn.setTextSize(18);

        actionBar.addView(homeBtn, weight(1f));
        actionBar.addView(endBtn, weight(1f));
        actionBar.addView(openBtn, weight(1f));
        actionBar.addView(saveBtn, weight(1f));
        actionBar.addView(prevBtn, weight(1.6f));
        actionBar.addView(themeBtn, weight(1f));
        actionBar.addView(menuBtn, new LinearLayout.LayoutParams(dp(40), dp(38)));
        root.addView(actionBar, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // find bar (hidden by default)
        findBar = new LinearLayout(this);
        findBar.setOrientation(LinearLayout.VERTICAL);
        findBar.setPadding(dp(8), dp(6), dp(8), dp(6));
        findBar.setVisibility(View.GONE);

        LinearLayout findRow = new LinearLayout(this);
        findRow.setOrientation(LinearLayout.HORIZONTAL);
        findInput = makeInput("Find");
        findInput.setLayoutParams(new LinearLayout.LayoutParams(0, dp(38), 1f));
        findCount = new TextView(this);
        findCount.setTextSize(12);
        findCount.setGravity(Gravity.CENTER);
        findCount.setPadding(dp(6), 0, dp(6), 0);
        Button prevM = makeSmall("↑");
        Button nextM = makeSmall("↓");
        Button closeF = makeSmall("×");
        findRow.addView(findInput);
        findRow.addView(findCount, new LinearLayout.LayoutParams(dp(60), dp(38)));
        findRow.addView(prevM);
        findRow.addView(nextM);
        findRow.addView(closeF);
        findBar.addView(findRow);

        LinearLayout repRow = new LinearLayout(this);
        repRow.setOrientation(LinearLayout.HORIZONTAL);
        repRow.setPadding(0, dp(4), 0, 0);
        replaceInput = makeInput("Replace with");
        replaceInput.setLayoutParams(new LinearLayout.LayoutParams(0, dp(38), 1f));
        Button repBtn = makeSmall("Replace");
        Button repAllBtn = makeSmall("All");
        repRow.addView(replaceInput);
        repRow.addView(repBtn);
        repRow.addView(repAllBtn);
        findBar.addView(repRow);
        root.addView(findBar, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // content
        content = new FrameLayout(this);
        editor = new EditText(this);
        editor.setInputType(InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        editor.setTypeface(Typeface.MONOSPACE);
        editor.setTextSize(14);
        editor.setGravity(Gravity.TOP | Gravity.START);
        editor.setPadding(dp(14), dp(14), dp(14), dp(40));
        editor.setHorizontallyScrolling(false);
        editor.setBackgroundColor(0x00000000);

        preview = new WebView(this);
        preview.setVisibility(View.GONE);

        content.addView(editor, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        content.addView(preview, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        root.addView(content, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        // status bar
        LinearLayout status = new LinearLayout(this);
        status.setOrientation(LinearLayout.HORIZONTAL);
        status.setPadding(dp(12), dp(6), dp(12), dp(6));
        posText = new TextView(this);
        posText.setTextSize(12);
        statsText = new TextView(this);
        statsText.setTextSize(12);
        statsText.setPadding(dp(12), 0, 0, 0);
        wrapFoot = new TextView(this);
        wrapFoot.setTextSize(12);
        wrapFoot.setGravity(Gravity.END);
        status.addView(posText);
        status.addView(statsText);
        status.addView(wrapFoot, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        root.addView(status, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        setContentView(root);

        // listeners
        homeBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { editor.setSelection(0); editor.scrollTo(0, 0); updatePos(); }
        });
        endBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                int n = editor.getText().length();
                editor.setSelection(n);
                editor.scrollTo(0, editor.getScrollY() + 9999);
                updatePos();
            }
        });
        openBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { pickOpen(); }
        });
        saveBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { saveDoc(); }
        });
        prevBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { openPreview(); }
        });
        themeBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { toggleTheme(); }
        });
        menuBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showMenu(v); }
        });

        prevM.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { stepMatch(-1); }
        });
        nextM.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { stepMatch(1); }
        });
        closeF.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { closeFind(); }
        });
        repBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { replaceOne(); }
        });
        repAllBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { replaceAll(); }
        });

        findInput.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {
                computeMatches(true);
            }
            @Override public void afterTextChanged(Editable s) {}
        });

        editor.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {
                lowerCache = null;
                onEditorChanged();
            }
            @Override public void afterTextChanged(Editable s) {}
        });
        editor.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { updatePos(); }
        });
        editor.setOnKeyListener(new View.OnKeyListener() {
            @Override public boolean onKey(View v, int code, android.view.KeyEvent e) {
                if (e.getAction() == android.view.KeyEvent.ACTION_DOWN
                        && code == android.view.KeyEvent.KEYCODE_TAB) {
                    handleTab(e.isShiftPressed());
                    return true;
                }
                return false;
            }
        });
    }

    // ---------- doc management ----------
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
    }

    private void syncActive() {
        if (active == null) return;
        active.content = editor.getText().toString();
        active.selStart = editor.getSelectionStart();
        active.selEnd = editor.getSelectionEnd();
        active.scrollTop = editor.getScrollY();
    }

    private void loadActive() {
        editor.setText(active.content);
        lowerCache = null;
        editor.setHorizontallyScrolling(!active.wrap);
        editor.setSelection(Math.min(active.selStart, active.content.length()),
                Math.min(active.selEnd, active.content.length()));
        editor.scrollTo(0, active.scrollTop);
        renderTabs();
        updatePos();
        updateStats();
    }

    private void switchDoc(Doc d) {
        if (d == active) return;
        syncActive();
        active = d;
        loadActive();
    }

    private void closeDoc(Doc d) {
        if (d == active) syncActive();
        if (d.dirty && d.content != null && d.content.length() > 0) {
            confirm("Close " + d.name, "This document has unsaved changes. Close it anyway?", "Close",
                    new Runnable() { @Override public void run() { doClose(d); } });
            return;
        }
        doClose(d);
    }

    private void doClose(Doc d) {
        int idx = docs.indexOf(d);
        boolean wasActive = d == active;
        docs.remove(d);
        if (docs.isEmpty()) {
            Doc fresh = newDoc("untitled.txt", "", false, "txt");
            docs.add(fresh);
            active = fresh;
            loadActive();
            return;
        }
        if (wasActive) {
            active = docs.get(Math.min(idx, docs.size() - 1));
            loadActive();
        } else {
            renderTabs();
        }
    }

    private void renderTabs() {
        tabStrip.removeAllViews();
        for (final Doc d : docs) {
            LinearLayout tab = new LinearLayout(this);
            tab.setOrientation(LinearLayout.HORIZONTAL);
            tab.setGravity(Gravity.CENTER_VERTICAL);
            tab.setPadding(dp(10), dp(6), dp(4), dp(6));
            tab.setBackgroundColor(d == active ? cSurface : cBg);

            TextView dot = new TextView(this);
            dot.setText(d.dirty ? "•" : "");
            dot.setTextColor(cAmber);
            dot.setTextSize(14);
            dot.setPadding(0, 0, dp(4), 0);

            TextView label = new TextView(this);
            label.setText(d.name);
            label.setTextSize(13);
            label.setTextColor(d == active ? cText : cMuted);
            label.setSingleLine(true);
            label.setMaxWidth(dp(140));

            Button close = new Button(this);
            close.setText("×");
            close.setTextSize(14);
            close.setPadding(0, 0, 0, 0);
            close.setMinWidth(0);
            close.setMinimumWidth(0);
            close.setMinHeight(0);
            close.setMinimumHeight(0);
            close.setBackgroundColor(0x00000000);
            close.setTextColor(cMuted);

            tab.addView(dot);
            tab.addView(label);
            tab.addView(close, new LinearLayout.LayoutParams(dp(28), dp(28)));

            tab.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { switchDoc(d); }
            });
            close.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { closeDoc(d); }
            });

            tabStrip.addView(tab, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }

        // + button
        Button plus = new Button(this);
        plus.setText("+");
        plus.setTextSize(18);
        plus.setPadding(0, 0, 0, 0);
        plus.setMinWidth(0);
        plus.setMinimumWidth(0);
        plus.setBackgroundColor(0x00000000);
        plus.setTextColor(cMuted);
        plus.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                String name = "untitled.txt";
                int n = 2;
                while (hasName(name)) { name = "untitled-" + n + ".txt"; n++; }
                addDoc(newDoc(name, "", false, "txt"));
            }
        });
        tabStrip.addView(plus, new LinearLayout.LayoutParams(dp(38), dp(38)));

        updateWrapFoot();
    }

    private boolean hasName(String name) {
        for (Doc d : docs) if (d.name.equals(name)) return true;
        return false;
    }

    private String uniqueName(String base, String ext) {
        String name = base + "." + ext;
        int n = 2;
        while (hasName(name)) { name = base + "-" + n + "." + ext; n++; }
        return name;
    }

    // ---------- editor events ----------
    private void onEditorChanged() {
        if (active == null) return;
        if (!active.dirty) {
            active.dirty = true;
            renderTabs();
        }
        updatePos();
        updateStats();
        if (findOpen) computeMatches(false);
    }

    private void updatePos() {
        if (active == null) return;
        int cursor = editor.getSelectionStart();
        if (cursor < 0) cursor = 0;
        int line = 1;
        for (int i = 0; i < cursor && i < editor.getText().length(); i++) {
            if (editor.getText().charAt(i) == '\n') line++;
        }
        int lineStart = editor.getText().toString().lastIndexOf('\n', cursor - 1) + 1;
        posText.setText("Ln " + line + ", Col " + (cursor - lineStart + 1));
    }

    private void updateStats() {
        String t = editor.getText().toString();
        int lines = t.length() == 0 ? 0 : 1;
        for (int i = 0; i < t.length(); i++) if (t.charAt(i) == '\n') lines++;
        statsText.setText(lines + (lines == 1 ? " line" : " lines") + " · " + t.length() + " chars");
    }

    private void updateWrapFoot() {
        if (active == null) return;
        wrapFoot.setText(active.wrap ? "Wrap on" : "Wrap off");
    }

    private void handleTab(boolean shift) {
        int start = editor.getSelectionStart();
        int end = editor.getSelectionEnd();
        String text = editor.getText().toString();
        if (start == end && !shift) {
            editor.getText().replace(start, end, "  ");
            return;
        }
        int lineStart = text.lastIndexOf('\n', start - 1) + 1;
        String block = text.substring(lineStart, end);
        String changed;
        if (shift) {
            changed = block.replaceAll("(?m)^ {1,2}", "");
        } else {
            changed = block.replaceAll("(?m)^", "  ");
        }
        editor.getText().replace(lineStart, end, changed);
        editor.setSelection(lineStart + changed.length());
    }

    // ---------- theme ----------
    private void toggleTheme() {
        dark = !dark;
        prefs.edit().putBoolean("dark", dark).apply();
        applyTheme();
        renderTabs();
    }

    private void applyTheme() {
        if (dark) {
            cBg = 0xFF0F1116; cSurface = 0xFF161922; cSurface2 = 0xFF1C202B;
            cBorder = 0xFF272C38; cText = 0xFFE7E9F0; cMuted = 0xFF8F97AB;
            cAccent = 0xFF4C8DFF; cAccentInk = 0xFF0A1220; cAmber = 0xFFE2C08D;
            cRed = 0xFFF47067; cDangerBg = 0x1AF47067;
        } else {
            cBg = 0xFFF4F6F9; cSurface = 0xFFFFFFFF; cSurface2 = 0xFFECEFF4;
            cBorder = 0xFFD7DCE6; cText = 0xFF171A21; cMuted = 0xFF667085;
            cAccent = 0xFF2563EB; cAccentInk = 0xFFFFFFFF; cAmber = 0xFFB7791F;
            cRed = 0xFFD92D20; cDangerBg = 0x14D92D20;
        }
        root.setBackgroundColor(cBg);
        tabScroll.setBackgroundColor(cBg);
        actionBar.setBackgroundColor(cSurface);
        findBar.setBackgroundColor(cSurface);
        editor.setBackgroundColor(cBg);
        editor.setTextColor(cText);
        posText.setTextColor(cMuted);
        statsText.setTextColor(cMuted);
        wrapFoot.setTextColor(cMuted);
        findInput.setBackgroundColor(cSurface2);
        findInput.setTextColor(cText);
        replaceInput.setBackgroundColor(cSurface2);
        replaceInput.setTextColor(cText);
        findCount.setTextColor(cMuted);
        themeBtn.setText(dark ? "Day" : "Night");
        if (active != null) {
            editor.setHorizontallyScrolling(!active.wrap);
        }
    }

    // ---------- file I/O ----------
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
                OutputStream out = getContentResolver().openOutputStream(active.uri, "wt");
                out.write(active.content.getBytes(StandardCharsets.UTF_8));
                out.close();
                active.dirty = false;
                renderTabs();
                toast("Saved " + active.name);
                return;
            } catch (Exception e) {
                active.uri = null;
            }
        }
        Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType(mimeFor(active.format));
        i.putExtra(Intent.EXTRA_TITLE, active.name);
        startActivityForResult(i, REQ_SAVE);
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (res != RESULT_OK || data == null) return;

        if (req == REQ_OPEN) {
            List<Uri> uris = new ArrayList<>();
            if (data.getClipData() != null) {
                for (int k = 0; k < data.getClipData().getItemCount(); k++) {
                    uris.add(data.getClipData().getItemAt(k).getUri());
                }
            } else if (data.getData() != null) {
                uris.add(data.getData());
            }
            for (Uri uri : uris) openUri(uri);
        } else if (req == REQ_SAVE) {
            Uri uri = data.getData();
            if (uri == null || active == null) return;
            try {
                OutputStream out = getContentResolver().openOutputStream(uri, "wt");
                out.write(active.content.getBytes(StandardCharsets.UTF_8));
                out.close();
                active.uri = uri;
                String name = uri.getLastPathSegment();
                if (name != null) {
                    active.name = name;
                    String fmt = formatFromExt(extOf(name));
                    if (fmt != null) active.format = fmt;
                }
                active.dirty = false;
                renderTabs();
                toast("Saved " + active.name);
            } catch (Exception e) {
                toast("Save failed");
            }
        }
    }

    private void openUri(Uri uri) {
        try {
            getContentResolver().takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
        } catch (Exception ignored) {}
        try {
            InputStream in = getContentResolver().openInputStream(uri);
            byte[] buf = new byte[8192];
            StringBuilder sb = new StringBuilder();
            int n;
            int total = 0;
            while ((n = in.read(buf)) > 0) {
                total += n;
                if (total > MAX_FILE) { in.close(); toast("File too large (max 5MB)"); return; }
                sb.append(new String(buf, 0, n, StandardCharsets.UTF_8));
            }
            in.close();
            String text = sb.toString();
            if (text.indexOf('\0') >= 0) { toast("Looks binary"); return; }
            String name = uri.getLastPathSegment();
            if (name == null) name = uniqueName("untitled", "txt");
            if (hasName(name)) name = uniqueName(name.replaceAll("\\.[^.]+$", ""), extOf(name));
            String format = detectFormat(name, text);
            if (extOf(name) == null || extOf(name).isEmpty()) name = name + "." + format;
            Doc d = newDoc(name, text, false, format);
            d.uri = uri;
            d.wrap = wrapDefault;
            addDoc(d);
            toast("Opened " + name);
        } catch (Exception e) {
            toast("Could not open file");
        }
    }

    // ---------- preview ----------
    private void openPreview() {
        if (active == null) return;
        syncActive();
        preview.loadDataWithBaseURL(null, active.content, "text/html", "UTF-8", null);
        preview.setVisibility(View.VISIBLE);
        editor.setVisibility(View.GONE);
        previewOpen = true;
    }

    private void closePreview() {
        preview.setVisibility(View.GONE);
        editor.setVisibility(View.VISIBLE);
        previewOpen = false;
        editor.requestFocus();
    }

    // ---------- find / replace ----------
    private void openFind() {
        findOpen = true;
        findBar.setVisibility(View.VISIBLE);
        String sel = editor.getText().toString();
        int s = editor.getSelectionStart(), e = editor.getSelectionEnd();
        if (e > s && !sel.substring(s, e).contains("\n")) {
            findInput.setText(sel.substring(s, e));
        }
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
        if (q.length() > 0) {
            String text = editor.getText().toString();
            if (lowerCache == null) lowerCache = text.toLowerCase();
            String needle = q.toLowerCase();
            int at = lowerCache.indexOf(needle);
            while (at >= 0) {
                matches.add(at);
                at = lowerCache.indexOf(needle, at + Math.max(needle.length(), 1));
            }
        }
        if (jump && !matches.isEmpty()) {
            matchIndex = 0;
            int cur = editor.getSelectionStart();
            for (int i = 0; i < matches.size(); i++) {
                if (matches.get(i) >= cur) { matchIndex = i; break; }
            }
            showMatch();
        } else {
            matchIndex = -1;
            updateFindCount();
        }
    }

    private void updateFindCount() {
        findCount.setText((matchIndex + 1) + " / " + matches.size());
    }

    private void showMatch() {
        if (matchIndex < 0 || matchIndex >= matches.size()) { updateFindCount(); return; }
        int start = matches.get(matchIndex);
        int len = findInput.getText().length();
        editor.setSelection(start, Math.min(start + len, editor.getText().length()));
        updateFindCount();
        updatePos();
    }

    private void stepMatch(int dir) {
        if (matches.isEmpty()) { computeMatches(true); return; }
        if (matchIndex < 0) matchIndex = dir > 0 ? 0 : matches.size() - 1;
        else matchIndex = (matchIndex + dir + matches.size()) % matches.size();
        showMatch();
    }

    private void replaceOne() {
        if (matchIndex < 0 || matches.isEmpty()) return;
        int start = matches.get(matchIndex);
        int len = findInput.getText().length();
        String rep = replaceInput.getText().toString();
        editor.getText().replace(start, Math.min(start + len, editor.getText().length()), rep);
        lowerCache = null;
        computeMatches(false);
        if (!matches.isEmpty()) {
            matchIndex = Math.min(matchIndex, matches.size() - 1);
            showMatch();
        } else {
            updateFindCount();
            toast("No more matches");
        }
    }

    private void replaceAll() {
        String q = findInput.getText().toString();
        if (q.length() == 0) return;
        computeMatches(false);
        if (matches.isEmpty()) { toast("No matches"); return; }
        String text = editor.getText().toString();
        String rep = replaceInput.getText().toString();
        String lower = text.toLowerCase();
        String needle = q.toLowerCase();
        StringBuilder sb = new StringBuilder();
        int last = 0, at = lower.indexOf(needle);
        int count = 0;
        while (at >= 0) {
            sb.append(text, last, at);
            sb.append(rep);
            last = at + needle.length();
            at = lower.indexOf(needle, at + needle.length());
            count++;
        }
        sb.append(text, last, text.length());
        editor.setText(sb.toString());
        lowerCache = null;
        computeMatches(false);
        toast("Replaced " + count + (count == 1 ? " match" : " matches"));
    }

    // ---------- overflow menu ----------
    private void showMenu(View anchor) {
        if (active == null) return;
        syncActive();
        PopupMenu pm = new PopupMenu(this, anchor);
        Menu m = pm.getMenu();
        m.add(0, 1, 0, "Rename");
        m.add(0, 2, 0, "Find & replace");
        m.add(0, 3, 0, (active.wrap ? "Word wrap: On" : "Word wrap: Off"));
        m.add(0, 4, 0, "Format: " + active.format.toUpperCase());
        m.add(0, 5, 0, "Duplicate");
        m.add(0, 6, 0, "Copy all");
        m.add(0, 7, 0, "Clear");
        m.add(0, 8, 0, "Close document");

        pm.setOnMenuItemClickListener(new PopupMenu.OnMenuItemClickListener() {
            @Override public boolean onMenuItemClick(MenuItem item) {
                switch (item.getItemId()) {
                    case 1: renameDoc(); return true;
                    case 2: openFind(); return true;
                    case 3: active.wrap = !active.wrap; editor.setHorizontallyScrolling(!active.wrap); renderTabs(); updateWrapFoot(); return true;
                    case 4: pickFormat(); return true;
                    case 5: duplicateDoc(); return true;
                    case 6: copyAll(); return true;
                    case 7: clearDoc(); return true;
                    case 8: closeDoc(active); return true;
                }
                return false;
            }
        });
        pm.show();
    }

    private void renameDoc() {
        final EditText input = new EditText(this);
        input.setText(active.name);
        input.setSingleLine(true);
        AlertDialog d = new AlertDialog.Builder(this)
                .setTitle("Rename document")
                .setView(input)
                .setPositiveButton("Rename", new android.content.DialogInterface.OnClickListener() {
                    @Override public void onClick(android.content.DialogInterface di, int w) {
                        String name = input.getText().toString().trim().replaceAll("[\\\\/:*?\"<>|]", "-");
                        if (name.isEmpty()) return;
                        if (hasName(name) && !name.equals(active.name)) { toast("Name already used"); return; }
                        active.name = name;
                        String fmt = formatFromExt(extOf(name));
                        if (fmt != null) active.format = fmt;
                        active.dirty = true;
                        renderTabs();
                    }
                })
                .setNegativeButton("Cancel", null)
                .create();
        d.show();
    }

    private void pickFormat() {
        final String[] fmts = {"txt", "html", "css", "js", "json", "md"};
        AlertDialog d = new AlertDialog.Builder(this)
                .setTitle("Document format")
                .setItems(fmts, new android.content.DialogInterface.OnClickListener() {
                    @Override public void onClick(android.content.DialogInterface di, int which) {
                        String f = fmts[which];
                        String base = active.name.replaceAll("\\.[^.]+$", "");
                        String name = base + "." + f;
                        if (hasName(name) && !name.equals(active.name)) { toast("Name already used"); return; }
                        active.name = name;
                        active.format = f;
                        active.dirty = true;
                        renderTabs();
                    }
                })
                .create();
        d.show();
    }

    private void duplicateDoc() {
        syncActive();
        String base = active.name.replaceAll("\\.[^.]+$", "") + "-copy";
        String ext = extOf(active.name);
        if (ext == null || ext.isEmpty()) ext = active.format;
        Doc copy = newDoc(uniqueName(base, ext), active.content, true, active.format);
        copy.wrap = active.wrap;
        addDoc(copy);
        toast("Duplicated");
    }

    private void copyAll() {
        android.content.ClipboardManager cm =
                (android.content.ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        cm.setPrimaryClip(android.content.ClipData.newPlainText("PocketPad", editor.getText().toString()));
        toast("Copied");
    }

    private void clearDoc() {
        if (editor.getText().length() == 0) return;
        confirm("Clear " + active.name, "Delete all text in this document?", "Clear",
                new Runnable() {
                    @Override public void run() {
                        editor.setText("");
                        updateStats();
                        updatePos();
                    }
                });
    }

    // ---------- helpers ----------
    private void confirm(String title, String text, String okLabel, final Runnable onOk) {
        new AlertDialog.Builder(this)
                .setTitle(title)
                .setMessage(text)
                .setPositiveButton(okLabel, new android.content.DialogInterface.OnClickListener() {
                    @Override public void onClick(android.content.DialogInterface d, int w) { onOk.run(); }
                })
                .setNegativeButton("Cancel", null)
                .show();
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
        if (head.startsWith("<!doctype html") || head.startsWith("<!DOCTYPE html")
                || head.startsWith("<html")) return "html";
        if (head.startsWith("{") || head.startsWith("[")) {
            try { new org.json.JSONObject(head); return "json"; } catch (Exception e) {}
        }
        if (head.startsWith("#") || head.startsWith("```")) return "md";
        if (head.startsWith("import ") || head.startsWith("function ")
                || head.startsWith("const ") || head.startsWith("let ")
                || head.startsWith("var ") || head.startsWith("class ")) return "js";
        return "txt";
    }

    private Button makeBtn(String text) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextSize(13);
        b.setPadding(dp(4), 0, dp(4), 0);
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setMinHeight(dp(38));
        b.setMinimumHeight(dp(38));
        return b;
    }

    private Button makeSmall(String text) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextSize(12);
        b.setPadding(dp(6), 0, dp(6), 0);
        b.setMinWidth(dp(36));
        b.setMinimumWidth(dp(36));
        b.setMinHeight(dp(38));
        b.setMinimumHeight(dp(38));
        return b;
    }

    private EditText makeInput(String hint) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setSingleLine(true);
        e.setTextSize(14);
        e.setPadding(dp(10), 0, dp(10), 0);
        e.setMinHeight(dp(38));
        e.setMinimumHeight(dp(38));
        return e;
    }

    private LinearLayout.LayoutParams weight(float w) {
        return new LinearLayout.LayoutParams(0, dp(38), w);
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }

    private void toast(String msg) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
    }
}
