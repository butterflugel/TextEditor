package com.butterflugel.pocketpad;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.*;
import android.content.res.Configuration;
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
import org.json.*;

public class MainActivity extends Activity {
    private static final int REQ_OPEN = 1;
    private static final int REQ_SAVE = 2;
    private static final int MAX_FILE = 5 * 1024 * 1024;
    private int cBg, cSurface, cSurface2, cBorder, cText, cMuted, cAccent, cAccentInk, cAmber, cRed, cKw, cStr, cCom, cNum, cTag;
    private boolean dark, previewOpen, findOpen, loading, highlighting;
    private boolean wrap = true, showLines = true, highlight = true;
    private int themeMode, fontSize = 14;
    private FrameLayout root;
    private LinearLayout mainCol, tabStrip, topBar, findBar, statusBar, drawer, rightPane, recentsBox, settingsBox, rightBox;
    private HorizontalScrollView tabScroll, hScroll;
    private ScrollView vScroll;
    private View scrim, tabDivider;
    private TextView titleText, posText, statsText, findCount;
    private EditorView editor;
    private EditText findInput, replaceInput;
    private WebView preview;
    private LinearLayout previewBox;
    private TextView previewTitle;
    private IconView previewBtn;
    private Button reloadBtn, closePreviewBtn;
    private final List<IconView> iconViews = new ArrayList<IconView>();
    private final List<Doc> docs = new ArrayList<Doc>();
    private Doc active;
    private int nextId = 1, matchIndex = -1;
    private final List<Integer> matches = new ArrayList<Integer>();
    private SharedPreferences prefs;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private Runnable highlightTask, saveTask, widthTask;

    static class Doc {
        int id; String name, content, type; boolean dirty;
        int selStart, selEnd, scrollY; Uri uri;
        Doc(int id, String name, String content, boolean dirty, String type) {
            this.id = id; this.name = name; this.content = content;
            this.dirty = dirty; this.type = type;
        }
    }

    class IconView extends View {
        final String kind;
        int color;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        IconView(String kind) {
            super(MainActivity.this);
            this.kind = kind;
            setClickable(true);
            iconViews.add(this);
        }
        protected void onDraw(Canvas canvas) {
            float cx = getWidth() / 2f, cy = getHeight() / 2f;
            float u = dp(1);
            paint.setColor(color);
            paint.setStrokeWidth(1.8f * u);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);
            if (kind.equals("menu")) {
                paint.setStyle(Paint.Style.STROKE);
                for (int i = -1; i <= 1; i++) canvas.drawLine(cx - 8 * u, cy + i * 5.5f * u, cx + 8 * u, cy + i * 5.5f * u, paint);
            } else if (kind.equals("search")) {
                paint.setStyle(Paint.Style.STROKE);
                canvas.drawCircle(cx - 2 * u, cy - 2 * u, 6.5f * u, paint);
                canvas.drawLine(cx + 2.8f * u, cy + 2.8f * u, cx + 8 * u, cy + 8 * u, paint);
            } else if (kind.equals("play")) {
                paint.setStyle(Paint.Style.FILL);
                Path p = new Path();
                p.moveTo(cx - 5 * u, cy - 8 * u);
                p.lineTo(cx + 8 * u, cy);
                p.lineTo(cx - 5 * u, cy + 8 * u);
                p.close();
                canvas.drawPath(p, paint);
            } else if (kind.equals("more")) {
                paint.setStyle(Paint.Style.FILL);
                for (int i = -1; i <= 1; i++) canvas.drawCircle(cx, cy + i * 6.5f * u, 1.9f * u, paint);
            }
        }
    }

    class EditorView extends EditText {
        private final Paint gutterPaint = new Paint();
        private final Paint numPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private boolean gutterDrag;
        EditorView(Context c) { super(c); }
        public boolean onTouchEvent(MotionEvent e) {
            if (showLines && vScroll != null && e.getX() < dp(46)) {
                if (e.getAction() == MotionEvent.ACTION_DOWN || e.getAction() == MotionEvent.ACTION_MOVE) {
                    gutterDrag = true;
                    if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                    int[] loc = new int[2];
                    vScroll.getLocationOnScreen(loc);
                    float rel = e.getRawY() - loc[1];
                    float ratio = Math.max(0f, Math.min(1f, rel / Math.max(1, vScroll.getHeight())));
                    int maxScroll = Math.max(0, getHeight() - vScroll.getHeight());
                    vScroll.scrollTo(0, (int) (ratio * maxScroll));
                    return true;
                }
                if (e.getAction() == MotionEvent.ACTION_UP || e.getAction() == MotionEvent.ACTION_CANCEL) {
                    gutterDrag = false;
                    return true;
                }
            }
            return super.onTouchEvent(e);
        }
        protected void onDraw(Canvas canvas) {
            if (showLines && getLayout() != null) {
                int gw = dp(46);
                Rect clip = canvas.getClipBounds();
                gutterPaint.setColor(cSurface);
                canvas.drawRect(clip.left, clip.top, gw, clip.bottom, gutterPaint);
                if (vScroll != null && getHeight() > vScroll.getHeight()) {
                    int viewH = vScroll.getHeight();
                    int contentH = getHeight();
                    int scrollY = vScroll.getScrollY();
                    float thumbH = Math.max(dp(36), (float) viewH * viewH / contentH);
                    float thumbTop = scrollY + (viewH - thumbH) * scrollY / Math.max(1, contentH - viewH);
                    gutterPaint.setColor((cAccent & 0x00FFFFFF) | 0x38000000);
                    canvas.drawRoundRect(new RectF(dp(3), thumbTop, gw - dp(3), thumbTop + thumbH), dp(8), dp(8), gutterPaint);
                }
                gutterPaint.setColor(cBorder);
                canvas.drawRect(gw - 1, clip.top, gw, clip.bottom, gutterPaint);
                numPaint.setColor(cMuted);
                numPaint.setTextSize(getTextSize() * 0.82f);
                numPaint.setTypeface(Typeface.MONOSPACE);
                numPaint.setTextAlign(Paint.Align.RIGHT);
                Layout layout = getLayout();
                int first = Math.max(0, layout.getLineForVertical(clip.top - getTotalPaddingTop()));
                int last = Math.min(layout.getLineCount() - 1, layout.getLineForVertical(clip.bottom - getTotalPaddingTop()));
                int lineNo = 0;
                for (int i = 0; i <= last; i++) {
                    boolean lineStart = i == 0 || getText().charAt(layout.getLineStart(i) - 1) == '\n';
                    if (lineStart) lineNo++;
                    if (i >= first && lineStart) {
                        float y = layout.getLineBaseline(i) + getTotalPaddingTop();
                        canvas.drawText(String.valueOf(lineNo), gw - dp(8), y, numPaint);
                    }
                }
            }
            super.onDraw(canvas);
        }
    }

    protected void onCreate(Bundle b) {
        super.onCreate(b);
        prefs = getSharedPreferences("texteditor", MODE_PRIVATE);
        themeMode = prefs.getInt("themeMode", 0);
        wrap = prefs.getBoolean("wrap", true);
        showLines = prefs.getBoolean("lines", true);
        highlight = prefs.getBoolean("highlight", true);
        fontSize = prefs.getInt("font", 14);
        dark = resolveDark();
        buildUi();
        applyTheme();
        if (!restoreSession()) addDoc(newDoc("untitled.txt", "", false));
        handleIntent(getIntent());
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

    public void onConfigurationChanged(Configuration c) {
        super.onConfigurationChanged(c);
        if (themeMode == 0) {
            dark = resolveDark();
            applyTheme();
            renderTabs();
            scheduleHighlight();
        }
    }

    public void onBackPressed() {
        if (previewOpen) { closePreview(); return; }
        if (drawer.getVisibility() == View.VISIBLE || rightPane.getVisibility() == View.VISIBLE) { closePanes(); return; }
        if (findOpen) { closeFind(); return; }
        super.onBackPressed();
    }

    private boolean resolveDark() {
        if (themeMode == 1) return false;
        if (themeMode == 2) return true;
        int night = getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        return night == Configuration.UI_MODE_NIGHT_YES;
    }

    private void handleIntent(Intent i) {
        if (i == null) return;
        String a = i.getAction();
        if (Intent.ACTION_VIEW.equals(a) || Intent.ACTION_EDIT.equals(a)) {
            if (i.getData() != null) openUri(i.getData());
        } else if (Intent.ACTION_SEND.equals(a)) {
            String t = i.getStringExtra(Intent.EXTRA_TEXT);
            if (t != null) addDoc(newDoc(uniqueName("shared", "txt"), t, true));
        }
    }

    private void buildUi() {
        root = new FrameLayout(this);
        mainCol = new LinearLayout(this);
        mainCol.setOrientation(LinearLayout.VERTICAL);
        topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        topBar.setPadding(dp(4), dp(4), dp(4), dp(4));
        IconView drawerBtn = new IconView("menu");
        titleText = new TextView(this);
        titleText.setTextSize(16);
        titleText.setTypeface(null, Typeface.BOLD);
        titleText.setSingleLine(true);
        titleText.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        titleText.setPadding(dp(6), 0, dp(6), 0);
        IconView searchBtn = new IconView("search");
        previewBtn = new IconView("play");
        IconView menuBtn = new IconView("more");
        topBar.addView(drawerBtn, new LinearLayout.LayoutParams(dp(44), dp(44)));
        topBar.addView(titleText, new LinearLayout.LayoutParams(0, -2, 1f));
        topBar.addView(searchBtn, new LinearLayout.LayoutParams(dp(44), dp(44)));
        topBar.addView(previewBtn, new LinearLayout.LayoutParams(dp(44), dp(44)));
        topBar.addView(menuBtn, new LinearLayout.LayoutParams(dp(44), dp(44)));
        mainCol.addView(topBar, lp(-1, -2));
        tabScroll = new HorizontalScrollView(this);
        tabScroll.setHorizontalScrollBarEnabled(false);
        tabStrip = new LinearLayout(this);
        tabStrip.setOrientation(LinearLayout.HORIZONTAL);
        tabStrip.setPadding(dp(8), dp(6), dp(8), dp(0));
        tabScroll.addView(tabStrip, lp(-2, -2));
        mainCol.addView(tabScroll, lp(-1, -2));
        tabDivider = new View(this);
        mainCol.addView(tabDivider, lp(-1, Math.max(1, dp(1))));
        findBar = new LinearLayout(this);
        findBar.setOrientation(LinearLayout.VERTICAL);
        findBar.setPadding(dp(8), dp(6), dp(8), dp(6));
        findBar.setVisibility(View.GONE);
        LinearLayout fr = new LinearLayout(this);
        findInput = makeInput("Find");
        findCount = new TextView(this);
        findCount.setTextSize(12);
        findCount.setGravity(Gravity.CENTER);
        Button prevM = smallBtn("↑"), nextM = smallBtn("↓"), closeF = smallBtn("×");
        fr.addView(findInput, new LinearLayout.LayoutParams(0, dp(40), 1f));
        fr.addView(findCount, new LinearLayout.LayoutParams(dp(56), dp(40)));
        fr.addView(prevM, new LinearLayout.LayoutParams(dp(42), dp(40)));
        fr.addView(nextM, new LinearLayout.LayoutParams(dp(42), dp(40)));
        fr.addView(closeF, new LinearLayout.LayoutParams(dp(42), dp(40)));
        findBar.addView(fr);
        LinearLayout rr = new LinearLayout(this);
        rr.setPadding(0, dp(5), 0, 0);
        replaceInput = makeInput("Replace with");
        Button repBtn = smallBtn("Replace"), repAllBtn = smallBtn("All");
        rr.addView(replaceInput, new LinearLayout.LayoutParams(0, dp(40), 1f));
        rr.addView(repBtn, new LinearLayout.LayoutParams(dp(86), dp(40)));
        rr.addView(repAllBtn, new LinearLayout.LayoutParams(dp(54), dp(40)));
        findBar.addView(rr);
        mainCol.addView(findBar, lp(-1, -2));
        editor = new EditorView(this);
        editor.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        editor.setTypeface(Typeface.MONOSPACE);
        editor.setTextSize(fontSize);
        editor.setLineSpacing(0, 1.3f);
        editor.setGravity(Gravity.TOP | Gravity.START);
        editor.setBackgroundColor(0);
        editor.setHorizontallyScrolling(false);
        applyEditorPadding();
        vScroll = new ScrollView(this);
        vScroll.setFillViewport(true);
        vScroll.setVerticalScrollBarEnabled(false);
        vScroll.addView(editor, new ScrollView.LayoutParams(-1, -2));
        vScroll.setOnScrollChangeListener((v, x, y, ox, oy) -> editor.invalidate());
        hScroll = new HorizontalScrollView(this);
        hScroll.setFillViewport(true);
        hScroll.setHorizontalScrollBarEnabled(true);
        hScroll.setScrollbarFadingEnabled(false);
        hScroll.addView(vScroll, new HorizontalScrollView.LayoutParams(-1, -1));
        mainCol.addView(hScroll, new LinearLayout.LayoutParams(-1, 0, 1f));
        statusBar = new LinearLayout(this);
        statusBar.setOrientation(LinearLayout.HORIZONTAL);
        statusBar.setPadding(dp(12), dp(6), dp(12), dp(6));
        posText = new TextView(this); posText.setTextSize(12);
        statsText = new TextView(this); statsText.setTextSize(12);
        statsText.setGravity(Gravity.END);
        statusBar.addView(posText, new LinearLayout.LayoutParams(0, -2, 1f));
        statusBar.addView(statsText);
        mainCol.addView(statusBar, lp(-1, -2));
        root.addView(mainCol, new FrameLayout.LayoutParams(-1, -1));
        scrim = new View(this);
        scrim.setBackgroundColor(0x66000000);
        scrim.setVisibility(View.GONE);
        root.addView(scrim, new FrameLayout.LayoutParams(-1, -1));
        drawer = makePane(Gravity.START);
        rightPane = makePane(Gravity.END);
        previewBox = new LinearLayout(this);
        previewBox.setOrientation(LinearLayout.VERTICAL);
        previewBox.setVisibility(View.GONE);
        LinearLayout pBar = new LinearLayout(this);
        pBar.setOrientation(LinearLayout.HORIZONTAL);
        pBar.setGravity(Gravity.CENTER_VERTICAL);
        pBar.setPadding(dp(14), dp(8), dp(10), dp(8));
        pBar.setTag("surface");
        previewTitle = new TextView(this);
        previewTitle.setTextSize(14);
        previewTitle.setTypeface(null, Typeface.BOLD);
        previewTitle.setSingleLine(true);
        previewTitle.setEllipsize(TextUtils.TruncateAt.END);
        reloadBtn = circleBtn("↻");
        closePreviewBtn = circleBtn("✕");
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(dp(42), dp(42));
        cp.setMargins(dp(8), 0, 0, 0);
        pBar.addView(previewTitle, new LinearLayout.LayoutParams(0, -2, 1f));
        pBar.addView(reloadBtn, cp);
        LinearLayout.LayoutParams cp2 = new LinearLayout.LayoutParams(dp(42), dp(42));
        cp2.setMargins(dp(8), 0, 0, 0);
        pBar.addView(closePreviewBtn, cp2);
        previewBox.addView(pBar, lp(-1, -2));
        preview = new WebView(this);
        WebSettings ws = preview.getSettings();
        ws.setJavaScriptEnabled(true);
        ws.setDomStorageEnabled(true);
        ws.setBuiltInZoomControls(true);
        ws.setDisplayZoomControls(false);
        ws.setAllowFileAccess(false);
        ws.setAllowContentAccess(false);
        previewBox.addView(preview, new LinearLayout.LayoutParams(-1, 0, 1f));
        root.addView(previewBox, new FrameLayout.LayoutParams(-1, -1));
        setContentView(root);
        drawerBtn.setOnClickListener(v -> openDrawer());
        menuBtn.setOnClickListener(v -> openRightPane());
        scrim.setOnClickListener(v -> closePanes());
        searchBtn.setOnClickListener(v -> { if (findOpen) closeFind(); else openFind(); });
        previewBtn.setOnClickListener(v -> openPreview());
        prevM.setOnClickListener(v -> stepMatch(-1));
        nextM.setOnClickListener(v -> stepMatch(1));
        closeF.setOnClickListener(v -> closeFind());
        repBtn.setOnClickListener(v -> replaceOne());
        repAllBtn.setOnClickListener(v -> replaceAll());
        reloadBtn.setOnClickListener(v -> loadPreview());
        closePreviewBtn.setOnClickListener(v -> closePreview());
        findInput.addTextChangedListener(new SimpleWatcher() {
            public void onTextChanged(CharSequence s, int a, int b, int c) { computeMatches(true); }
        });
        editor.addTextChangedListener(new TextWatcher() {
            private boolean newline;
            private int at;
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            public void onTextChanged(CharSequence s, int a, int b, int c) {
                newline = c == 1 && s.charAt(a) == '\n';
                at = a;
                if (!loading && !highlighting) onEditorChanged();
            }
            public void afterTextChanged(Editable s) {
                if (loading || highlighting || !newline) return;
                newline = false;
                String text = s.toString();
                int lineStart = text.lastIndexOf('\n', at - 1) + 1;
                String prev = text.substring(lineStart, at);
                String indent = prev.replaceAll("^(\\s*).*$", "$1");
                String trimmed = prev.trim();
                if (trimmed.endsWith("{") || trimmed.endsWith("(") || trimmed.endsWith("[")) indent += "  ";
                if (!indent.isEmpty()) {
                    loading = true;
                    s.insert(at + 1, indent);
                    loading = false;
                    editor.setSelection(at + 1 + indent.length());
                }
            }
        });
        editor.setOnClickListener(v -> updatePos());
        editor.setOnKeyListener((v, code, e) -> {
            if (e.getAction() == KeyEvent.ACTION_DOWN && code == KeyEvent.KEYCODE_TAB) {
                handleTab(e.isShiftPressed());
                return true;
            }
            return false;
        });
        vScroll.getViewTreeObserver().addOnGlobalLayoutListener(() -> {
            if (editor.getMinHeight() != vScroll.getHeight()) editor.setMinHeight(vScroll.getHeight());
        });
    }

    private LinearLayout makePane(int gravity) {
        LinearLayout pane = new LinearLayout(this);
        pane.setOrientation(LinearLayout.VERTICAL);
        pane.setVisibility(View.GONE);
        FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(dp(300), -1);
        p.gravity = gravity;
        root.addView(pane, p);
        return pane;
    }

    private ScrollView paneScroll(LinearLayout pane, LinearLayout inner) {
        pane.removeAllViews();
        ScrollView sv = new ScrollView(this);
        inner.setOrientation(LinearLayout.VERTICAL);
        inner.setPadding(dp(18), dp(22), dp(18), dp(22));
        sv.addView(inner);
        pane.addView(sv, new LinearLayout.LayoutParams(-1, -1));
        return sv;
    }

    abstract static class SimpleWatcher implements TextWatcher {
        public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
        public void afterTextChanged(Editable s) {}
    }

    private void applyEditorPadding() {
        editor.setPadding(showLines ? dp(56) : dp(14), dp(14), dp(14), dp(240));
    }

    private Doc newDoc(String name, String content, boolean dirty) {
        return new Doc(nextId++, name, content, dirty, detectType(name, content));
    }

    private void addDoc(Doc d) {
        syncActive();
        docs.add(d);
        active = d;
        loadActive();
        editor.requestFocus();
        scheduleSave();
    }

    private void syncActive() {
        if (active == null || editor == null) return;
        active.content = editor.getText().toString();
        active.selStart = Math.max(0, editor.getSelectionStart());
        active.selEnd = Math.max(0, editor.getSelectionEnd());
        active.scrollY = vScroll.getScrollY();
    }

    private void loadActive() {
        loading = true;
        editor.setText(active.content);
        int len = active.content.length();
        editor.setSelection(Math.min(active.selStart, len), Math.min(active.selEnd, len));
        loading = false;
        updateEditorWidth();
        vScroll.post(() -> vScroll.scrollTo(0, active.scrollY));
        renderTabs();
        updatePos();
        updateStats();
        scheduleHighlight();
    }

    private void switchDoc(Doc d) {
        if (d == active) return;
        syncActive();
        active = d;
        loadActive();
        scheduleSave();
    }

    private void closeDoc(Doc d) {
        if (d == active) syncActive();
        if (d.dirty && !d.content.isEmpty()) {
            new AlertDialog.Builder(this)
                .setTitle("Close " + d.name)
                .setMessage("This document has unsaved changes. Close it anyway?")
                .setPositiveButton("Close", (di, w) -> doClose(d))
                .setNegativeButton("Cancel", null)
                .show();
            return;
        }
        doClose(d);
    }

    private void doClose(Doc d) {
        int idx = docs.indexOf(d);
        boolean was = d == active;
        docs.remove(d);
        if (docs.isEmpty()) {
            Doc f = newDoc("untitled.txt", "", false);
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
        if (active == null) return;
        titleText.setText(active.name + (active.dirty ? "  ●" : ""));
        previewBtn.setVisibility(active.type.equals("html") ? View.VISIBLE : View.GONE);
        tabStrip.removeAllViews();
        for (final Doc d : docs) {
            LinearLayout tab = new LinearLayout(this);
            tab.setOrientation(LinearLayout.HORIZONTAL);
            tab.setGravity(Gravity.CENTER_VERTICAL);
            tab.setPadding(dp(11), dp(7), dp(3), dp(7));
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(d == active ? cBg : 0);
            bg.setCornerRadii(new float[]{dp(10), dp(10), dp(10), dp(10), 0, 0, 0, 0});
            if (d == active) bg.setStroke(dp(1), cBorder);
            tab.setBackground(bg);
            LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(-2, -2);
            tp.setMargins(0, 0, dp(4), 0);
            TextView dot = new TextView(this);
            dot.setText(d.dirty ? "● " : "");
            dot.setTextColor(cAmber);
            dot.setTextSize(8);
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
        plus.setTextSize(18);
        plus.setPadding(0, 0, 0, 0);
        plus.setMinWidth(0); plus.setMinimumWidth(0);
        plus.setBackgroundColor(0);
        plus.setTextColor(cMuted);
        plus.setOnClickListener(v -> addDoc(newDoc(uniqueName("untitled", "txt"), "", false)));
        tabStrip.addView(plus, new LinearLayout.LayoutParams(dp(40), dp(40)));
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
        boolean changed = false;
        if (!active.dirty) { active.dirty = true; changed = true; }
        if (active.uri == null && extOf(active.name).equals("txt")) {
            String t = detectType(active.name, editor.getText().toString());
            if (!t.equals(active.type)) {
                active.type = t;
                if (active.name.matches("untitled(-\\d+)\\.txt")) {
                    String renamed = uniqueName("untitled", t);
                    if (!renamed.equals(active.name)) active.name = renamed;
                }
                changed = true;
            }
        }
        if (changed) renderTabs();
        updatePos();
        updateStats();
        if (findOpen) computeMatches(false);
        scheduleHighlight();
        scheduleWidth();
        scheduleSave();
    }

    private void updatePos() {
        if (active == null) return;
        int cur = Math.min(Math.max(0, editor.getSelectionStart()), editor.getText().length());
        String t = editor.getText().toString();
        int line = 1;
        for (int i = 0; i < cur; i++) if (t.charAt(i) == '\n') line++;
        int ls = t.lastIndexOf('\n', cur - 1) + 1;
        posText.setText(active.type.toUpperCase() + "  ·  Ln " + line + ", Col " + (cur - ls + 1));
    }

    private void updateStats() {
        String t = editor.getText().toString();
        int lines = t.isEmpty() ? 0 : 1;
        for (int i = 0; i < t.length(); i++) if (t.charAt(i) == '\n') lines++;
        statsText.setText(lines + (lines == 1 ? " line" : " lines") + " · " + t.length() + " chars");
    }

    private void handleTab(boolean shift) {
        int start = editor.getSelectionStart(), end = editor.getSelectionEnd();
        String text = editor.getText().toString();
        if (start == end && !shift) { editor.getText().replace(start, end, "  "); return; }
        int ls = text.lastIndexOf('\n', start - 1) + 1;
        String block = text.substring(ls, end);
        String changed = shift ? block.replaceAll("(?m)^ {1,2}", "") : block.replaceAll("(?m)^", "  ");
        editor.getText().replace(ls, end, changed);
        editor.setSelection(ls, ls + changed.length());
    }

    private void scheduleWidth() {
        if (wrap) return;
        if (widthTask != null) handler.removeCallbacks(widthTask);
        widthTask = () -> updateEditorWidth();
        handler.postDelayed(widthTask, 300);
    }

    private void updateEditorWidth() {
        int viewport = hScroll.getWidth();
        if (viewport == 0) { hScroll.post(() -> updateEditorWidth()); return; }
        int width = viewport;
        if (!wrap) {
            Paint p = new Paint();
            p.setTypeface(Typeface.MONOSPACE);
            p.setTextSize(editor.getTextSize());
            float max = 0;
            for (String line : editor.getText().toString().split("\n", -1)) {
                max = Math.max(max, p.measureText(line));
            }
            width = Math.max(viewport, (int) max + editor.getPaddingLeft() + editor.getPaddingRight() + dp(24));
        }
        editor.setLayoutParams(new ScrollView.LayoutParams(width, -2));
        hScroll.setHorizontalScrollBarEnabled(!wrap);
    }

    private void scheduleHighlight() {
        if (highlightTask != null) handler.removeCallbacks(highlightTask);
        highlightTask = () -> applyHighlight();
        handler.postDelayed(highlightTask, 250);
    }

    private void applyHighlight() {
        if (active == null) return;
        Editable e = editor.getText();
        highlighting = true;
        ForegroundColorSpan[] old = e.getSpans(0, e.length(), ForegroundColorSpan.class);
        for (ForegroundColorSpan s : old) e.removeSpan(s);
        if (highlight && !active.type.equals("txt") && e.length() <= 80000) {
            String t = e.toString();
            if (active.type.equals("html")) {
                span(e, t, "<!--[\\s\\S]*?-->", cCom);
                span(e, t, "</?[a-zA-Z][^>\\s]*", cTag);
                span(e, t, "\\s[a-zA-Z-]+(?==)", cKw);
                span(e, t, "\"[^\"]*\"|'[^']*'", cStr);
            } else if (active.type.equals("css")) {
                span(e, t, "/\\*[\\s\\S]*?\\*/", cCom);
                span(e, t, "[.#]?[a-zA-Z][\\w-]*(?=\\s*\\{)", cTag);
                span(e, t, "[a-zA-Z-]+(?=\\s*:)", cKw);
                span(e, t, "\"[^\"]*\"|'[^']*'", cStr);
                span(e, t, "#[0-9a-fA-F]{3,8}\\b|\\b\\d+(\\.\\d+)?(px|em|rem|%|vh|vw|s|ms)?\\b", cNum);
            } else if (active.type.equals("md")) {
                span(e, t, "(?m)^#{1,6} .*$", cTag);
                span(e, t, "\\*\\*[^*]+\\*\\*|`[^`]+`", cStr);
                span(e, t, "\\[[^\\]]+\\]\\([^)]+\\)", cKw);
            } else {
                span(e, t, "/\\*[\\s\\S]*?\\*/", cCom);
                span(e, t, "\"(?:\\\\.|[^\"\\\\])*\"|'(?:\\\\.|[^'\\\\])*'|`(?:\\\\.|[^`\\\\])*`", cStr);
                span(e, t, "\\b(const|let|var|function|return|if|else|for|while|class|new|import|from|export|default|await|async|true|false|null|undefined|this)\\b", cKw);
                span(e, t, "\\b\\d+(\\.\\d+)?\\b", cNum);
                if (active.type.equals("json")) span(e, t, "\"[^\"]+\"(?=\\s*:)", cTag);
            }
        }
        highlighting = false;
    }

    private void span(Editable e, String t, String regex, int color) {
        Matcher m = Pattern.compile(regex).matcher(t);
        while (m.find()) e.setSpan(new ForegroundColorSpan(color), m.start(), m.end(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
    }

    private void applyTheme() {
        if (dark) {
            cBg = 0xFF0F1116; cSurface = 0xFF161922; cSurface2 = 0xFF1C202B; cBorder = 0xFF272C38;
            cText = 0xFFE7E9F0; cMuted = 0xFF8F97AB; cAccent = 0xFF4C8DFF; cAccentInk = 0xFF0A1220;
            cAmber = 0xFFE2C08D; cRed = 0xFFF47067; cKw = 0xFFC792EA; cStr = 0xFFC3E88D; cCom = 0xFF697098; cNum = 0xFFF78C6C; cTag = 0xFF82AAFF;
        } else {
            cBg = 0xFFF4F6F9; cSurface = 0xFFFFFFFF; cSurface2 = 0xFFECEFF4; cBorder = 0xFFD7DCE6;
            cText = 0xFF171A21; cMuted = 0xFF667085; cAccent = 0xFF2563EB; cAccentInk = 0xFFFFFFFF;
            cAmber = 0xFFB7791F; cRed = 0xFFD92D20; cKw = 0xFF7C3AED; cStr = 0xFF15803D; cCom = 0xFF94A3B8; cNum = 0xFFEA580C; cTag = 0xFF2563EB;
        }
        root.setBackgroundColor(cBg);
        mainCol.setBackgroundColor(cBg);
        topBar.setBackgroundColor(cSurface);
        tabScroll.setBackgroundColor(cSurface);
        tabDivider.setBackgroundColor(cBorder);
        findBar.setBackgroundColor(cSurface);
        statusBar.setBackgroundColor(cSurface);
        drawer.setBackgroundColor(cSurface);
        rightPane.setBackgroundColor(cSurface);
        previewBox.setBackgroundColor(cSurface);
        editor.setTextColor(cText);
        editor.setHintTextColor(cMuted);
        titleText.setTextColor(cText);
        previewTitle.setTextColor(cText);
        posText.setTextColor(cMuted);
        statsText.setTextColor(cMuted);
        findCount.setTextColor(cMuted);
        for (EditText in : new EditText[]{findInput, replaceInput}) {
            in.setBackground(round(cSurface2, cBorder, 9));
            in.setTextColor(cText);
            in.setHintTextColor(cMuted);
        }
        for (IconView iv : iconViews) {
            iv.color = iv.kind.equals("play") ? cAccent : cText;
            iv.invalidate();
        }
        GradientDrawable reloadBg = new GradientDrawable();
        reloadBg.setShape(GradientDrawable.OVAL);
        reloadBg.setColor(cSurface2);
        reloadBg.setStroke(dp(1), cBorder);
        reloadBtn.setBackground(reloadBg);
        reloadBtn.setTextColor(cText);
        GradientDrawable closeBg = new GradientDrawable();
        closeBg.setShape(GradientDrawable.OVAL);
        closeBg.setColor(cAccent);
        closePreviewBtn.setBackground(closeBg);
        closePreviewBtn.setTextColor(cAccentInk);
        recolorTree(drawer);
        recolorTree(rightPane);
        recolorTree(previewBox);
        recolorTree(findBar);
        getWindow().setStatusBarColor(cSurface);
        getWindow().setNavigationBarColor(cSurface);
        int flags = getWindow().getDecorView().getSystemUiVisibility();
        if (dark) flags &= ~View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
        else flags |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
        getWindow().getDecorView().setSystemUiVisibility(flags);
        editor.invalidate();
    }

    private void recolorTree(View v) {
        if (v instanceof TextView && !(v instanceof Button)) {
            ((TextView) v).setTextColor("muted".equals(v.getTag()) ? cMuted : cText);
        }
        if (v instanceof Button) {
            Button b = (Button) v;
            if (b != reloadBtn && b != closePreviewBtn) {
                b.setTextColor("danger".equals(b.getTag()) ? cRed : cText);
                if ("small".equals(b.getTag())) b.setBackground(round(cSurface2, cBorder, 9));
            }
        }
        if ("surface".equals(v.getTag())) v.setBackgroundColor(cSurface);
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) recolorTree(g.getChildAt(i));
        }
    }

    private GradientDrawable round(int fill, int stroke, int radius) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(dp(radius));
        g.setStroke(dp(1), stroke);
        return g;
    }

    private void openDrawer() {
        buildDrawer();
        rightPane.setVisibility(View.GONE);
        scrim.setVisibility(View.VISIBLE);
        drawer.setVisibility(View.VISIBLE);
        drawer.setTranslationX(-dp(300));
        drawer.animate().translationX(0).setDuration(200).start();
    }

    private void openRightPane() {
        if (active == null) return;
        syncActive();
        buildRightPane();
        drawer.setVisibility(View.GONE);
        scrim.setVisibility(View.VISIBLE);
        rightPane.setVisibility(View.VISIBLE);
        rightPane.setTranslationX(dp(300));
        rightPane.animate().translationX(0).setDuration(200).start();
    }

    private void closePanes() {
        if (drawer.getVisibility() == View.VISIBLE) {
            drawer.animate().translationX(-dp(300)).setDuration(180)
                .withEndAction(() -> drawer.setVisibility(View.GONE)).start();
        }
        if (rightPane.getVisibility() == View.VISIBLE) {
            rightPane.animate().translationX(dp(300)).setDuration(180)
                .withEndAction(() -> rightPane.setVisibility(View.GONE)).start();
        }
        scrim.setVisibility(View.GONE);
    }

    private void buildDrawer() {
        LinearLayout inner = new LinearLayout(this);
        paneScroll(drawer, inner);
        TextView appName = new TextView(this);
        appName.setText("Text Editor");
        appName.setTextSize(20);
        appName.setTypeface(null, Typeface.BOLD);
        inner.addView(appName);
        inner.addView(sectionLabel("DOCUMENT"));
        Button newBtn = paneRow("New document");
        Button openBtn = paneRow("Open file");
        Button saveBtn = paneRow("Save");
        Button saveAsBtn = paneRow("Save as");
        inner.addView(newBtn);
        inner.addView(openBtn);
        inner.addView(saveBtn);
        inner.addView(saveAsBtn);
        newBtn.setOnClickListener(v -> { closePanes(); addDoc(newDoc(uniqueName("untitled", "txt"), "", false)); });
        openBtn.setOnClickListener(v -> { closePanes(); pickOpen(); });
        saveBtn.setOnClickListener(v -> { closePanes(); saveDoc(false); });
        saveAsBtn.setOnClickListener(v -> { closePanes(); saveDoc(true); });
        inner.addView(sectionLabel("RECENT"));
        recentsBox = new LinearLayout(this);
        recentsBox.setOrientation(LinearLayout.VERTICAL);
        inner.addView(recentsBox);
        List<String[]> recents = loadRecents();
        if (recents.isEmpty()) {
            TextView empty = new TextView(this);
            empty.setText("Files you open will appear here");
            empty.setTextSize(13);
            empty.setTag("muted");
            empty.setPadding(0, dp(6), 0, dp(6));
            recentsBox.addView(empty);
        }
        for (final String[] r : recents) {
            Button b = paneRow(r[1]);
            b.setOnClickListener(v -> { closePanes(); openUri(Uri.parse(r[0])); });
            recentsBox.addView(b);
        }
        if (!recents.isEmpty()) {
            Button clearHist = paneRow("Clear history");
            clearHist.setTag("danger");
            clearHist.setOnClickListener(v -> {
                new AlertDialog.Builder(this)
                    .setTitle("Clear history")
                    .setMessage("Remove all recent files from this list? Open documents are not affected.")
                    .setPositiveButton("Clear", (di, w) -> {
                        prefs.edit().remove("recents").apply();
                        buildDrawer();
                    })
                    .setNegativeButton("Cancel", null)
                    .show();
            });
            inner.addView(clearHist);
        }
        inner.addView(sectionLabel("SETTINGS"));
        settingsBox = new LinearLayout(this);
        settingsBox.setOrientation(LinearLayout.VERTICAL);
        inner.addView(settingsBox);
        String themeName = themeMode == 0 ? "System" : themeMode == 1 ? "Day" : "Night";
        settingsBox.addView(settingRow("Theme", themeName, () -> {
            themeMode = (themeMode + 1) % 3;
            prefs.edit().putInt("themeMode", themeMode).apply();
            dark = resolveDark();
            applyTheme();
            renderTabs();
            scheduleHighlight();
            buildDrawer();
        }));
        settingsBox.addView(settingRow("Word wrap", wrap ? "On" : "Off", () -> {
            wrap = !wrap;
            prefs.edit().putBoolean("wrap", wrap).apply();
            updateEditorWidth();
            buildDrawer();
        }));
        settingsBox.addView(settingRow("Line numbers", showLines ? "On" : "Off", () -> {
            showLines = !showLines;
            prefs.edit().putBoolean("lines", showLines).apply();
            applyEditorPadding();
            updateEditorWidth();
            editor.invalidate();
            buildDrawer();
        }));
        settingsBox.addView(settingRow("Syntax colors", highlight ? "On" : "Off", () -> {
            highlight = !highlight;
            prefs.edit().putBoolean("highlight", highlight).apply();
            scheduleHighlight();
            buildDrawer();
        }));
        settingsBox.addView(settingRow("Font size", fontSize + "sp", () -> {
            fontSize = fontSize >= 20 ? 12 : fontSize + 1;
            prefs.edit().putInt("font", fontSize).apply();
            editor.setTextSize(fontSize);
            updateEditorWidth();
            buildDrawer();
        }));
        recolorTree(drawer);
    }

    private void buildRightPane() {
        LinearLayout inner = new LinearLayout(this);
        paneScroll(rightPane, inner);
        TextView name = new TextView(this);
        name.setText(active.name);
        name.setTextSize(17);
        name.setTypeface(null, Typeface.BOLD);
        name.setSingleLine(true);
        name.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        inner.addView(name);
        TextView meta = new TextView(this);
        meta.setText(active.type.toUpperCase() + (active.dirty ? "  ·  Unsaved changes" : "  ·  Saved"));
        meta.setTextSize(12);
        meta.setTag("muted");
        meta.setPadding(0, dp(3), 0, 0);
        inner.addView(meta);
        inner.addView(sectionLabel("EDIT"));
        Button undoBtn = paneRow("Undo");
        Button redoBtn = paneRow("Redo");
        Button findBtn = paneRow("Find & replace");
        Button gotoBtn = paneRow("Go to line");
        inner.addView(undoBtn);
        inner.addView(redoBtn);
        inner.addView(findBtn);
        inner.addView(gotoBtn);
        undoBtn.setOnClickListener(v -> { closePanes(); editor.onTextContextMenuItem(android.R.id.undo); });
        redoBtn.setOnClickListener(v -> { closePanes(); editor.onTextContextMenuItem(android.R.id.redo); });
        findBtn.setOnClickListener(v -> { closePanes(); openFind(); });
        gotoBtn.setOnClickListener(v -> { closePanes(); goToLine(); });
        inner.addView(sectionLabel("DOCUMENT"));
        Button dupBtn = paneRow("Duplicate");
        Button copyBtn = paneRow("Copy all");
        Button clearBtn = paneRow("Clear");
        clearBtn.setTag("danger");
        inner.addView(dupBtn);
        inner.addView(copyBtn);
        inner.addView(clearBtn);
        dupBtn.setOnClickListener(v -> { closePanes(); duplicateDoc(); });
        copyBtn.setOnClickListener(v -> { closePanes(); copyAll(); });
        clearBtn.setOnClickListener(v -> { closePanes(); clearDoc(); });
        recolorTree(rightPane);
    }

    private View settingRow(String label, String value, Runnable action) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(11), 0, dp(11));
        TextView l = new TextView(this);
        l.setText(label);
        l.setTextSize(14);
        TextView v = new TextView(this);
        v.setText(value);
        v.setTextSize(14);
        v.setTag("muted");
        v.setGravity(Gravity.END);
        row.addView(l, new LinearLayout.LayoutParams(0, -2, 1f));
        row.addView(v);
        row.setOnClickListener(x -> action.run());
        return row;
    }

    private List<String[]> loadRecents() {
        List<String[]> out = new ArrayList<String[]>();
        try {
            JSONArray arr = new JSONArray(prefs.getString("recents", "[]"));
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                out.add(new String[]{o.optString("uri"), o.optString("name")});
            }
        } catch (Exception ignored) {}
        return out;
    }

    private void rememberRecent(Uri uri, String name) {
        try {
            JSONArray arr = new JSONArray();
            JSONObject first = new JSONObject();
            first.put("uri", uri.toString());
            first.put("name", name);
            arr.put(first);
            for (String[] r : loadRecents()) {
                if (r[0].equals(uri.toString()) || arr.length() >= 10) continue;
                JSONObject o = new JSONObject();
                o.put("uri", r[0]);
                o.put("name", r[1]);
                arr.put(o);
            }
            prefs.edit().putString("recents", arr.toString()).apply();
        } catch (Exception ignored) {}
    }

    private void pickOpen() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("*/*");
        i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
        startActivityForResult(i, REQ_OPEN);
    }

    private void saveDoc(boolean saveAs) {
        if (active == null) return;
        syncActive();
        if (!saveAs && active.uri != null) {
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
        i.setType(mimeFor(active.type));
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
                takePerm(uri);
                writeUri(uri, active.content);
                active.uri = uri;
                String name = displayName(uri);
                if (name != null) {
                    active.name = name;
                    active.type = detectType(name, active.content);
                }
                active.dirty = false;
                rememberRecent(uri, active.name);
                renderTabs();
                updatePos();
                saveSession();
                toast("Saved " + active.name);
            } catch (Exception e) { toast("Save failed"); }
        }
    }

    private void takePerm(Uri uri) {
        try {
            getContentResolver().takePersistableUriPermission(uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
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
        for (Doc d : docs) {
            if (uri.equals(d.uri)) { switchDoc(d); return; }
        }
        takePerm(uri);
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
            if (extOf(name).isEmpty()) name = name + "." + detectType(name, text);
            if (hasName(name)) name = uniqueName(name.replaceAll("\\.[^.]+$", ""), extOf(name));
            Doc d = newDoc(name, text, false);
            d.uri = uri;
            rememberRecent(uri, name);
            if (active != null && active.uri == null && !active.dirty && active.content.isEmpty()
                    && active.name.matches("untitled(-\\d+)\\.txt") && docs.size() == 1) {
                docs.remove(active);
                active = null;
            }
            addDoc(d);
        } catch (Exception e) { toast("Could not open file"); }
    }

    private void openPreview() {
        if (active == null) return;
        syncActive();
        previewTitle.setText(active.name);
        previewBox.setVisibility(View.VISIBLE);
        previewOpen = true;
        loadPreview();
    }

    private void loadPreview() {
        preview.loadDataWithBaseURL(null, editor.getText().toString(), "text/html", "UTF-8", null);
    }

    private void closePreview() {
        previewBox.setVisibility(View.GONE);
        preview.loadUrl("about:blank");
        previewOpen = false;
        editor.requestFocus();
    }

    private void openFind() {
        findOpen = true;
        findBar.setVisibility(View.VISIBLE);
        int s = editor.getSelectionStart(), e = editor.getSelectionEnd();
        String t = editor.getText().toString();
        if (e > s && !t.substring(s, e).contains("\n")) findInput.setText(t.substring(s, e));
        findInput.requestFocus();
        findInput.selectAll();
        computeMatches(false);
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
        editor.setSelection(start, Math.min(start + len, editor.getText().length()));
        scrollToCursor();
        updateFindCount();
        updatePos();
    }

    private void scrollToCursor() {
        editor.post(() -> {
            if (editor.getLayout() == null) return;
            int line = editor.getLayout().getLineForOffset(editor.getSelectionStart());
            int y = editor.getLayout().getLineTop(line) + editor.getPaddingTop();
            int target = Math.max(0, y - vScroll.getHeight() / 3);
            vScroll.smoothScrollTo(hScroll.getScrollX(), target);
        });
    }

    private void stepMatch(int dir) {
        if (matches.isEmpty()) { computeMatches(true); return; }
        matchIndex = matchIndex < 0 ? (dir > 0 ? 0 : matches.size() - 1) : (matchIndex + dir + matches.size()) % matches.size();
        showMatch();
    }

    private void replaceOne() {
        if (matchIndex < 0 || matches.isEmpty()) { computeMatches(true); return; }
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

    private void goToLine() {
        final EditText input = new EditText(this);
        input.setInputType(InputType.TYPE_CLASS_NUMBER);
        input.setHint("Line number");
        new AlertDialog.Builder(this)
            .setTitle("Go to line")
            .setView(input)
            .setPositiveButton("Go", (di, w) -> {
                try {
                    int target = Math.max(1, Integer.parseInt(input.getText().toString().trim()));
                    String t = editor.getText().toString();
                    int line = 1, at = 0;
                    while (line < target) {
                        int nl = t.indexOf('\n', at);
                        if (nl < 0) { at = t.length(); break; }
                        at = nl + 1;
                        line++;
                    }
                    editor.requestFocus();
                    editor.setSelection(at);
                    scrollToCursor();
                    updatePos();
                } catch (Exception ignored) {}
            })
            .setNegativeButton("Cancel", null)
            .show();
    }

    private void duplicateDoc() {
        syncActive();
        String ext = extOf(active.name);
        if (ext.isEmpty()) ext = active.type;
        Doc copy = newDoc(uniqueName(active.name.replaceAll("\\.[^.]+$", "") + "-copy", ext), active.content, true);
        addDoc(copy);
        toast("Duplicated");
    }

    private void copyAll() {
        android.content.ClipboardManager cm = (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
        cm.setPrimaryClip(ClipData.newPlainText("Text Editor", editor.getText().toString()));
        toast("Copied");
    }

    private void clearDoc() {
        if (editor.getText().length() == 0) return;
        new AlertDialog.Builder(this)
            .setTitle("Clear " + active.name)
            .setMessage("Delete all text in this document?")
            .setPositiveButton("Clear", (d, w) -> editor.setText(""))
            .setNegativeButton("Cancel", null)
            .show();
    }

    private void scheduleSave() {
        if (saveTask != null) handler.removeCallbacks(saveTask);
        saveTask = () -> { syncActive(); saveSession(); };
        handler.postDelayed(saveTask, 600);
    }

    private void saveSession() {
        try {
            JSONArray arr = new JSONArray();
            for (Doc d : docs) {
                JSONObject o = new JSONObject();
                o.put("name", d.name);
                o.put("content", d.content);
                o.put("dirty", d.dirty);
                o.put("sel", d.selStart);
                o.put("scroll", d.scrollY);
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
                Doc d = newDoc(o.optString("name", "untitled.txt"), o.optString("content", ""), o.optBoolean("dirty", false));
                d.selStart = o.optInt("sel", 0);
                d.selEnd = d.selStart;
                d.scrollY = o.optInt("scroll", 0);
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

    private String typeFromExt(String ext) {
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

    private String mimeFor(String type) {
        switch (type) {
            case "html": return "text/html";
            case "css": return "text/css";
            case "js": return "text/javascript";
            case "json": return "application/json";
            case "md": return "text/markdown";
            default: return "text/plain";
        }
    }

    private String detectType(String name, String content) {
        String fromExt = typeFromExt(extOf(name));
        if (fromExt != null && !fromExt.equals("txt")) return fromExt;
        String head = content == null ? "" : content.trim();
        if (head.length() > 2000) head = head.substring(0, 2000);
        String low = head.toLowerCase();
        if (low.startsWith("<!doctype html") || low.startsWith("<html")) return "html";
        if (head.startsWith("{") || head.startsWith("[")) {
            try { new JSONObject(content); return "json"; } catch (Exception e) {}
            try { new JSONArray(content); return "json"; } catch (Exception e) {}
        }
        if (head.startsWith("#") || head.startsWith("```")) return "md";
        if (head.startsWith("import ") || head.startsWith("function ") || head.startsWith("const ")
            || head.startsWith("let ") || head.startsWith("var ") || head.startsWith("class ")) return "js";
        return "txt";
    }

    private Button smallBtn(String text) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextSize(14);
        b.setPadding(dp(4), 0, dp(4), 0);
        b.setMinWidth(0); b.setMinimumWidth(0);
        b.setMinHeight(dp(40)); b.setMinimumHeight(dp(40));
        b.setTag("small");
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2, dp(40));
        p.setMargins(dp(2), 0, dp(2), 0);
        b.setLayoutParams(p);
        return b;
    }

    private Button circleBtn(String text) {
        Button b = new Button(this);
        b.setText(text);
        b.setTextSize(16);
        b.setPadding(0, 0, 0, 0);
        b.setMinWidth(0); b.setMinimumWidth(0);
        b.setMinHeight(0); b.setMinimumHeight(0);
        return b;
    }

    private Button paneRow(String text) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextSize(15);
        b.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        b.setPadding(0, dp(12), 0, dp(12));
        b.setMinWidth(0); b.setMinimumWidth(0);
        b.setBackgroundColor(0);
        b.setSingleLine(true);
        b.setEllipsize(TextUtils.TruncateAt.END);
        return b;
    }

    private TextView sectionLabel(String text) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(11);
        t.setTypeface(null, Typeface.BOLD);
        t.setTag("muted");
        t.setPadding(0, dp(24), 0, dp(4));
        return t;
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

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }

    private void toast(String msg) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
    }
}
