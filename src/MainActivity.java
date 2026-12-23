package com.butterflugel.texteditor;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.*;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.database.Cursor;
import android.graphics.*;
import android.graphics.drawable.*;
import android.net.Uri;
import android.os.*;
import android.provider.DocumentsContract;
import android.provider.OpenableColumns;
import android.text.*;
import android.text.style.ForegroundColorSpan;
import android.view.*;
import android.view.inputmethod.InputMethodManager;
import android.webkit.*;
import android.widget.*;
import java.io.*;
import java.nio.ByteBuffer;
import java.nio.charset.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.regex.*;
import org.json.*;

public class MainActivity extends Activity {
    private static final int REQ_OPEN = 1;
    private static final int REQ_SAVE = 2;
    private static final int REQ_FOLDER = 3;
    private static final int REQ_FILE_CHOOSER = 4;
    private static final int MAX_FILE = 5 * 1024 * 1024;
    private static final int HL_WINDOW = 40000;
    private static final String[] LANGS = {"txt", "html", "css", "js", "json", "md", "xml", "yaml", "php", "py",
            "java", "kt", "c", "cpp", "cs", "sh", "sql", "go", "rust", "ruby", "swift", "dart", "lua", "perl",
            "r", "scala", "groovy", "powershell", "bat", "ini", "make", "docker", "diff", "graphql", "proto",
            "elixir", "haskell", "clojure", "fsharp", "asm", "hcl"};
    private int cBg, cSurface, cSurface2, cBorder, cText, cMuted, cAccent, cAccentInk, cAmber, cRed;
    private int cKw, cStr, cCom, cNum, cTag;
    private boolean dark, previewOpen, findOpen, loading, previewOnline;
    private boolean wrap = true, showLines = true, highlight = true, currentLine = true, codeKeys = false, caseSensitive = false;
    private int themeMode, fontSize = 14, nextId = 1, matchIndex = -1;
    private int hlFrom, hlTo;
    private FrameLayout root;
    private LinearLayout mainCol, tabStrip, topBar, findBar, statusBar, drawer, rightPane;
    private LinearLayout previewBox, previewBar, previewNotice, codeStrip;
    private EditorHScrollView hScroll;
    private HorizontalScrollView tabScroll, codeScroll;
    private EditorScrollView vScroll;
    private View scrim, tabDivider, statusDivider, findDivider;
    private TextView posText, statsText, findCount, previewTitle, previewNoticeText;
    private EditorView editor;
    private EditText findInput, replaceInput;
    private Button caseBtn, onlineBtn;
    private WebView preview;
    private IconView previewBtn, searchBtn, reloadBtn, closePreviewBtn, openTopBtn, saveTopBtn;
    private ValueCallback<Uri[]> fileCallback;
    private final List<IconView> iconViews = new ArrayList<IconView>();
    private final List<Button> normalBtns = new ArrayList<Button>();
    private final List<Button> accentBtns = new ArrayList<Button>();
    private final List<Doc> docs = new ArrayList<Doc>();
    private final List<Integer> matches = new ArrayList<Integer>();
    private final Set<String> previewMissing = Collections.synchronizedSet(new LinkedHashSet<String>());
    private Doc active;
    private int previewRestoreX = -1, previewRestoreY = -1;
    private SharedPreferences prefs;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private Runnable highlightTask, saveTask, widthTask, typeTask;
    private int[] newlines = new int[64];
    private int newlineCount;
    private boolean linesDirty = true;
    private final ExecutorService io = Executors.newSingleThreadExecutor();

    static class Doc {
        int id, selStart, selEnd, scrollY, previewScrollX, previewScrollY;
        long mtime, size;
        String name, content, type;
        String charset = "UTF-8";
        boolean dirty, readOnly, typeLocked;
        Uri uri;
        Doc(int id, String name, String content, boolean dirty, String type) {
            this.id = id; this.name = name; this.content = content;
            this.dirty = dirty; this.type = type;
        }
    }

    private static class Region {
        int start, end;
        String type;
        Region(int start, int end, String type) { this.start = start; this.end = end; this.type = type; }
    }

    class EditorScrollView extends ScrollView {
        EditorScrollView(Context c) { super(c); }
        public void requestChildFocus(View child, Rect focused) {
            if (child == hScroll) return;
            super.requestChildFocus(child, focused);
        }
        public boolean requestChildRectangleOnScreen(View child, Rect rectangle, boolean immediate) {
            return false;
        }
    }

    class EditorHScrollView extends HorizontalScrollView {
        EditorHScrollView(Context c) { super(c); }
        public void requestChildFocus(View child, Rect focused) {
            if (child == editor) return;
            super.requestChildFocus(child, focused);
        }
        public boolean requestChildRectangleOnScreen(View child, Rect rectangle, boolean immediate) {
            return false;
        }
    }

    class IconView extends View {
        final String kind;
        int color;
        int iconDp = 22;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        IconView(String kind) { this(kind, true); }
        IconView(String kind, boolean register) {
            super(MainActivity.this);
            this.kind = kind;
            setClickable(true);
            if (register) iconViews.add(this);
        }
        protected void onDetachedFromWindow() {
            super.onDetachedFromWindow();
            iconViews.remove(this);
        }
        protected void onDraw(Canvas canvas) {
            float size = dp(iconDp);
            float s = size / 24f;
            canvas.translate((getWidth() - size) / 2f, (getHeight() - size) / 2f);
            canvas.scale(s, s);
            paint.setColor(color);
            paint.setStrokeWidth(2f);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);
            paint.setStyle(Paint.Style.STROKE);
            Path p = new Path();
            if (kind.equals("panelLeft") || kind.equals("panelRight")) {
                paint.setStrokeWidth(1.8f);
                canvas.drawRoundRect(new RectF(3, 4, 21, 20), 2.5f, 2.5f, paint);
                float x = kind.equals("panelLeft") ? 9 : 15;
                canvas.drawLine(x, 4, x, 20, paint);
            } else if (kind.equals("folder")) {
                p.moveTo(3, 7); p.quadTo(3, 5, 5, 5); p.lineTo(9, 5); p.lineTo(11, 7);
                p.lineTo(19, 7); p.quadTo(21, 7, 21, 9); p.lineTo(21, 18);
                p.quadTo(21, 20, 19, 20); p.lineTo(5, 20); p.quadTo(3, 20, 3, 18);
                p.close();
                canvas.drawPath(p, paint);
            } else if (kind.equals("save")) {
                p.moveTo(5, 3); p.lineTo(16, 3); p.lineTo(21, 8); p.lineTo(21, 19);
                p.quadTo(21, 21, 19, 21); p.lineTo(5, 21); p.quadTo(3, 21, 3, 19);
                p.lineTo(3, 5); p.quadTo(3, 3, 5, 3); p.close();
                p.moveTo(7, 21); p.lineTo(7, 13); p.lineTo(17, 13); p.lineTo(17, 21);
                p.moveTo(7, 3); p.lineTo(7, 8); p.lineTo(15, 8);
                canvas.drawPath(p, paint);
            } else if (kind.equals("search")) {
                canvas.drawCircle(11, 11, 7, paint);
                canvas.drawLine(21, 21, 16.7f, 16.7f, paint);
            } else if (kind.equals("play")) {
                p.moveTo(8, 5.5f); p.lineTo(19, 12); p.lineTo(8, 18.5f); p.close();
                canvas.drawPath(p, paint);
            } else if (kind.equals("reload")) {
                p.arcTo(new RectF(3, 3, 21, 21), 0, 315);
                p.moveTo(21, 3); p.lineTo(21, 9); p.lineTo(15, 9);
                canvas.drawPath(p, paint);
            } else if (kind.equals("close")) {
                paint.setStrokeWidth(2.2f);
                canvas.drawLine(18, 6, 6, 18, paint);
                canvas.drawLine(6, 6, 18, 18, paint);
            } else if (kind.equals("up")) {
                p.moveTo(18, 15); p.lineTo(12, 9); p.lineTo(6, 15);
                canvas.drawPath(p, paint);
            } else if (kind.equals("down")) {
                p.moveTo(6, 9); p.lineTo(12, 15); p.lineTo(18, 9);
                canvas.drawPath(p, paint);
            } else if (kind.equals("plus")) {
                canvas.drawLine(12, 5, 12, 19, paint);
                canvas.drawLine(5, 12, 19, 12, paint);
            }
        }
    }

    class EditorView extends EditText {
        private final Paint gutterPaint = new Paint();
        private final Paint numPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint linePaint = new Paint();
        EditorView(Context c) { super(c); }
        public boolean requestRectangleOnScreen(Rect rectangle) { return false; }
        public boolean requestRectangleOnScreen(Rect rectangle, boolean immediate) { return false; }
        protected void onSelectionChanged(int a, int b) {
            super.onSelectionChanged(a, b);
            if (active != null && posText != null) updatePos();
            invalidate();
        }
        public boolean onTouchEvent(MotionEvent e) {
            if (showLines && vScroll != null && e.getX() < dp(46)) {
                if (e.getAction() == MotionEvent.ACTION_DOWN || e.getAction() == MotionEvent.ACTION_MOVE) {
                    if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                    int[] loc = new int[2];
                    vScroll.getLocationOnScreen(loc);
                    float ratio = Math.max(0f, Math.min(1f, (e.getRawY() - loc[1]) / Math.max(1, vScroll.getHeight())));
                    int maxScroll = Math.max(0, getHeight() - vScroll.getHeight());
                    vScroll.scrollTo(0, (int) (ratio * maxScroll));
                    return true;
                }
                if (e.getAction() == MotionEvent.ACTION_UP || e.getAction() == MotionEvent.ACTION_CANCEL) return true;
            }
            return super.onTouchEvent(e);
        }
        protected void onDraw(Canvas canvas) {
            if (getLayout() != null) {
                Rect clip = canvas.getClipBounds();
                if (currentLine) {
                    Layout l = getLayout();
                    int line = l.getLineForOffset(Math.max(0, getSelectionStart()));
                    int top = l.getLineTop(line) + getTotalPaddingTop();
                    int bottom = l.getLineBottom(line) + getTotalPaddingTop();
                    if (bottom >= clip.top && top <= clip.bottom) {
                        linePaint.setColor((cAccent & 0x00FFFFFF) | 0x14000000);
                        canvas.drawRect(0, top, getWidth(), bottom, linePaint);
                    }
                }
                if (showLines) {
                    int gw = dp(46);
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
                    Editable text = getText();
                    int first = Math.max(0, layout.getLineForVertical(clip.top - getTotalPaddingTop()));
                    int last = Math.min(layout.getLineCount() - 1, layout.getLineForVertical(clip.bottom - getTotalPaddingTop()));
                    for (int i = first; i <= last; i++) {
                        int ls = layout.getLineStart(i);
                        boolean lineStart = i == 0 || text.charAt(ls - 1) == '\n';
                        if (lineStart) {
                            canvas.drawText(String.valueOf(lineAt(ls)), gw - dp(8), layout.getLineBaseline(i) + getTotalPaddingTop(), numPaint);
                        }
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
        currentLine = prefs.getBoolean("currentLine", true);
        codeKeys = prefs.getBoolean("codeKeys", false);
        caseSensitive = prefs.getBoolean("caseSensitive", false);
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

    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        io.shutdown();
        if (fileCallback != null) {
            fileCallback.onReceiveValue(null);
            fileCallback = null;
        }
        if (preview != null) {
            previewBox.removeView(preview);
            preview.destroy();
        }
        super.onDestroy();
    }

    public void onConfigurationChanged(Configuration c) {
        super.onConfigurationChanged(c);
        if (themeMode == 0) {
            dark = resolveDark();
            applyTheme();
            renderTabs();
            scheduleHighlight();
            if (drawer.getVisibility() == View.VISIBLE) buildDrawer();
            if (rightPane.getVisibility() == View.VISIBLE) buildRightPane();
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
        return (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
    }

    private void handleIntent(Intent i) {
        if (i == null) return;
        String a = i.getAction();
        if ((Intent.ACTION_VIEW.equals(a) || Intent.ACTION_EDIT.equals(a)) && i.getData() != null) {
            openUri(i.getData());
        } else if (Intent.ACTION_SEND.equals(a)) {
            String t = i.getStringExtra(Intent.EXTRA_TEXT);
            if (t != null) addDoc(newDoc(uniqueName("shared", "txt"), t, true));
        }
    }

    private void hideKeyboardAndHandle() {
        InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (imm != null && getCurrentFocus() != null) {
            imm.hideSoftInputFromWindow(getCurrentFocus().getWindowToken(), 0);
        }
        editor.clearFocus();
        root.requestFocus();
        updateCodeKeys();
    }

    private void ensureCursorVisible() {
        if (editor == null || vScroll == null || editor.getLayout() == null) return;
        if (!editor.hasFocus() || previewOpen) return;
        int offset = Math.max(0, Math.min(editor.getSelectionStart(), editor.length()));
        int line = editor.getLayout().getLineForOffset(offset);
        int top = editor.getLayout().getLineTop(line) + editor.getPaddingTop();
        int bottom = editor.getLayout().getLineBottom(line) + editor.getPaddingTop();
        int viewTop = vScroll.getScrollY();
        int viewBottom = viewTop + vScroll.getHeight();
        if (top < viewTop) vScroll.smoothScrollTo(0, Math.max(0, top - dp(8)));
        else if (bottom > viewBottom) vScroll.smoothScrollTo(0, Math.max(0, bottom - vScroll.getHeight() + dp(8)));
    }

    private LinearLayout.LayoutParams topBarLp() {
        return new LinearLayout.LayoutParams(0, dp(44), 1f);
    }

    private void buildUi() {
        root = new FrameLayout(this);
        root.setFocusable(true);
        root.setFocusableInTouchMode(true);
        mainCol = new LinearLayout(this);
        mainCol.setOrientation(LinearLayout.VERTICAL);
        LinearLayout titleBar = new LinearLayout(this);
        titleBar.setOrientation(LinearLayout.HORIZONTAL);
        titleBar.setGravity(Gravity.CENTER_VERTICAL);
        titleBar.setBackgroundColor(0xFF000000);
        titleBar.setPadding(dp(16), 0, dp(16), 0);
        TextView appTitle = new TextView(this);
        appTitle.setText("Text Editor");
        appTitle.setTextColor(0xFFFFFFFF);
        appTitle.setTextSize(15);
        appTitle.setTypeface(null, Typeface.BOLD);
        TextView versionText = new TextView(this);
        versionText.setText(Version.NAME);
        versionText.setTextColor(0xFF9AA3B2);
        versionText.setTextSize(12);
        versionText.setGravity(Gravity.END);
        titleBar.addView(appTitle, new LinearLayout.LayoutParams(0, -2, 1f));
        titleBar.addView(versionText);
        mainCol.addView(titleBar, lp(-1, dp(42)));
        topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        topBar.setPadding(dp(4), dp(4), dp(4), dp(4));
        IconView drawerBtn = new IconView("panelLeft");
        drawerBtn.setTag("iconBtn");
        drawerBtn.setContentDescription("Open files panel");
        openTopBtn = new IconView("folder");
        openTopBtn.setTag("iconBtn");
        openTopBtn.setContentDescription("Open file");
        saveTopBtn = new IconView("save");
        saveTopBtn.setTag("iconBtn");
        saveTopBtn.setContentDescription("Save");
        searchBtn = new IconView("search");
        searchBtn.setTag("iconBtn");
        searchBtn.setContentDescription("Find and replace");
        previewBtn = new IconView("play");
        previewBtn.setTag("iconBtn");
        previewBtn.setContentDescription("Preview");
        IconView menuBtn = new IconView("panelRight");
        menuBtn.setTag("iconBtn");
        menuBtn.setContentDescription("Open actions panel");
        topBar.addView(drawerBtn, topBarLp());
        topBar.addView(openTopBtn, topBarLp());
        topBar.addView(saveTopBtn, topBarLp());
        topBar.addView(searchBtn, topBarLp());
        topBar.addView(previewBtn, topBarLp());
        topBar.addView(menuBtn, topBarLp());
        mainCol.addView(topBar, lp(-1, -2));
        tabScroll = new HorizontalScrollView(this);
        tabScroll.setHorizontalScrollBarEnabled(false);
        tabScroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        tabStrip = new LinearLayout(this);
        tabStrip.setOrientation(LinearLayout.HORIZONTAL);
        tabStrip.setGravity(Gravity.BOTTOM);
        tabStrip.setPadding(dp(12), dp(6), dp(8), 0);
        tabScroll.addView(tabStrip, lp(-2, -2));
        mainCol.addView(tabScroll, lp(-1, -2));
        tabDivider = new View(this);
        mainCol.addView(tabDivider, lp(-1, Math.max(1, dp(1))));
        findBar = new LinearLayout(this);
        findBar.setOrientation(LinearLayout.VERTICAL);
        findBar.setPadding(dp(12), dp(8), dp(12), dp(8));
        findBar.setVisibility(View.GONE);
        LinearLayout fr = new LinearLayout(this);
        fr.setGravity(Gravity.CENTER_VERTICAL);
        findInput = makeInput("Find");
        caseBtn = new Button(this);
        caseBtn.setText("Aa");
        caseBtn.setAllCaps(false);
        caseBtn.setTextSize(13);
        caseBtn.setMinWidth(0);
        caseBtn.setMinimumWidth(0);
        caseBtn.setMinHeight(dp(40));
        caseBtn.setMinimumHeight(dp(40));
        caseBtn.setPadding(0, 0, 0, 0);
        caseBtn.setElevation(0);
        caseBtn.setStateListAnimator(null);
        caseBtn.setContentDescription("Toggle case sensitivity");
        caseBtn.setOnClickListener(v -> {
            caseSensitive = !caseSensitive;
            prefs.edit().putBoolean("caseSensitive", caseSensitive).apply();
            updateCaseBtn();
            computeMatches(false);
        });
        findCount = new TextView(this);
        findCount.setTextSize(12);
        findCount.setGravity(Gravity.CENTER);
        IconView prevM = findIcon("up");
        IconView nextM = findIcon("down");
        IconView closeF = findIcon("close");
        LinearLayout.LayoutParams fip = new LinearLayout.LayoutParams(0, dp(40), 1f);
        fip.setMargins(0, 0, dp(4), 0);
        LinearLayout.LayoutParams cbp = new LinearLayout.LayoutParams(dp(40), dp(40));
        cbp.setMargins(0, 0, dp(2), 0);
        fr.addView(findInput, fip);
        fr.addView(caseBtn, cbp);
        fr.addView(findCount, new LinearLayout.LayoutParams(dp(48), dp(40)));
        fr.addView(prevM, iconLp());
        fr.addView(nextM, iconLp());
        fr.addView(closeF, iconLp());
        findBar.addView(fr);
        LinearLayout rr = new LinearLayout(this);
        rr.setGravity(Gravity.CENTER_VERTICAL);
        rr.setPadding(0, dp(6), 0, 0);
        replaceInput = makeInput("Replace with");
        Button repBtn = smallBtn("Replace", false);
        Button repAllBtn = smallBtn("Replace all", true);
        LinearLayout.LayoutParams rip = new LinearLayout.LayoutParams(0, dp(40), 1f);
        rip.setMargins(0, 0, dp(4), 0);
        LinearLayout.LayoutParams rbp = new LinearLayout.LayoutParams(dp(88), dp(40));
        rbp.setMargins(0, 0, dp(4), 0);
        LinearLayout.LayoutParams rap = new LinearLayout.LayoutParams(dp(104), dp(40));
        rr.addView(replaceInput, rip);
        rr.addView(repBtn, rbp);
        rr.addView(repAllBtn, rap);
        findBar.addView(rr);
        mainCol.addView(findBar, lp(-1, -2));
        findDivider = new View(this);
        findDivider.setVisibility(View.GONE);
        mainCol.addView(findDivider, lp(-1, Math.max(1, dp(1))));
        editor = new EditorView(this);
        editor.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        editor.setTypeface(Typeface.MONOSPACE);
        editor.setTextSize(fontSize);
        editor.setLineSpacing(0, 1.3f);
        editor.setGravity(Gravity.TOP | Gravity.START);
        editor.setHorizontallyScrolling(false);
        editor.setBackgroundColor(0);
        editor.setOverScrollMode(View.OVER_SCROLL_NEVER);
        editor.setFilters(new InputFilter[]{(source, start, end, dest, dstart, dend) -> {
            if (!loading && active != null && active.readOnly) return dest.subSequence(dstart, dend);
            return null;
        }});
        editor.setOnFocusChangeListener((v, hasFocus) -> {
            updateCodeKeys();
            if (hasFocus) {
                handler.postDelayed(() -> ensureCursorVisible(), 300);
                handler.postDelayed(() -> ensureCursorVisible(), 600);
            }
        });
        applyEditorPadding();
        hScroll = new EditorHScrollView(this);
        hScroll.setFillViewport(true);
        hScroll.setHorizontalScrollBarEnabled(false);
        hScroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        hScroll.addView(editor, new HorizontalScrollView.LayoutParams(-1, -2));
        vScroll = new EditorScrollView(this);
        vScroll.setFillViewport(true);
        vScroll.setVerticalScrollBarEnabled(false);
        vScroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        vScroll.addView(hScroll, new ScrollView.LayoutParams(-1, -2));
        vScroll.setOnScrollChangeListener((v, x, y, ox, oy) -> {
            editor.invalidate();
            if (highlight && editor.length() > HL_WINDOW) scheduleHighlight();
        });
        mainCol.addView(vScroll, new LinearLayout.LayoutParams(-1, 0, 1f));
        codeScroll = new HorizontalScrollView(this);
        codeScroll.setHorizontalScrollBarEnabled(false);
        codeScroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        codeScroll.setVisibility(View.GONE);
        codeStrip = new LinearLayout(this);
        codeStrip.setOrientation(LinearLayout.HORIZONTAL);
        codeStrip.setGravity(Gravity.CENTER_VERTICAL);
        codeStrip.setPadding(dp(8), dp(4), dp(8), dp(4));
        codeStrip.setFocusable(false);
        buildCodeKeys();
        codeScroll.addView(codeStrip, lp(-2, -2));
        mainCol.addView(codeScroll, lp(-1, -2));
        statusDivider = new View(this);
        mainCol.addView(statusDivider, lp(-1, Math.max(1, dp(1))));
        statusBar = new LinearLayout(this);
        statusBar.setOrientation(LinearLayout.HORIZONTAL);
        statusBar.setPadding(dp(16), dp(8), dp(16), dp(8));
        posText = new TextView(this);
        posText.setTextSize(12);
        statsText = new TextView(this);
        statsText.setTextSize(12);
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
        previewBar = new LinearLayout(this);
        previewBar.setOrientation(LinearLayout.HORIZONTAL);
        previewBar.setGravity(Gravity.CENTER_VERTICAL);
        previewBar.setPadding(dp(16), dp(8), dp(12), dp(8));
        previewTitle = new TextView(this);
        previewTitle.setTextSize(14);
        previewTitle.setTypeface(null, Typeface.BOLD);
        previewTitle.setSingleLine(true);
        previewTitle.setEllipsize(TextUtils.TruncateAt.END);
        onlineBtn = smallBtn("Offline", false);
        onlineBtn.setTextSize(13);
        onlineBtn.setContentDescription("Toggle external network access in preview");
        reloadBtn = new IconView("reload");
        reloadBtn.iconDp = 18;
        reloadBtn.setContentDescription("Reload preview");
        closePreviewBtn = new IconView("close");
        closePreviewBtn.iconDp = 18;
        closePreviewBtn.setContentDescription("Close preview");
        previewBar.addView(previewTitle, new LinearLayout.LayoutParams(0, -2, 1f));
        LinearLayout.LayoutParams obp = new LinearLayout.LayoutParams(dp(76), dp(40));
        obp.setMargins(dp(8), 0, 0, 0);
        previewBar.addView(onlineBtn, obp);
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(dp(40), dp(40));
        cp.setMargins(dp(8), 0, 0, 0);
        previewBar.addView(reloadBtn, cp);
        LinearLayout.LayoutParams cp2 = new LinearLayout.LayoutParams(dp(40), dp(40));
        cp2.setMargins(dp(8), 0, 0, 0);
        previewBar.addView(closePreviewBtn, cp2);
        previewBox.addView(previewBar, lp(-1, -2));
        previewNotice = new LinearLayout(this);
        previewNotice.setOrientation(LinearLayout.HORIZONTAL);
        previewNotice.setGravity(Gravity.CENTER_VERTICAL);
        previewNotice.setPadding(dp(16), dp(10), dp(12), dp(10));
        previewNotice.setVisibility(View.GONE);
        previewNoticeText = new TextView(this);
        previewNoticeText.setTextSize(13);
        Button chooseFolderBtn = smallBtn("Choose folder", false);
        LinearLayout.LayoutParams np = new LinearLayout.LayoutParams(0, -2, 1f);
        np.setMargins(0, 0, dp(8), 0);
        previewNotice.addView(previewNoticeText, np);
        previewNotice.addView(chooseFolderBtn);
        previewBox.addView(previewNotice, lp(-1, -2));
        preview = new WebView(this);
        preview.setOverScrollMode(View.OVER_SCROLL_NEVER);
        WebSettings ws = preview.getSettings();
        ws.setJavaScriptEnabled(true);
        ws.setDomStorageEnabled(true);
        ws.setBuiltInZoomControls(true);
        ws.setDisplayZoomControls(false);
        ws.setAllowFileAccess(false);
        ws.setAllowContentAccess(true);
        preview.setWebViewClient(new WebViewClient() {
            public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                Uri url = request.getUrl();
                if (url == null) return null;
                String scheme = url.getScheme();
                if (!"http".equalsIgnoreCase(scheme) && !"https".equalsIgnoreCase(scheme)) return null;
                if (!"texteditor.local".equals(url.getHost())) {
                    if (previewOnline) return null;
                    return new WebResourceResponse("text/plain", "UTF-8", new ByteArrayInputStream(new byte[0]));
                }
                String path = Uri.decode(url.getPath() == null ? "" : url.getPath());
                if (path.startsWith("/")) path = path.substring(1);
                if (path.isEmpty()) return null;
                if (path.equals("favicon.ico") || path.endsWith("/favicon.ico")) {
                    return new WebResourceResponse("image/x-icon", null, new ByteArrayInputStream(new byte[0]));
                }
                String folder = prefs.getString("previewFolder", "");
                if (!folder.isEmpty()) {
                    try {
                        Uri doc = findInTree(Uri.parse(folder), path);
                        if (doc != null) {
                            return new WebResourceResponse(mimeForPath(path), "UTF-8",
                                    getContentResolver().openInputStream(doc));
                        }
                    } catch (Exception ignored) {}
                }
                previewMissing.add(path);
                return new WebResourceResponse("text/plain", "UTF-8", new ByteArrayInputStream(new byte[0]));
            }
            public void onPageFinished(WebView view, String url) {
                updatePreviewNotice();
                if (previewRestoreY >= 0) {
                    final int x = previewRestoreX, y = previewRestoreY;
                    previewRestoreX = -1;
                    previewRestoreY = -1;
                    view.postDelayed(() -> view.scrollTo(x, y), 60);
                }
            }
        });
        preview.setWebChromeClient(new WebChromeClient() {
            public boolean onShowFileChooser(WebView view, ValueCallback<Uri[]> callback, FileChooserParams params) {
                if (fileCallback != null) fileCallback.onReceiveValue(null);
                fileCallback = callback;
                try {
                    startActivityForResult(params.createIntent(), REQ_FILE_CHOOSER);
                } catch (Exception e) {
                    fileCallback = null;
                    return false;
                }
                return true;
            }
        });
        previewBox.addView(preview, new LinearLayout.LayoutParams(-1, 0, 1f));
        root.addView(previewBox, new FrameLayout.LayoutParams(-1, -1));
        setContentView(root);
        drawerBtn.setOnClickListener(v -> openDrawer());
        openTopBtn.setOnClickListener(v -> pickOpen());
        saveTopBtn.setOnClickListener(v -> saveDoc(false));
        searchBtn.setOnClickListener(v -> { if (findOpen) closeFind(); else openFind(); });
        previewBtn.setOnClickListener(v -> runPreview());
        menuBtn.setOnClickListener(v -> openRightPane());
        scrim.setOnClickListener(v -> closePanes());
        prevM.setOnClickListener(v -> stepMatch(-1));
        nextM.setOnClickListener(v -> stepMatch(1));
        closeF.setOnClickListener(v -> closeFind());
        repBtn.setOnClickListener(v -> replaceOne());
        repAllBtn.setOnClickListener(v -> replaceAll());
        onlineBtn.setOnClickListener(v -> {
            previewOnline = !previewOnline;
            updateOnlineBtn();
            loadPreview(true);
        });
        reloadBtn.setOnClickListener(v -> loadPreview(true));
        closePreviewBtn.setOnClickListener(v -> closePreview());
        chooseFolderBtn.setOnClickListener(v ->
                startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE), REQ_FOLDER));
        findInput.addTextChangedListener(new SimpleWatcher() {
            public void onTextChanged(CharSequence s, int a, int b, int c) { computeMatches(true); }
        });
        editor.addTextChangedListener(new TextWatcher() {
            private boolean newline;
            private int at;
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            public void onTextChanged(CharSequence s, int a, int b, int c) {
                if (loading) return;
                if (active != null && active.readOnly) return;
                linesDirty = true;
                newline = c == 1 && s.charAt(a) == '\n';
                at = a;
                onEditorChanged();
            }
            public void afterTextChanged(Editable s) {
                if (loading || !newline) return;
                newline = false;
                if (active != null && active.readOnly) return;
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
                    linesDirty = true;
                    editor.setSelection(at + 1 + indent.length());
                }
            }
        });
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

    private void runPreview() {
        if (active != null && active.type.equals("html")) openPreview();
        else toast("Preview is for HTML files");
    }

    private void buildCodeKeys() {
        codeStrip.removeAllViews();
        codeStrip.addView(codeKey("Tab", () -> { if (guardEdit()) handleTab(false); }));
        codeStrip.addView(codeKey("⇧Tab", () -> { if (guardEdit()) handleTab(true); }));
        codeStrip.addView(codeKey("Undo", () -> { if (guardEdit()) editor.onTextContextMenuItem(android.R.id.undo); }));
        codeStrip.addView(codeKey("Redo", () -> { if (guardEdit()) editor.onTextContextMenuItem(android.R.id.redo); }));
        String[] keys = {"(", ")", "{", "}", "[", "]", "<", ">", ";", ":", "=", "\"", "'", "/", "\\", "|",
                "_", "-", "+", "*", "&", "%", "$", "#", "@", "!", "?", "~", "`", ",", "."};
        for (final String k : keys) codeStrip.addView(codeKey(k, () -> insertText(k)));
    }

    private Button codeKey(String label, Runnable action) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextSize(13);
        b.setFocusable(false);
        b.setFocusableInTouchMode(false);
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setMinHeight(dp(34));
        b.setMinimumHeight(dp(34));
        b.setPadding(dp(10), 0, dp(10), 0);
        b.setElevation(0);
        b.setStateListAnimator(null);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2, dp(34));
        p.setMargins(dp(2), 0, dp(2), 0);
        b.setLayoutParams(p);
        b.setOnClickListener(v -> action.run());
        normalBtns.add(b);
        return b;
    }

    private boolean guardEdit() {
        if (active != null && active.readOnly) {
            toast("Read-only");
            return false;
        }
        return true;
    }

    private void insertText(String s) {
        if (!guardEdit()) return;
        int a = Math.max(0, editor.getSelectionStart());
        int b = Math.max(0, editor.getSelectionEnd());
        int from = Math.min(a, b), to = Math.max(a, b);
        editor.getText().replace(from, to, s);
        editor.setSelection(from + s.length());
    }

    private void updateCodeKeys() {
        if (codeScroll == null) return;
        boolean show = codeKeys && editor != null && editor.hasFocus() && active != null
                && !active.readOnly && !previewOpen;
        codeScroll.setVisibility(show ? View.VISIBLE : View.GONE);
    }

    private void updateCaseBtn() {
        if (caseBtn == null) return;
        caseBtn.setBackground(btnBg(caseSensitive ? cAccent : cSurface2, caseSensitive ? cAccent : cBorder));
        caseBtn.setTextColor(caseSensitive ? cAccentInk : cText);
    }

    private void updateOnlineBtn() {
        if (onlineBtn == null) return;
        onlineBtn.setText(previewOnline ? "Online" : "Offline");
        onlineBtn.setBackground(btnBg(previewOnline ? cAccent : cSurface2, previewOnline ? cAccent : cBorder));
        onlineBtn.setTextColor(previewOnline ? cAccentInk : cMuted);
    }

    private void updateTopBarState() {
        if (saveTopBtn != null) {
            saveTopBtn.color = active != null && active.dirty ? cText : cMuted;
            saveTopBtn.invalidate();
        }
        if (previewBtn != null) {
            previewBtn.color = active != null && active.type.equals("html") ? cAccent : cMuted;
            previewBtn.invalidate();
        }
        if (searchBtn != null) {
            searchBtn.color = findOpen ? cAccent : cText;
            searchBtn.invalidate();
        }
    }

    abstract static class SimpleWatcher implements TextWatcher {
        public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
        public void afterTextChanged(Editable s) {}
    }

    private IconView findIcon(String kind) {
        IconView iv = new IconView(kind);
        iv.iconDp = 18;
        iv.setTag("findBtn");
        iv.setContentDescription(kind.equals("up") ? "Previous match" : kind.equals("down") ? "Next match" : "Close find bar");
        return iv;
    }

    private LinearLayout.LayoutParams iconLp() {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(dp(40), dp(40));
        p.setMargins(dp(2), 0, dp(2), 0);
        return p;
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

    private void paneScroll(LinearLayout pane, LinearLayout inner) {
        pane.removeAllViews();
        ScrollView sv = new ScrollView(this);
        sv.setOverScrollMode(View.OVER_SCROLL_NEVER);
        inner.setOrientation(LinearLayout.VERTICAL);
        inner.setPadding(dp(20), dp(16), dp(20), dp(24));
        sv.addView(inner);
        pane.addView(sv, new LinearLayout.LayoutParams(-1, -1));
    }

    private void applyEditorPadding() {
        editor.setPadding(showLines ? dp(56) : dp(16), dp(14), dp(16), dp(120));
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
        loading = false;
        linesDirty = true;
        int len = active.content.length();
        editor.setSelection(Math.min(active.selStart, len), Math.min(active.selEnd, len));
        updateEditorWidth();
        vScroll.post(() -> vScroll.scrollTo(0, active.scrollY));
        renderTabs();
        updatePos();
        updateStats();
        updateCodeKeys();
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
                .setMessage("This file has unsaved changes. Close it anyway?")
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
        tabStrip.removeAllViews();
        View activeTab = null;
        for (final Doc d : docs) {
            LinearLayout tab = new LinearLayout(this);
            tab.setOrientation(LinearLayout.HORIZONTAL);
            tab.setGravity(Gravity.CENTER_VERTICAL);
            tab.setPadding(dp(12), dp(8), dp(6), dp(8));
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(d == active ? cBg : 0);
            bg.setCornerRadii(new float[]{dp(10), dp(10), dp(10), dp(10), 0, 0, 0, 0});
            GradientDrawable mask = new GradientDrawable();
            mask.setColor(0xFFFFFFFF);
            mask.setCornerRadii(new float[]{dp(10), dp(10), dp(10), dp(10), 0, 0, 0, 0});
            tab.setBackground(new RippleDrawable(ColorStateList.valueOf(rippleColor()), bg, mask));
            LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(-2, -2);
            tp.setMargins(0, 0, dp(4), 0);
            tp.gravity = Gravity.BOTTOM;
            TextView dot = new TextView(this);
            dot.setText(d.dirty ? "●" : "");
            dot.setTextColor(cAmber);
            dot.setTextSize(11);
            dot.setPadding(0, 0, d.dirty ? dp(6) : 0, 0);
            TextView label = new TextView(this);
            label.setText(d.name);
            label.setTextSize(13);
            label.setTypeface(null, d == active ? Typeface.BOLD : Typeface.NORMAL);
            label.setTextColor(d == active ? cText : cMuted);
            label.setSingleLine(true);
            label.setMaxWidth(dp(150));
            label.setEllipsize(TextUtils.TruncateAt.END);
            IconView close = new IconView("close", false);
            close.iconDp = 14;
            close.color = cMuted;
            close.setContentDescription("Close " + d.name);
            tab.addView(dot);
            tab.addView(label);
            tab.addView(close, new LinearLayout.LayoutParams(dp(28), dp(28)));
            tab.setOnClickListener(v -> switchDoc(d));
            close.setOnClickListener(v -> closeDoc(d));
            tabStrip.addView(tab, tp);
            if (d == active) activeTab = tab;
        }
        IconView plus = new IconView("plus", false);
        plus.iconDp = 20;
        plus.color = cMuted;
        plus.setContentDescription("New file");
        plus.setOnClickListener(v -> addDoc(newDoc(uniqueName("untitled", "txt"), "", false)));
        LinearLayout.LayoutParams pp = new LinearLayout.LayoutParams(dp(36), dp(36));
        pp.gravity = Gravity.BOTTOM;
        tabStrip.addView(plus, pp);
        updateTopBarState();
        final View ft = activeTab;
        if (ft != null) {
            tabScroll.post(() -> {
                int target = ft.getLeft() - (tabScroll.getWidth() - ft.getWidth()) / 2;
                tabScroll.smoothScrollTo(Math.max(0, target), 0);
            });
        }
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
        if (active == null || active.readOnly) return;
        boolean changed = false;
        if (!active.dirty) { active.dirty = true; changed = true; }
        if (active.uri == null && !active.typeLocked && extOf(active.name).equals("txt")) scheduleType();
        if (changed) renderTabs();
        updatePos();
        updateStats();
        if (findOpen) computeMatches(false);
        scheduleHighlight();
        scheduleWidth();
        scheduleSave();
    }

    private void scheduleType() {
        if (typeTask != null) handler.removeCallbacks(typeTask);
        typeTask = () -> detectActiveType();
        handler.postDelayed(typeTask, 400);
    }

    private void detectActiveType() {
        if (active == null || active.uri != null || active.typeLocked || !extOf(active.name).equals("txt")) return;
        String t = sniffType(editor.getText().toString());
        if (t.equals(active.type)) return;
        active.type = t;
        if (active.name.matches("untitled(-\\d+)\\.txt")) {
            String renamed = uniqueName("untitled", t);
            if (!renamed.equals(active.name)) active.name = renamed;
        }
        renderTabs();
        updatePos();
        scheduleHighlight();
    }

    private void ensureLines() {
        if (!linesDirty) return;
        Editable e = editor.getText();
        int n = e.length();
        int c = 0;
        int[] arr = newlines;
        for (int i = 0; i < n; i++) {
            if (e.charAt(i) == '\n') {
                if (c == arr.length) {
                    arr = Arrays.copyOf(arr, arr.length * 2);
                    newlines = arr;
                }
                arr[c++] = i;
            }
        }
        newlineCount = c;
        linesDirty = false;
    }

    private int lineAt(int offset) {
        ensureLines();
        int lo = 0, hi = newlineCount;
        while (lo < hi) {
            int mid = (lo + hi) >>> 1;
            if (newlines[mid] < offset) lo = mid + 1;
            else hi = mid;
        }
        return lo + 1;
    }

    private void updatePos() {
        if (active == null) return;
        int cur = Math.min(Math.max(0, editor.getSelectionStart()), editor.length());
        int line = lineAt(cur);
        int ls = line <= 1 ? 0 : newlines[line - 2] + 1;
        String prefix = active.readOnly ? "RO · " : "";
        posText.setText(prefix + active.type.toUpperCase() + "  ·  Ln " + line + ", Col " + (cur - ls + 1));
    }

    private void updateStats() {
        ensureLines();
        int len = editor.length();
        int lines = len == 0 ? 0 : newlineCount + 1;
        statsText.setText(lines + (lines == 1 ? " line" : " lines") + " · " + len + " chars");
    }

    private void handleTab(boolean shift) {
        if (!guardEdit()) return;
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
            String text = editor.getText().toString();
            float max = 0;
            int from = 0;
            while (true) {
                int nl = text.indexOf('\n', from);
                int end = nl < 0 ? text.length() : nl;
                max = Math.max(max, p.measureText(text, from, end));
                if (nl < 0) break;
                from = nl + 1;
            }
            width = Math.max(viewport, (int) max + editor.getPaddingLeft() + editor.getPaddingRight() + dp(24));
        }
        editor.setLayoutParams(new HorizontalScrollView.LayoutParams(width, -2));
        hScroll.setHorizontalScrollBarEnabled(!wrap);
    }

    private void scheduleHighlight() {
        if (highlightTask != null) handler.removeCallbacks(highlightTask);
        highlightTask = () -> applyHighlight();
        handler.postDelayed(highlightTask, 250);
    }

    private void computeHighlightWindow(String t) {
        int len = t.length();
        if (len <= HL_WINDOW) {
            hlFrom = 0;
            hlTo = len;
            return;
        }
        int center = Math.max(0, Math.min(editor.getSelectionStart(), len));
        Layout layout = editor.getLayout();
        if (layout != null && vScroll != null && vScroll.getHeight() > 0) {
            int y = vScroll.getScrollY() + vScroll.getHeight() / 2 - editor.getTotalPaddingTop();
            int line = layout.getLineForVertical(Math.max(0, y));
            int visible = layout.getLineStart(line);
            if (Math.abs(visible - center) > HL_WINDOW / 2) center = visible;
        }
        int from = Math.max(0, center - HL_WINDOW / 2);
        int to = Math.min(len, from + HL_WINDOW);
        from = Math.max(0, to - HL_WINDOW);
        if (from > 0) {
            int nl = t.lastIndexOf('\n', from);
            from = nl >= 0 ? nl + 1 : from;
        }
        if (to < len) {
            int nl = t.indexOf('\n', to);
            to = nl >= 0 ? nl : to;
        }
        hlFrom = from;
        hlTo = to;
    }

    private void applyHighlight() {
        if (active == null) return;
        Editable e = editor.getText();
        ForegroundColorSpan[] old = e.getSpans(0, e.length(), ForegroundColorSpan.class);
        for (ForegroundColorSpan s : old) e.removeSpan(s);
        if (!highlight || active.type.equals("txt")) return;
        String t = e.toString();
        computeHighlightWindow(t);
        String type = active.type;
        if (type.equals("html")) {
            highlightHtml(e, t);
            return;
        }
        if (type.equals("php") || type.equals("xml")) {
            span(e, t, "</?[a-zA-Z][^>\\s]*", cTag);
            span(e, t, "\\s[a-zA-Z-]+(?==)", cKw);
            span(e, t, "\"[^\"]*\"|'[^']*'", cStr);
            if (type.equals("php")) {
                span(e, t, "\\$[a-zA-Z_]\\w*", cTag);
                span(e, t, "\\b(echo|function|return|if|else|foreach|while|class|new|public|private|static|try|catch|as|use|namespace|true|false|null|require|include|isset|empty|array)\\b", cKw);
            }
            span(e, t, "<!--[\\s\\S]*?-->", cCom);
            return;
        }
        if (type.equals("css")) {
            span(e, t, "[.#]?[a-zA-Z][\\w-]*(?=\\s*[,{])", cTag);
            span(e, t, "[a-zA-Z-]+(?=\\s*:)", cKw);
            span(e, t, "\"[^\"]*\"|'[^']*'", cStr);
            span(e, t, "#[0-9a-fA-F]{3,8}\\b|\\b\\d+(\\.\\d+)?(px|em|rem|%|vh|vw|s|ms)?\\b", cNum);
            span(e, t, "/\\*[\\s\\S]*?\\*/", cCom);
            return;
        }
        if (type.equals("md")) {
            span(e, t, "(?m)^#{1,6} .*$", cTag);
            span(e, t, "\\*\\*[^*]+\\*\\*|`[^`]+`", cStr);
            span(e, t, "\\[[^\\]]+\\]\\([^)]+\\)", cKw);
            return;
        }
        if (type.equals("yaml")) {
            span(e, t, "(?m)^\\s*-?\\s*[a-zA-Z_][\\w-]*(?=\\s*:)", cTag);
            span(e, t, "\"[^\"]*\"|'[^']*'", cStr);
            span(e, t, "\\b(true|false|null|yes|no|on|off)\\b", cKw);
            span(e, t, "\\b\\d+(\\.\\d+)?\\b", cNum);
            span(e, t, "#[^\\n]*", cCom);
            return;
        }
        if (type.equals("ini")) {
            span(e, t, "(?m)^\\s*\\[[^\\]\\n]+\\]", cTag);
            span(e, t, "(?m)^\\s*[A-Za-z_][\\w.-]*(?=\\s*[=:])", cKw);
            span(e, t, "\"[^\"]*\"|'[^']*'", cStr);
            span(e, t, "\\b\\d+(\\.\\d+)?\\b", cNum);
            span(e, t, "(?m)[#;][^\\n]*", cCom);
            return;
        }
        if (type.equals("make")) {
            span(e, t, "(?m)^[A-Za-z0-9_./%+-]+(?=\\s*:(?!=))", cTag);
            span(e, t, "\\$[({][^)}]*[)}]|\\$[@<^?*%]", cNum);
            span(e, t, "\\b(ifeq|ifneq|ifdef|ifndef|else|endif|include|define|endef|export|unexport|override|vpath)\\b", cKw);
            span(e, t, "\"[^\"]*\"|'[^']*'", cStr);
            span(e, t, "#[^\\n]*", cCom);
            return;
        }
        if (type.equals("docker")) {
            span(e, t, "(?im)^\\s*(FROM|RUN|CMD|LABEL|MAINTAINER|EXPOSE|ENV|ADD|COPY|ENTRYPOINT|VOLUME|USER|WORKDIR|ARG|ONBUILD|STOPSIGNAL|HEALTHCHECK|SHELL)\\b", cKw);
            span(e, t, "\"[^\"]*\"|'[^']*'", cStr);
            span(e, t, "\\$\\{?[A-Za-z_]\\w*\\}?", cTag);
            span(e, t, "(?m)^\\s*#[^\\n]*", cCom);
            return;
        }
        if (type.equals("diff")) {
            span(e, t, "(?m)^\\+[^\\n]*", cStr);
            span(e, t, "(?m)^-[^\\n]*", cRed);
            span(e, t, "(?m)^@@[^\\n]*", cTag);
            span(e, t, "(?m)^(diff|index|---|\\+\\+\\+)[^\\n]*", cCom);
            return;
        }
        span(e, t, "\"(?:\\\\.|[^\"\\\\])*\"|'(?:\\\\.|[^'\\\\])*'|`(?:\\\\.|[^`\\\\])*`", cStr);
        span(e, t, keywordsFor(type), cKw);
        span(e, t, "\\b0[xX][0-9a-fA-F]+\\b|\\b\\d+(\\.\\d+)?[fFlLuU]*\\b", cNum);
        if (type.equals("json")) span(e, t, "\"[^\"]+\"(?=\\s*:)", cTag);
        if (type.equals("sh")) span(e, t, "\\$\\{?[a-zA-Z_]\\w*\\}?|\\$[0-9@#?]", cTag);
        if (type.equals("py")) span(e, t, "@[a-zA-Z_]\\w*", cTag);
        if (type.equals("perl")) span(e, t, "[$@%][a-zA-Z_]\\w*", cTag);
        if (type.equals("ruby")) span(e, t, ":[a-zA-Z_]\\w*|@{1,2}[a-zA-Z_]\\w*", cTag);
        if (type.equals("powershell")) span(e, t, "\\$\\{?[\\w:]+\\}?", cTag);
        if (type.equals("bat")) {
            span(e, t, "%[\\w~]+%|%%[\\w~]+", cTag);
            span(e, t, "(?m)^\\s*:\\w+", cTag);
        }
        if (type.equals("graphql")) span(e, t, "\\$[a-zA-Z_]\\w*", cTag);
        if (type.equals("elixir")) span(e, t, ":[a-zA-Z_]\\w*|@[a-zA-Z_]\\w*", cTag);
        if (type.equals("clojure")) span(e, t, ":[a-zA-Z_][\\w-]*", cTag);
        if (type.equals("rust")) span(e, t, "\\b[a-zA-Z_]\\w*!(?!=)", cTag);
        if (type.equals("asm")) span(e, t, "(?m)^[A-Za-z_.][\\w.]*:", cTag);
        if (type.equals("hcl")) span(e, t, "\\b(var|local|module|data|count|each)\\.[\\w-]+", cTag);
        span(e, t, commentsFor(type), cCom);
    }

    private void highlightHtml(Editable e, String t) {
        List<Region> regions = new ArrayList<Region>();
        Matcher ms = Pattern.compile("(?is)<script\\b([^>]*)>(.*?)</script\\s*>").matcher(t);
        while (ms.find()) {
            String attrs = ms.group(1).toLowerCase();
            String lang = attrs.contains("application/json") ? "json" : "js";
            regions.add(new Region(ms.start(2), ms.end(2), lang));
        }
        ms = Pattern.compile("(?is)<style\\b[^>]*>(.*?)</style\\s*>").matcher(t);
        while (ms.find()) regions.add(new Region(ms.start(1), ms.end(1), "css"));
        ms = Pattern.compile("(?s)<\\?php(.*?)(?:\\?>|$)").matcher(t);
        while (ms.find()) regions.add(new Region(ms.start(1), ms.end(1), "php"));
        Collections.sort(regions, (a, b) -> Integer.compare(a.start, b.start));
        int pos = hlFrom;
        for (Region r : regions) {
            if (r.end <= hlFrom || r.start >= hlTo) continue;
            int rs = Math.max(r.start, hlFrom);
            int re = Math.min(r.end, hlTo);
            if (rs < pos) {
                highlightCodeRegion(e, t, pos, re, r.type);
                pos = re;
                continue;
            }
            highlightHtmlSegment(e, t, pos, rs);
            highlightCodeRegion(e, t, rs, re, r.type);
            pos = re;
        }
        highlightHtmlSegment(e, t, pos, hlTo);
    }

    private void highlightHtmlSegment(Editable e, String t, int from, int to) {
        spanSub(e, t, from, to, "</?[a-zA-Z][^>\\s]*", cTag);
        spanSub(e, t, from, to, "\\s[a-zA-Z-]+(?==)", cKw);
        spanSub(e, t, from, to, "\"[^\"]*\"|'[^']*'", cStr);
        spanSub(e, t, from, to, "<!--[\\s\\S]*?-->", cCom);
    }

    private void highlightCodeRegion(Editable e, String t, int from, int to, String type) {
        if (from >= to) return;
        if (type.equals("css")) {
            spanSub(e, t, from, to, "[.#]?[a-zA-Z][\\w-]*(?=\\s*[,{])", cTag);
            spanSub(e, t, from, to, "[a-zA-Z-]+(?=\\s*:)", cKw);
            spanSub(e, t, from, to, "\"[^\"]*\"|'[^']*'", cStr);
            spanSub(e, t, from, to, "#[0-9a-fA-F]{3,8}\\b|\\b\\d+(\\.\\d+)?(px|em|rem|%|vh|vw|s|ms)?\\b", cNum);
            spanSub(e, t, from, to, "/\\*[\\s\\S]*?\\*/", cCom);
            return;
        }
        if (type.equals("php")) {
            spanSub(e, t, from, to, "\\$[a-zA-Z_]\\w*", cTag);
            spanSub(e, t, from, to, "\\b(echo|function|return|if|else|foreach|while|class|new|public|private|static|try|catch|as|use|namespace|true|false|null|require|include|isset|empty|array)\\b", cKw);
            spanSub(e, t, from, to, "\"(?:\\\\.|[^\"\\\\])*\"|'(?:\\\\.|[^'\\\\])*'", cStr);
            spanSub(e, t, from, to, "\\b\\d+(\\.\\d+)?\\b", cNum);
            spanSub(e, t, from, to, "//[^\\n]*|#[^\\n]*|/\\*[\\s\\S]*?\\*/", cCom);
            return;
        }
        if (type.equals("json")) {
            spanSub(e, t, from, to, "\"(?:\\\\.|[^\"\\\\])*\"", cStr);
            spanSub(e, t, from, to, "\"[^\"]+\"(?=\\s*:)", cTag);
            spanSub(e, t, from, to, "\\b(true|false|null)\\b", cKw);
            spanSub(e, t, from, to, "\\b\\d+(\\.\\d+)?\\b", cNum);
            return;
        }
        spanSub(e, t, from, to, "\"(?:\\\\.|[^\"\\\\])*\"|'(?:\\\\.|[^'\\\\])*'|`(?:\\\\.|[^`\\\\])*`", cStr);
        spanSub(e, t, from, to, keywordsFor("js"), cKw);
        spanSub(e, t, from, to, "\\b0[xX][0-9a-fA-F]+\\b|\\b\\d+(\\.\\d+)?[fFlLuU]*\\b", cNum);
        spanSub(e, t, from, to, "/\\*[\\s\\S]*?\\*/|//[^\\n]*", cCom);
    }

    private String commentsFor(String type) {
        switch (type) {
            case "py": case "sh": case "ruby": case "perl": case "r": case "elixir":
            case "powershell": case "graphql":
                return "#[^\\n]*";
            case "hcl": return "#[^\\n]*|//[^\\n]*";
            case "lua": return "--\\[\\[[\\s\\S]*?\\]\\]|--[^\\n]*";
            case "haskell": return "\\{-[\\s\\S]*?-\\}|--[^\\n]*";
            case "clojure": return ";[^\\n]*";
            case "sql": return "--[^\\n]*|/\\*[\\s\\S]*?\\*/";
            case "fsharp": return "\\(\\*[\\s\\S]*?\\*\\)|//[^\\n]*";
            case "bat": return "(?im)^\\s*(rem\\b|::)[^\\n]*";
            case "asm": return ";[^\\n]*|#[^\\n]*";
            default: return "/\\*[\\s\\S]*?\\*/|//[^\\n]*";
        }
    }

    private String keywordsFor(String type) {
        String words;
        switch (type) {
            case "py":
                words = "def|class|return|if|elif|else|for|while|import|from|as|with|try|except|finally|raise|pass|break|continue|lambda|yield|global|assert|del|in|is|not|and|or|True|False|None|async|await|print|len|range|self";
                break;
            case "sql":
                return "(?i)\\b(select|from|where|insert|into|values|update|set|delete|create|table|drop|alter|add|primary|key|foreign|references|join|left|right|inner|outer|on|group|by|order|having|limit|offset|as|and|or|not|null|is|in|like|between|exists|case|when|then|else|end|distinct|union|all|count|sum|avg|max|min|index|view|begin|commit|rollback)\\b";
            case "sh":
                words = "if|then|else|elif|fi|for|while|until|do|done|case|esac|function|return|exit|echo|printf|read|local|export|source|set|shift|test|in";
                break;
            case "go":
                words = "package|import|func|return|if|else|for|range|switch|case|default|break|continue|go|defer|chan|select|map|struct|interface|type|const|var|nil|true|false|make|new|len|cap|append|copy|delete|panic|recover|fallthrough|goto|byte|rune|string|int|int8|int16|int32|int64|uint|uint8|uint16|uint32|uint64|uintptr|float32|float64|bool|error";
                break;
            case "rust":
                words = "fn|let|mut|const|static|struct|enum|impl|trait|pub|use|mod|crate|self|Self|super|match|if|else|for|while|loop|break|continue|return|move|ref|as|in|where|dyn|unsafe|async|await|type|Box|Vec|String|Option|Result|Some|None|Ok|Err|true|false|u8|u16|u32|u64|u128|usize|i8|i16|i32|i64|i128|isize|f32|f64|bool|char|str";
                break;
            case "ruby":
                words = "def|end|class|module|if|elsif|else|unless|while|until|for|in|do|begin|rescue|ensure|raise|return|yield|then|case|when|require|require_relative|include|extend|attr_accessor|attr_reader|attr_writer|puts|print|nil|true|false|self|super|lambda|proc|new|and|or|not|defined|block_given|loop|each|map|select|reject";
                break;
            case "swift":
                words = "func|let|var|class|struct|enum|protocol|extension|import|return|if|else|guard|for|while|repeat|switch|case|default|break|continue|in|where|do|try|catch|throw|throws|defer|init|deinit|self|super|nil|true|false|public|private|internal|fileprivate|open|static|final|override|mutating|weak|unowned|lazy|some|any|async|await|actor|typealias|associatedtype|as|is|print|Int|Double|String|Bool|Array|Dictionary|Optional";
                break;
            case "dart":
                words = "import|export|library|part|class|abstract|extends|implements|with|mixin|enum|void|int|double|num|String|bool|var|final|const|static|late|dynamic|Future|Stream|async|await|yield|if|else|for|while|do|switch|case|default|break|continue|return|try|catch|finally|throw|rethrow|new|this|super|null|true|false|factory|operator|get|set|required|typedef|print|List|Map|Set";
                break;
            case "lua":
                words = "function|end|local|if|then|else|elseif|for|while|do|repeat|until|return|break|in|and|or|not|nil|true|false|goto|print|pairs|ipairs|require|table|string|math";
                break;
            case "perl":
                words = "my|our|local|sub|if|elsif|else|unless|while|until|for|foreach|do|last|next|redo|return|use|require|package|print|printf|say|die|warn|chomp|push|pop|shift|unshift|keys|values|each|map|grep|sort|join|split|defined|undef|eval|BEGIN|END";
                break;
            case "r":
                words = "function|if|else|for|while|repeat|break|next|return|in|TRUE|FALSE|NULL|NA|Inf|NaN|library|require|source|print|paste|paste0|list|data.frame|matrix|vector|factor|apply|sapply|lapply|tapply|switch|tryCatch|stop|warning|message";
                break;
            case "scala":
                words = "def|val|var|class|object|trait|extends|with|import|package|if|else|for|while|do|match|case|yield|return|new|this|super|override|abstract|final|sealed|implicit|lazy|type|try|catch|finally|throw|throws|null|true|false|Option|Some|None|List|Seq|Map|Set|String|Int|Double|Boolean|Unit|Any|AnyRef|Nothing";
                break;
            case "groovy":
                words = "def|class|interface|trait|extends|implements|import|package|if|else|for|while|switch|case|default|break|continue|return|try|catch|finally|throw|throws|new|this|super|null|true|false|static|final|abstract|public|private|protected|void|in|as|instanceof|assert|String|List|Map";
                break;
            case "powershell":
                return "(?i)\\b(function|param|begin|process|end|if|elseif|else|switch|for|foreach|while|do|until|break|continue|return|exit|try|catch|finally|throw|trap|filter|in|not|and|or|xor|Write-Host|Write-Output|Write-Error|Write-Warning|New-Object|Import-Module|Export-ModuleMember|Set-Variable|Get-Content|Set-Content|true|false)\\b";
            case "bat":
                return "(?i)\\b(echo|set|setlocal|endlocal|if|else|for|in|do|goto|call|exit|pause|shift|start|cd|md|rd|del|copy|move|ren|type|not|exist|defined|errorlevel|equ|neq|lss|leq|gtr|geq)\\b";
            case "graphql":
                words = "query|mutation|subscription|fragment|on|schema|type|interface|union|enum|input|scalar|extend|implements|directive|true|false|null|String|Int|Float|Boolean|ID";
                break;
            case "proto":
                words = "syntax|package|import|option|message|service|rpc|returns|enum|oneof|map|repeated|optional|required|reserved|extend|stream|true|false|double|float|int32|int64|uint32|uint64|sint32|sint64|fixed32|fixed64|sfixed32|sfixed64|bool|string|bytes";
                break;
            case "elixir":
                words = "def|defp|defmodule|defmacro|defstruct|defprotocol|defimpl|do|end|if|else|unless|cond|case|when|with|for|fn|receive|after|rescue|catch|try|raise|throw|import|alias|require|use|nil|true|false|and|or|not|in|quote|unquote|spawn|send|self|IO|Enum|Map|String";
                break;
            case "haskell":
                words = "module|where|import|data|type|newtype|class|instance|deriving|do|let|in|case|of|if|then|else|otherwise|True|False|Nothing|Just|Left|Right|return|pure|undefined|error|show|read|print|putStrLn|Int|Integer|String|Bool|Char|Float|Double|Maybe|Either|IO";
                break;
            case "clojure":
                words = "def|defn|defmacro|defonce|defmulti|defmethod|defprotocol|defrecord|deftype|let|letfn|if|when|cond|condp|case|do|fn|loop|recur|doseq|dotimes|for|while|try|catch|finally|throw|quote|ns|require|use|import|nil|true|false";
                break;
            case "fsharp":
                words = "let|mutable|rec|fun|function|match|with|if|then|elif|else|for|while|do|done|begin|end|module|namespace|open|type|member|static|abstract|override|interface|inherit|new|try|finally|raise|yield|return|val|of|when|as|in|upcast|downcast|true|false|null|unit|async";
                break;
            case "asm":
                return "(?i)\\b(section|segment|global|extern|db|dw|dd|dq|resb|resw|resd|resq|equ|times|align|bits|use16|use32|use64|mov|add|sub|mul|div|inc|dec|cmp|jmp|je|jne|jz|jnz|jg|jl|jge|jle|call|ret|push|pop|lea|int|nop|xor|or|and|test|shl|shr)\\b";
            case "hcl":
                words = "resource|data|variable|output|module|provider|terraform|locals|backend|required_providers|required_version|source|version|count|for_each|depends_on|lifecycle|true|false|null";
                break;
            case "java": case "kt": case "c": case "cpp": case "cs":
                words = "public|private|protected|static|final|void|int|long|double|float|boolean|bool|char|byte|short|class|interface|enum|extends|implements|new|return|if|else|for|while|do|switch|case|break|continue|try|catch|finally|throw|throws|import|package|namespace|using|struct|union|typedef|const|unsigned|signed|virtual|override|abstract|fun|val|var|object|companion|when|is|in|as|this|super|null|true|false|String|async|await|internal|sealed|data|init|sizeof|auto|template|typename|nullptr|foreach|get|set";
                break;
            default:
                words = "const|let|var|function|return|if|else|for|while|class|new|import|from|export|default|await|async|true|false|null|undefined|this|typeof|instanceof|switch|case|break|continue|try|catch|throw|interface|type|enum|extends|implements|public|private|readonly|void";
        }
        return "\\b(" + words + ")\\b";
    }

    private void span(Editable e, String t, String regex, int color) {
        spanSub(e, t, hlFrom, hlTo, regex, color);
    }

    private void spanSub(Editable e, String t, int from, int to, String regex, int color) {
        if (from >= to) return;
        Matcher m = Pattern.compile(regex).matcher(t.substring(from, to));
        while (m.find()) {
            e.setSpan(new ForegroundColorSpan(color), from + m.start(), from + m.end(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
    }

    private int rippleColor() {
        return (cText & 0x00FFFFFF) | 0x1E000000;
    }

    private Drawable rowRipple() {
        return new RippleDrawable(ColorStateList.valueOf(rippleColor()), null, new ColorDrawable(0xFFFFFFFF));
    }

    private Drawable ovalRipple(Drawable content) {
        GradientDrawable mask = new GradientDrawable();
        mask.setShape(GradientDrawable.OVAL);
        mask.setColor(0xFFFFFFFF);
        return new RippleDrawable(ColorStateList.valueOf(rippleColor()), content, mask);
    }

    private Drawable btnBg(int fill, int stroke) {
        GradientDrawable content = round(fill, stroke, 10);
        GradientDrawable mask = new GradientDrawable();
        mask.setCornerRadius(dp(10));
        mask.setColor(0xFFFFFFFF);
        return new RippleDrawable(ColorStateList.valueOf(rippleColor()), content, mask);
    }

    private void applyTheme() {
        if (dark) {
            cBg = 0xFF0F1116; cSurface = 0xFF161922; cSurface2 = 0xFF1C202B; cBorder = 0xFF272C38;
            cText = 0xFFE7E9F0; cMuted = 0xFF8F97AB; cAccent = 0xFF1098AD; cAccentInk = 0xFFFFFFFF;
            cAmber = 0xFFE2C08D; cRed = 0xFFF47067; cKw = 0xFFC792EA; cStr = 0xFFC3E88D;
            cCom = 0xFF697098; cNum = 0xFFF78C6C; cTag = 0xFF66D9E8;
        } else {
            cBg = 0xFFF4F6F9; cSurface = 0xFFFFFFFF; cSurface2 = 0xFFECEFF4; cBorder = 0xFFD7DCE6;
            cText = 0xFF171A21; cMuted = 0xFF667085; cAccent = 0xFF0B7285; cAccentInk = 0xFFFFFFFF;
            cAmber = 0xFFB7791F; cRed = 0xFFD92D20; cKw = 0xFF7C3AED; cStr = 0xFF15803D;
            cCom = 0xFF94A3B8; cNum = 0xFFEA580C; cTag = 0xFF0B7285;
        }
        root.setBackgroundColor(cBg);
        mainCol.setBackgroundColor(cBg);
        topBar.setBackgroundColor(cSurface);
        tabScroll.setBackgroundColor(cSurface);
        tabDivider.setBackgroundColor(cBorder);
        findDivider.setBackgroundColor(cBorder);
        statusDivider.setBackgroundColor(cBorder);
        findBar.setBackgroundColor(cSurface);
        statusBar.setBackgroundColor(cSurface);
        codeScroll.setBackgroundColor(cSurface);
        drawer.setBackgroundColor(cSurface);
        rightPane.setBackgroundColor(cSurface);
        previewBox.setBackgroundColor(cSurface);
        previewBar.setBackgroundColor(cSurface);
        previewNotice.setBackgroundColor(cSurface2);
        vScroll.setBackgroundColor(cBg);
        hScroll.setBackgroundColor(cBg);
        editor.setTextColor(cText);
        editor.setHintTextColor(cMuted);
        if (Build.VERSION.SDK_INT >= 29) {
            GradientDrawable cursor = new GradientDrawable();
            cursor.setColor(cAccent);
            cursor.setSize(dp(2), dp(20));
            editor.setTextCursorDrawable(cursor);
        }
        previewTitle.setTextColor(cText);
        previewNoticeText.setTextColor(cText);
        posText.setTextColor(cMuted);
        statsText.setTextColor(cMuted);
        findCount.setTextColor(cMuted);
        for (EditText in : new EditText[]{findInput, replaceInput}) {
            in.setBackground(round(cSurface2, cBorder, 10));
            in.setTextColor(cText);
            in.setHintTextColor(cMuted);
        }
        for (IconView iv : iconViews) {
            if (iv == closePreviewBtn) iv.color = cAccentInk;
            else if ("danger".equals(iv.getTag())) iv.color = cRed;
            else if ("muted".equals(iv.getTag()) || "findBtn".equals(iv.getTag())) iv.color = cMuted;
            else iv.color = cText;
            if ("findBtn".equals(iv.getTag())) {
                iv.setBackground(new RippleDrawable(ColorStateList.valueOf(rippleColor()),
                        round(cSurface2, cBorder, 10), btnMask()));
            } else if ("iconBtn".equals(iv.getTag())) {
                iv.setBackground(rowRipple());
            }
            iv.invalidate();
        }
        GradientDrawable reloadBg = new GradientDrawable();
        reloadBg.setShape(GradientDrawable.OVAL);
        reloadBg.setColor(cSurface2);
        reloadBg.setStroke(dp(1), cBorder);
        reloadBtn.setBackground(ovalRipple(reloadBg));
        GradientDrawable closeBg = new GradientDrawable();
        closeBg.setShape(GradientDrawable.OVAL);
        closeBg.setColor(cAccent);
        closePreviewBtn.setBackground(ovalRipple(closeBg));
        for (Button b : normalBtns) {
            b.setTextColor(cText);
            b.setBackground(btnBg(cSurface2, cBorder));
        }
        for (Button b : accentBtns) {
            b.setTextColor(cAccentInk);
            b.setBackground(btnBg(cAccent, cAccent));
        }
        updateCaseBtn();
        updateOnlineBtn();
        updateTopBarState();
        getWindow().setStatusBarColor(0xFF000000);
        getWindow().setNavigationBarColor(cSurface);
        int flags = getWindow().getDecorView().getSystemUiVisibility();
        flags &= ~View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
        if (dark) flags &= ~View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
        else flags |= View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
        getWindow().getDecorView().setSystemUiVisibility(flags);
        editor.invalidate();
    }

    private GradientDrawable btnMask() {
        GradientDrawable mask = new GradientDrawable();
        mask.setCornerRadius(dp(10));
        mask.setColor(0xFFFFFFFF);
        return mask;
    }

    private GradientDrawable round(int fill, int stroke, int radius) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(dp(radius));
        g.setStroke(dp(1), stroke);
        return g;
    }

    private void openDrawer() {
        hideKeyboardAndHandle();
        buildDrawer();
        rightPane.setVisibility(View.GONE);
        scrim.setVisibility(View.VISIBLE);
        drawer.setVisibility(View.VISIBLE);
        drawer.setTranslationX(-dp(300));
        drawer.animate().translationX(0).setDuration(200).start();
    }

    private void openRightPane() {
        if (active == null) return;
        hideKeyboardAndHandle();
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

    private String docMeta() {
        StringBuilder meta = new StringBuilder(active.type.toUpperCase());
        meta.append(active.dirty ? "  ·  Unsaved" : "  ·  Saved");
        if (!"UTF-8".equals(active.charset)) meta.append("  ·  ").append(active.charset);
        if (active.readOnly) meta.append("  ·  Read-only");
        return meta.toString();
    }

    private void addActiveHeader(LinearLayout inner) {
        if (active == null) return;
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(0, 0, 0, dp(10));
        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextView dot = new TextView(this);
        dot.setText(active.dirty ? "●" : "○");
        dot.setTextSize(13);
        dot.setTextColor(active.dirty ? cAmber : cMuted);
        dot.setPadding(0, 0, dp(8), 0);
        TextView name = new TextView(this);
        name.setText(active.name);
        name.setTextSize(16);
        name.setTypeface(null, Typeface.BOLD);
        name.setTextColor(cText);
        name.setSingleLine(true);
        name.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        top.addView(dot);
        top.addView(name, new LinearLayout.LayoutParams(0, -2, 1f));
        TextView meta = new TextView(this);
        meta.setText(docMeta());
        meta.setTextSize(12);
        meta.setTextColor(cMuted);
        meta.setSingleLine(true);
        meta.setEllipsize(TextUtils.TruncateAt.END);
        meta.setPadding(dp(21), dp(2), 0, 0);
        row.addView(top);
        row.addView(meta);
        inner.addView(row);
    }

    private void buildDrawer() {
        final int restoreY = drawer.getChildCount() > 0 ? drawer.getChildAt(0).getScrollY() : 0;
        LinearLayout inner = new LinearLayout(this);
        paneScroll(drawer, inner);
        addActiveHeader(inner);
        inner.addView(sectionLabel("FILE"));
        View newBtn = paneRow("New file", null);
        View openBtn = paneRow("Open file", null);
        View saveBtn = paneRow("Save", active == null || !active.dirty ? "muted" : null);
        View saveAsBtn = paneRow("Save as", null);
        View saveAllBtn = paneRow("Save all", null);
        inner.addView(newBtn);
        inner.addView(openBtn);
        inner.addView(saveBtn);
        inner.addView(saveAsBtn);
        inner.addView(saveAllBtn);
        newBtn.setOnClickListener(v -> { closePanes(); addDoc(newDoc(uniqueName("untitled", "txt"), "", false)); });
        openBtn.setOnClickListener(v -> { closePanes(); pickOpen(); });
        saveBtn.setOnClickListener(v -> { closePanes(); saveDoc(false); });
        saveAsBtn.setOnClickListener(v -> { closePanes(); saveDoc(true); });
        saveAllBtn.setOnClickListener(v -> { closePanes(); saveAll(); });
        inner.addView(sectionLabel("RECENT"));
        List<String[]> recents = loadRecents();
        if (recents.isEmpty()) {
            TextView empty = new TextView(this);
            empty.setText("Files you open will appear here");
            empty.setTextSize(13);
            empty.setTextColor(cMuted);
            empty.setPadding(0, dp(2), 0, dp(6));
            inner.addView(empty);
        }
        for (final String[] r : recents) {
            View b = paneRow(r[1], null);
            b.setOnClickListener(v -> { closePanes(); openUri(Uri.parse(r[0])); });
            inner.addView(b);
        }
        if (!recents.isEmpty()) {
            View clearHist = paneRow("Clear history", "danger");
            clearHist.setOnClickListener(v -> new AlertDialog.Builder(this)
                .setTitle("Clear history")
                .setMessage("Remove all recent files from this list? Open files are not affected.")
                .setPositiveButton("Clear", (di, w) -> {
                    prefs.edit().remove("recents").apply();
                    buildDrawer();
                })
                .setNegativeButton("Cancel", null)
                .show());
            inner.addView(clearHist);
        }
        inner.addView(sectionLabel("SETTINGS"));
        addThemeSlider(inner);
        inner.addView(settingRow("Word wrap", wrap ? "On" : "Off", () -> {
            wrap = !wrap;
            prefs.edit().putBoolean("wrap", wrap).apply();
            updateEditorWidth();
            buildDrawer();
        }));
        inner.addView(settingRow("Line numbers", showLines ? "On" : "Off", () -> {
            showLines = !showLines;
            prefs.edit().putBoolean("lines", showLines).apply();
            applyEditorPadding();
            updateEditorWidth();
            editor.invalidate();
            buildDrawer();
        }));
        inner.addView(settingRow("Syntax colors", highlight ? "On" : "Off", () -> {
            highlight = !highlight;
            prefs.edit().putBoolean("highlight", highlight).apply();
            scheduleHighlight();
            buildDrawer();
        }));
        inner.addView(settingRow("Current line", currentLine ? "On" : "Off", () -> {
            currentLine = !currentLine;
            prefs.edit().putBoolean("currentLine", currentLine).apply();
            editor.invalidate();
            buildDrawer();
        }));
        inner.addView(settingRow("Code keys", codeKeys ? "On" : "Off", () -> {
            codeKeys = !codeKeys;
            prefs.edit().putBoolean("codeKeys", codeKeys).apply();
            updateCodeKeys();
            buildDrawer();
        }));
        LinearLayout fontRow = sliderHeader("Font size", fontSize + "sp");
        final TextView fontValue = (TextView) fontRow.getChildAt(1);
        inner.addView(fontRow);
        SeekBar fontSlider = makeSlider(11, fontSize - 11);
        fontSlider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar sb, int progress, boolean fromUser) {
                fontSize = progress + 11;
                fontValue.setText(fontSize + "sp");
                editor.setTextSize(fontSize);
                updateEditorWidth();
            }
            public void onStartTrackingTouch(SeekBar sb) {}
            public void onStopTrackingTouch(SeekBar sb) {
                prefs.edit().putInt("font", fontSize).apply();
            }
        });
        inner.addView(fontSlider);
        drawer.post(() -> {
            if (drawer.getChildCount() > 0) drawer.getChildAt(0).scrollTo(0, restoreY);
        });
    }

    private LinearLayout sliderHeader(String label, String value) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(40));
        row.setPadding(0, dp(8), 0, 0);
        TextView l = new TextView(this);
        l.setText(label);
        l.setTextSize(15);
        l.setTextColor(cText);
        TextView v = new TextView(this);
        v.setText(value);
        v.setTextSize(13);
        v.setTextColor(cMuted);
        v.setGravity(Gravity.END);
        row.addView(l, new LinearLayout.LayoutParams(0, -2, 1f));
        row.addView(v);
        return row;
    }

    private SeekBar makeSlider(int max, int progress) {
        SeekBar sb = new SeekBar(this);
        sb.setMax(max);
        sb.setProgress(progress);
        sb.setThumbOffset(0);
        sb.setPadding(dp(14), dp(6), dp(14), dp(10));
        sb.getProgressDrawable().setColorFilter(cAccent, PorterDuff.Mode.SRC_IN);
        if (sb.getThumb() != null) sb.getThumb().setColorFilter(cAccent, PorterDuff.Mode.SRC_IN);
        return sb;
    }

    private void addThemeSlider(LinearLayout box) {
        LinearLayout row = sliderHeader("Theme", themeName());
        final TextView value = (TextView) row.getChildAt(1);
        box.addView(row);
        SeekBar slider = makeSlider(2, themeMode);
        slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar sb, int progress, boolean fromUser) {
                if (!fromUser || progress == themeMode) return;
                themeMode = progress;
                prefs.edit().putInt("themeMode", themeMode).apply();
                dark = resolveDark();
                applyTheme();
                renderTabs();
                scheduleHighlight();
                value.setText(themeName());
            }
            public void onStartTrackingTouch(SeekBar sb) {}
            public void onStopTrackingTouch(SeekBar sb) { buildDrawer(); }
        });
        box.addView(slider);
        LinearLayout labels = new LinearLayout(this);
        labels.setOrientation(LinearLayout.HORIZONTAL);
        labels.setPadding(dp(4), 0, dp(4), dp(4));
        String[] names = {"System", "Day", "Night"};
        int[] gravities = {Gravity.START, Gravity.CENTER, Gravity.END};
        for (int i = 0; i < 3; i++) {
            TextView t = new TextView(this);
            t.setText(names[i]);
            t.setTextSize(12);
            t.setTextColor(themeMode == i ? cText : cMuted);
            if (themeMode == i) t.setTypeface(null, Typeface.BOLD);
            t.setGravity(gravities[i]);
            labels.addView(t, new LinearLayout.LayoutParams(0, -2, 1f));
        }
        box.addView(labels);
    }

    private String themeName() {
        return themeMode == 0 ? "System" : themeMode == 1 ? "Day" : "Night";
    }

    private void buildRightPane() {
        LinearLayout inner = new LinearLayout(this);
        paneScroll(rightPane, inner);
        addActiveHeader(inner);
        inner.addView(sectionLabel("EDIT"));
        View undoBtn = paneRow("Undo", null);
        View redoBtn = paneRow("Redo", null);
        View gotoBtn = paneRow("Go to line", null);
        inner.addView(undoBtn);
        inner.addView(redoBtn);
        inner.addView(gotoBtn);
        inner.addView(settingRow("Read-only", active.readOnly ? "On" : "Off", () -> {
            active.readOnly = !active.readOnly;
            updatePos();
            updateCodeKeys();
            updateTopBarState();
            editor.invalidate();
            saveSession();
            buildRightPane();
        }));
        undoBtn.setOnClickListener(v -> { closePanes(); if (guardEdit()) { editor.requestFocus(); editor.onTextContextMenuItem(android.R.id.undo); } });
        redoBtn.setOnClickListener(v -> { closePanes(); if (guardEdit()) { editor.requestFocus(); editor.onTextContextMenuItem(android.R.id.redo); } });
        gotoBtn.setOnClickListener(v -> { closePanes(); goToLine(); });
        inner.addView(sectionLabel("FILE"));
        View langBtn = paneRow("Language: " + active.type.toUpperCase(), null);
        View revertBtn = paneRow("Revert file", active.uri == null ? "muted" : null);
        View dupBtn = paneRow("Duplicate", null);
        View copyBtn = paneRow("Copy all", null);
        View clearBtn = paneRow("Clear", "danger");
        View closeBtn = paneRow("Close file", "danger");
        inner.addView(langBtn);
        inner.addView(revertBtn);
        inner.addView(dupBtn);
        inner.addView(copyBtn);
        inner.addView(clearBtn);
        inner.addView(closeBtn);
        langBtn.setOnClickListener(v -> { closePanes(); showLanguageChooser(); });
        revertBtn.setOnClickListener(v -> { closePanes(); revertFile(active); });
        dupBtn.setOnClickListener(v -> { closePanes(); duplicateDoc(); });
        copyBtn.setOnClickListener(v -> { closePanes(); copyAll(); });
        clearBtn.setOnClickListener(v -> { closePanes(); clearDoc(); });
        closeBtn.setOnClickListener(v -> { closePanes(); closeDoc(active); });
    }

    private void showLanguageChooser() {
        if (active == null) return;
        String[] labels = new String[LANGS.length];
        for (int i = 0; i < LANGS.length; i++) labels[i] = LANGS[i].toUpperCase();
        new AlertDialog.Builder(this)
            .setTitle("Language")
            .setItems(labels, (d, which) -> {
                active.type = LANGS[which];
                active.typeLocked = true;
                renderTabs();
                updatePos();
                scheduleHighlight();
                saveSession();
            })
            .setNegativeButton("Cancel", null)
            .show();
    }

    private View settingRow(String label, String value, Runnable action) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(48));
        row.setBackground(rowRipple());
        row.setContentDescription(label + ", " + value);
        TextView l = new TextView(this);
        l.setText(label);
        l.setTextSize(15);
        l.setTextColor(cText);
        TextView v = new TextView(this);
        v.setText(value);
        v.setTextSize(13);
        v.setTextColor(cMuted);
        v.setGravity(Gravity.END);
        row.addView(l, new LinearLayout.LayoutParams(0, -2, 1f));
        row.addView(v);
        row.setOnClickListener(x -> action.run());
        return row;
    }

    private View paneRow(String text, String state) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(48));
        row.setBackground(rowRipple());
        row.setContentDescription(text);
        TextView label = new TextView(this);
        label.setText(text);
        label.setTextSize(15);
        label.setTextColor("danger".equals(state) ? cRed : "muted".equals(state) ? cMuted : cText);
        label.setSingleLine(true);
        label.setEllipsize(TextUtils.TruncateAt.END);
        row.addView(label, new LinearLayout.LayoutParams(-1, -2));
        return row;
    }

    private TextView sectionLabel(String text) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(11);
        t.setTypeface(null, Typeface.BOLD);
        t.setLetterSpacing(0.08f);
        t.setTextColor(cMuted);
        t.setPadding(0, dp(22), 0, dp(6));
        return t;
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

    private String suggestedSaveName() {
        String name = active.name;
        String ext = extOf(name);
        if (!active.type.equals("txt") && ext.equals("txt")) {
            name = name.substring(0, name.length() - 4) + "." + active.type;
        } else if (ext.isEmpty() && !active.type.equals("txt")) {
            name = name + "." + active.type;
        }
        return name;
    }

    private void saveDoc(boolean saveAs) {
        if (active == null) return;
        syncActive();
        if (!saveAs && active.uri != null) {
            if (externalChanged(active)) {
                new AlertDialog.Builder(this)
                    .setTitle("File changed on disk")
                    .setMessage(active.name + " was modified outside the editor.")
                    .setPositiveButton("Overwrite", (d, w) -> writeActive())
                    .setNeutralButton("Revert", (d, w) -> doRevert(active))
                    .setNegativeButton("Cancel", null)
                    .show();
            } else {
                writeActive();
            }
            return;
        }
        Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("application/octet-stream");
        i.putExtra(Intent.EXTRA_TITLE, suggestedSaveName());
        startActivityForResult(i, REQ_SAVE);
    }

    private void writeActive() {
        try {
            writeUri(active.uri, active.content, active.charset);
            updateDocMeta(active);
            active.dirty = false;
            renderTabs();
            saveSession();
            toast("Saved " + active.name);
        } catch (Exception e) {
            active.uri = null;
            saveDoc(true);
        }
    }

    private void saveAll() {
        syncActive();
        int saved = 0, needAs = 0, changed = 0, failed = 0;
        for (Doc d : docs) {
            if (!d.dirty) continue;
            if (d.uri == null) { needAs++; continue; }
            if (externalChanged(d)) { changed++; continue; }
            try {
                writeUri(d.uri, d.content, d.charset);
                updateDocMeta(d);
                d.dirty = false;
                saved++;
            } catch (Exception e) { failed++; }
        }
        renderTabs();
        saveSession();
        StringBuilder sb = new StringBuilder("Saved " + saved);
        if (needAs > 0) sb.append(", ").append(needAs).append(" need Save as");
        if (changed > 0) sb.append(", ").append(changed).append(" changed on disk");
        if (failed > 0) sb.append(", ").append(failed).append(" failed");
        toast(sb.toString());
    }

    private void revertFile(Doc d) {
        if (d == null || d.uri == null) { toast("No file on disk"); return; }
        if (d.dirty && !d.content.isEmpty()) {
            new AlertDialog.Builder(this)
                .setTitle("Revert file")
                .setMessage("Discard unsaved changes and reload " + d.name + "?")
                .setPositiveButton("Revert", (di, w) -> doRevert(d))
                .setNegativeButton("Cancel", null)
                .show();
            return;
        }
        doRevert(d);
    }

    private void doRevert(Doc d) {
        try {
            String[] data = readUriContent(d.uri);
            d.content = data[0];
            d.charset = data[1];
            d.dirty = false;
            d.selStart = 0;
            d.selEnd = 0;
            d.scrollY = 0;
            if (!d.typeLocked) d.type = detectType(d.name, d.content);
            updateDocMeta(d);
            if (d == active) loadActive();
            else renderTabs();
            saveSession();
            toast("Reverted " + d.name);
        } catch (Exception e) {
            toast(e instanceof IOException && e.getMessage() != null ? e.getMessage() : "Could not revert file");
        }
    }

    private boolean externalChanged(Doc d) {
        if (d.uri == null || d.mtime <= 0) return false;
        Cursor c = null;
        try {
            c = getContentResolver().query(d.uri,
                new String[]{DocumentsContract.Document.COLUMN_LAST_MODIFIED, DocumentsContract.Document.COLUMN_SIZE},
                null, null, null);
            if (c != null && c.moveToFirst()) {
                long m = c.getLong(0);
                long s = c.getLong(1);
                if (m > 0 && (m != d.mtime || (s > 0 && s != d.size))) return true;
            }
        } catch (Exception ignored) {
        } finally { if (c != null) c.close(); }
        return false;
    }

    private void updateDocMeta(Doc d) {
        if (d.uri == null) return;
        Cursor c = null;
        try {
            c = getContentResolver().query(d.uri,
                new String[]{DocumentsContract.Document.COLUMN_LAST_MODIFIED, DocumentsContract.Document.COLUMN_SIZE},
                null, null, null);
            if (c != null && c.moveToFirst()) {
                d.mtime = c.getLong(0);
                d.size = c.getLong(1);
            }
        } catch (Exception ignored) {
        } finally { if (c != null) c.close(); }
    }

    private void writeUri(Uri uri, String text, String charset) throws Exception {
        ParcelFileDescriptor pfd = getContentResolver().openFileDescriptor(uri, "wt");
        if (pfd == null) throw new IOException("No file descriptor");
        try {
            FileOutputStream out = new FileOutputStream(pfd.getFileDescriptor());
            out.write(text.getBytes(Charset.forName(charset)));
            out.flush();
            pfd.getFileDescriptor().sync();
        } finally {
            pfd.close();
        }
    }

    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == REQ_FILE_CHOOSER) {
            if (fileCallback != null) {
                fileCallback.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(res, data));
                fileCallback = null;
            }
            return;
        }
        if (res != RESULT_OK || data == null) return;
        if (req == REQ_OPEN) {
            List<Uri> uris = new ArrayList<Uri>();
            if (data.getClipData() != null) {
                for (int k = 0; k < data.getClipData().getItemCount(); k++) {
                    uris.add(data.getClipData().getItemAt(k).getUri());
                }
            } else if (data.getData() != null) uris.add(data.getData());
            for (Uri u : uris) openUri(u);
        } else if (req == REQ_SAVE) {
            Uri uri = data.getData();
            if (uri == null || active == null) return;
            try {
                takePerm(uri);
                writeUri(uri, active.content, active.charset);
                active.uri = uri;
                updateDocMeta(active);
                String name = displayName(uri);
                if (name != null) {
                    active.name = name;
                    active.type = detectType(name, active.content);
                    active.typeLocked = false;
                }
                active.dirty = false;
                rememberRecent(uri, active.name);
                renderTabs();
                updatePos();
                saveSession();
                toast("Saved " + active.name);
            } catch (Exception e) { toast("Save failed"); }
        } else if (req == REQ_FOLDER) {
            Uri uri = data.getData();
            if (uri == null) return;
            try {
                getContentResolver().takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
            } catch (Exception ignored) {}
            prefs.edit().putString("previewFolder", uri.toString()).apply();
            toast("Folder connected");
            if (previewOpen) loadPreview(true);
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

    private String[] readUriContent(Uri uri) throws Exception {
        InputStream in = getContentResolver().openInputStream(uri);
        if (in == null) throw new IOException("Could not open file");
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) {
            bos.write(buf, 0, n);
            if (bos.size() > MAX_FILE) { in.close(); throw new IOException("File too large (max 5MB)"); }
        }
        in.close();
        byte[] bytes = bos.toByteArray();
        String text;
        String charset = "UTF-8";
        try {
            text = StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(bytes)).toString();
        } catch (CharacterCodingException ce) {
            text = new String(bytes, StandardCharsets.ISO_8859_1);
            charset = "ISO-8859-1";
        }
        if (text.indexOf('\0') >= 0) throw new IOException("Looks binary");
        return new String[]{text, charset};
    }

    private void openUri(Uri uri) {
        for (Doc d : docs) {
            if (uri.equals(d.uri)) { switchDoc(d); return; }
        }
        takePerm(uri);
        try {
            String[] data = readUriContent(uri);
            String text = data[0];
            String charset = data[1];
            String name = displayName(uri);
            if (name == null || name.isEmpty()) name = uniqueName("untitled", "txt");
            if (extOf(name).isEmpty()) name = name + "." + detectType(name, text);
            if (hasName(name)) name = uniqueName(name.replaceAll("\\.[^.]+$", ""), extOf(name));
            Doc d = newDoc(name, text, false);
            d.uri = uri;
            d.charset = charset;
            updateDocMeta(d);
            rememberRecent(uri, name);
            if (active != null && active.uri == null && !active.dirty && active.content.isEmpty()
                    && active.name.matches("untitled(-\\d+)\\.txt") && docs.size() == 1) {
                docs.remove(active);
                active = null;
            }
            addDoc(d);
        } catch (Exception e) {
            toast(e instanceof IOException && e.getMessage() != null ? e.getMessage() : "Could not open file");
        }
    }

    private Uri findInTree(Uri treeUri, String path) {
        String[] parts = path.split("/");
        String currentId = DocumentsContract.getTreeDocumentId(treeUri);
        for (int i = 0; i < parts.length; i++) {
            Uri children = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, currentId);
            Cursor c = null;
            String foundId = null;
            try {
                c = getContentResolver().query(children,
                    new String[]{DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                            DocumentsContract.Document.COLUMN_DISPLAY_NAME},
                    null, null, null);
                if (c != null) {
                    while (c.moveToNext()) {
                        if (parts[i].equals(c.getString(1))) { foundId = c.getString(0); break; }
                    }
                }
            } catch (Exception ignored) {
            } finally { if (c != null) c.close(); }
            if (foundId == null) return null;
            if (i == parts.length - 1) return DocumentsContract.buildDocumentUriUsingTree(treeUri, foundId);
            currentId = foundId;
        }
        return null;
    }

    private String mimeForPath(String path) {
        switch (extOf(path)) {
            case "css": return "text/css";
            case "js": case "mjs": return "text/javascript";
            case "json": case "map": return "application/json";
            case "html": case "htm": return "text/html";
            case "png": return "image/png";
            case "jpg": case "jpeg": return "image/jpeg";
            case "gif": return "image/gif";
            case "svg": return "image/svg+xml";
            case "ico": return "image/x-icon";
            case "webp": return "image/webp";
            case "woff": return "font/woff";
            case "woff2": return "font/woff2";
            case "ttf": return "font/ttf";
            case "txt": return "text/plain";
            case "md": return "text/markdown";
            default: return "application/octet-stream";
        }
    }

    private void openPreview() {
        if (active == null) return;
        hideKeyboardAndHandle();
        syncActive();
        previewTitle.setText(active.name);
        updateOnlineBtn();
        previewBox.setVisibility(View.VISIBLE);
        previewOpen = true;
        updateCodeKeys();
        previewRestoreX = active.previewScrollX;
        previewRestoreY = active.previewScrollY;
        loadPreview(false);
    }

    private void loadPreview(boolean preserveScroll) {
        if (preserveScroll) {
            previewRestoreX = preview.getScrollX();
            previewRestoreY = preview.getScrollY();
        }
        previewMissing.clear();
        previewNotice.setVisibility(View.GONE);
        preview.loadDataWithBaseURL("https://texteditor.local/", editor.getText().toString(),
                "text/html", "UTF-8", null);
    }

    private void updatePreviewNotice() {
        List<String> missing;
        synchronized (previewMissing) { missing = new ArrayList<String>(previewMissing); }
        if (missing.isEmpty()) {
            previewNotice.setVisibility(View.GONE);
            return;
        }
        StringBuilder sb = new StringBuilder();
        sb.append(missing.size() == 1 ? "Local file not loaded: " : "Local files not loaded: ");
        for (int i = 0; i < missing.size(); i++) {
            if (i > 0) sb.append(", ");
            sb.append(missing.get(i));
        }
        previewNoticeText.setText(sb.toString());
        previewNotice.setVisibility(View.VISIBLE);
    }

    private void closePreview() {
        if (active != null) {
            active.previewScrollX = preview.getScrollX();
            active.previewScrollY = preview.getScrollY();
        }
        previewBox.setVisibility(View.GONE);
        preview.loadUrl("about:blank");
        previewOpen = false;
        updateCodeKeys();
    }

    private void openFind() {
        findOpen = true;
        findBar.setVisibility(View.VISIBLE);
        findDivider.setVisibility(View.VISIBLE);
        updateCaseBtn();
        updateTopBarState();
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
        findDivider.setVisibility(View.GONE);
        updateTopBarState();
        editor.requestFocus();
        updateCodeKeys();
    }

    private void computeMatches(boolean jump) {
        String q = findInput.getText().toString();
        matches.clear();
        if (!q.isEmpty()) {
            String text = editor.getText().toString();
            String hay = caseSensitive ? text : text.toLowerCase();
            String needle = caseSensitive ? q : q.toLowerCase();
            int at = hay.indexOf(needle);
            while (at >= 0) {
                matches.add(at);
                at = hay.indexOf(needle, at + Math.max(needle.length(), 1));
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
            vScroll.smoothScrollTo(0, Math.max(0, y - vScroll.getHeight() / 3));
        });
    }

    private void stepMatch(int dir) {
        if (matches.isEmpty()) { computeMatches(true); return; }
        matchIndex = matchIndex < 0 ? (dir > 0 ? 0 : matches.size() - 1)
                : (matchIndex + dir + matches.size()) % matches.size();
        showMatch();
    }

    private void replaceOne() {
        if (!guardEdit()) return;
        if (matchIndex < 0 || matches.isEmpty()) { computeMatches(true); return; }
        int start = matches.get(matchIndex);
        int len = findInput.getText().length();
        editor.getText().replace(start, Math.min(start + len, editor.getText().length()),
                replaceInput.getText().toString());
        computeMatches(false);
        if (!matches.isEmpty()) {
            matchIndex = Math.min(Math.max(matchIndex, 0), matches.size() - 1);
            showMatch();
        } else toast("No more matches");
    }

    private void replaceAll() {
        if (!guardEdit()) return;
        String q = findInput.getText().toString();
        if (q.isEmpty()) return;
        computeMatches(false);
        if (matches.isEmpty()) { toast("No matches"); return; }
        String text = editor.getText().toString();
        String rep = replaceInput.getText().toString();
        String hay = caseSensitive ? text : text.toLowerCase();
        String needle = caseSensitive ? q : q.toLowerCase();
        StringBuilder sb = new StringBuilder();
        int last = 0, at = hay.indexOf(needle), count = 0;
        while (at >= 0) {
            sb.append(text, last, at);
            sb.append(rep);
            last = at + needle.length();
            at = hay.indexOf(needle, last);
            count++;
        }
        sb.append(text, last, text.length());
        loading = true;
        editor.getText().replace(0, editor.length(), sb.toString());
        loading = false;
        linesDirty = true;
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
        addDoc(newDoc(uniqueName(active.name.replaceAll("\\.[^.]+$", "") + "-copy", ext), active.content, true));
        toast("Duplicated");
    }

    private void copyAll() {
        android.content.ClipboardManager cm = (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
        cm.setPrimaryClip(ClipData.newPlainText("Text Editor", editor.getText().toString()));
        toast("Copied");
    }

    private void clearDoc() {
        if (!guardEdit()) return;
        if (editor.getText().length() == 0) return;
        new AlertDialog.Builder(this)
            .setTitle("Clear " + active.name)
            .setMessage("Delete all text in this file?")
            .setPositiveButton("Clear", (d, w) -> editor.getText().replace(0, editor.length(), ""))
            .setNegativeButton("Cancel", null)
            .show();
    }

    private void scheduleSave() {
        if (saveTask != null) handler.removeCallbacks(saveTask);
        saveTask = () -> { syncActive(); saveSession(); };
        handler.postDelayed(saveTask, 600);
    }

    private void saveSession() {
        final List<Doc> copy = new ArrayList<Doc>();
        for (Doc d : docs) {
            Doc c = new Doc(d.id, d.name, d.content, d.dirty, d.type);
            c.selStart = d.selStart;
            c.scrollY = d.scrollY;
            c.uri = d.uri;
            c.charset = d.charset;
            c.readOnly = d.readOnly;
            c.typeLocked = d.typeLocked;
            c.mtime = d.mtime;
            c.size = d.size;
            copy.add(c);
        }
        final int idx = docs.indexOf(active);
        io.execute(() -> writeSession(copy, idx));
    }

    private void writeSession(List<Doc> list, int activeIdx) {
        try {
            JSONArray arr = new JSONArray();
            for (Doc d : list) {
                JSONObject o = new JSONObject();
                o.put("name", d.name);
                o.put("content", d.content);
                o.put("dirty", d.dirty);
                o.put("sel", d.selStart);
                o.put("scroll", d.scrollY);
                o.put("uri", d.uri == null ? "" : d.uri.toString());
                o.put("charset", d.charset);
                o.put("type", d.type);
                o.put("typeLocked", d.typeLocked);
                o.put("readOnly", d.readOnly);
                o.put("mtime", d.mtime);
                o.put("size", d.size);
                arr.put(o);
            }
            JSONObject rootObj = new JSONObject();
            rootObj.put("active", activeIdx);
            rootObj.put("docs", arr);
            File dir = getFilesDir();
            File tmp = new File(dir, "session.json.tmp");
            File bak = new File(dir, "session.json.bak");
            File main = new File(dir, "session.json");
            FileOutputStream out = new FileOutputStream(tmp);
            out.write(rootObj.toString().getBytes(StandardCharsets.UTF_8));
            out.flush();
            out.getFD().sync();
            out.close();
            if (main.exists()) {
                if (bak.exists()) bak.delete();
                main.renameTo(bak);
            }
            if (!tmp.renameTo(main)) {
                tmp.delete();
                if (!main.exists() && bak.exists()) bak.renameTo(main);
            }
        } catch (Exception ignored) {}
    }

    private boolean restoreSession() {
        String text = readSessionFile(new File(getFilesDir(), "session.json"));
        if (text == null) text = readSessionFile(new File(getFilesDir(), "session.json.bak"));
        if (text == null) return false;
        try {
            JSONObject rootObj = new JSONObject(text);
            JSONArray arr = rootObj.optJSONArray("docs");
            if (arr == null || arr.length() == 0) return false;
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                String name = o.optString("name", "untitled.txt");
                String content = o.optString("content", "");
                String type = o.optString("type", "");
                if (type.isEmpty()) type = detectType(name, content);
                Doc d = new Doc(nextId++, name, content, o.optBoolean("dirty", false), type);
                d.selStart = o.optInt("sel", 0);
                d.selEnd = d.selStart;
                d.scrollY = o.optInt("scroll", 0);
                String uri = o.optString("uri", "");
                if (!uri.isEmpty()) d.uri = Uri.parse(uri);
                d.charset = o.optString("charset", "UTF-8");
                d.typeLocked = o.optBoolean("typeLocked", false);
                d.readOnly = o.optBoolean("readOnly", false);
                d.mtime = o.optLong("mtime", 0);
                d.size = o.optLong("size", 0);
                docs.add(d);
            }
            int activeIdx = rootObj.optInt("active", 0);
            active = docs.get(Math.max(0, Math.min(activeIdx, docs.size() - 1)));
            loadActive();
            return true;
        } catch (Exception e) {
            docs.clear();
            return false;
        }
    }

    private String readSessionFile(File f) {
        try {
            if (!f.exists()) return null;
            FileInputStream in = new FileInputStream(f);
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
            in.close();
            return bos.toString("UTF-8");
        } catch (Exception e) {
            return null;
        }
    }

    private String detectType(String name, String content) {
        String lower = name.toLowerCase();
        if (lower.equals("makefile") || lower.equals("gnumakefile")) return "make";
        if (lower.equals("dockerfile") || lower.startsWith("dockerfile.")) return "docker";
        String ext = extOf(name);
        switch (ext) {
            case "htm": case "xhtml": return "html";
            case "mjs": case "cjs": case "jsx": case "ts": case "tsx": return "js";
            case "markdown": return "md";
            case "yml": return "yaml";
            case "pyw": return "py";
            case "kts": return "kt";
            case "h": return "c";
            case "hpp": case "cc": case "cxx": case "hh": return "cpp";
            case "bash": case "zsh": return "sh";
            case "rs": return "rust";
            case "rb": return "ruby";
            case "pl": case "pm": return "perl";
            case "ps1": case "psm1": return "powershell";
            case "cmd": return "bat";
            case "cfg": case "conf": case "properties": case "toml": return "ini";
            case "mk": return "make";
            case "patch": return "diff";
            case "gql": return "graphql";
            case "ex": case "exs": return "elixir";
            case "hs": return "haskell";
            case "clj": case "cljs": return "clojure";
            case "fs": case "fsx": return "fsharp";
            case "s": case "asm": return "asm";
            case "tf": case "tfvars": return "hcl";
            case "svg": case "xaml": case "plist": return "xml";
        }
        for (String lang : LANGS) if (ext.equals(lang)) return lang;
        if (ext.isEmpty()) return sniffType(content);
        return "txt";
    }

    private void addScore(Map<String, Integer> scores, String lang, int points, String regex, String text) {
        Matcher m = Pattern.compile(regex).matcher(text);
        int hits = 0;
        while (m.find() && hits < 3) hits++;
        if (hits > 0) {
            Integer cur = scores.get(lang);
            scores.put(lang, (cur == null ? 0 : cur) + points * hits);
        }
    }

    private String sniffType(String content) {
        if (content == null) return "txt";
        String t = content.length() > 8000 ? content.substring(0, 8000) : content;
        String trimmed = t.trim();
        if (trimmed.isEmpty()) return "txt";
        String low = t.toLowerCase();
        if (trimmed.startsWith("#!")) {
            String first = trimmed.split("\n", 2)[0].toLowerCase();
            if (first.contains("python")) return "py";
            if (first.contains("node")) return "js";
            if (first.contains("ruby")) return "ruby";
            if (first.contains("perl")) return "perl";
            if (first.contains("php")) return "php";
            if (first.contains("lua")) return "lua";
            if (first.contains("pwsh") || first.contains("powershell")) return "powershell";
            if (first.contains("sh")) return "sh";
        }
        if ((trimmed.startsWith("{") || trimmed.startsWith("["))) {
            try {
                new JSONTokener(trimmed).nextValue();
                return "json";
            } catch (Exception ignored) {}
        }
        Map<String, Integer> s = new HashMap<String, Integer>();
        addScore(s, "html", 10, "<!doctype\\s+html", low);
        addScore(s, "html", 8, "</?(html|head|body)\\b", low);
        addScore(s, "html", 4, "</(div|p|span|a|button|form|table|ul|ol|li|section|article|header|footer|nav|main|h[1-6]|title|script|style)>", low);
        addScore(s, "html", 2, "<(div|p|span|a|button|input|form|table|ul|ol|li|img|br|hr|section|article|header|footer|nav|main|h[1-6]|title|meta|link)\\b[^>]*>", low);
        addScore(s, "xml", 10, "<\\?xml\\b", low);
        addScore(s, "php", 10, "<\\?php\\b", low);
        addScore(s, "php", 3, "\\$[a-z_]\\w*\\s*=", low);
        addScore(s, "php", 3, "\\b(echo|isset|empty|foreach)\\b[^\\n]*;", low);
        addScore(s, "css", 4, "[.#]?[a-z][\\w-]*\\s*\\{[^}]*[a-z-]+\\s*:", low);
        addScore(s, "css", 3, "\\b(color|background|margin|padding|display|position|width|height|font-size|border|flex|grid)\\s*:", low);
        addScore(s, "css", 2, "@(media|import|keyframes|font-face)\\b", low);
        addScore(s, "js", 6, "\\bconsole\\.(log|error|warn)\\s*\\(", t);
        addScore(s, "js", 5, "\\b(const|let|var)\\s+[a-z_$][\\w$]*\\s*=", t);
        addScore(s, "js", 4, "=>", t);
        addScore(s, "js", 4, "\\b(document|window)\\.[a-z]", t);
        addScore(s, "js", 3, "\\bfunction\\s+[a-z_$][\\w$]*\\s*\\(", t);
        addScore(s, "js", 3, "\\b(require|module\\.exports|export\\s+default)\\b", t);
        addScore(s, "py", 8, "(?m)^\\s*def\\s+[a-z_]\\w*\\s*\\([^)]*\\)\\s*:", t);
        addScore(s, "py", 6, "(?m)^\\s*(from\\s+[\\w.]+\\s+import|import\\s+[\\w.]+)\\s*$", t);
        addScore(s, "py", 5, "(?m)^\\s*class\\s+[A-Z]\\w*(\\([^)]*\\))?\\s*:", t);
        addScore(s, "py", 4, "\\bprint\\s*\\(", t);
        addScore(s, "py", 4, "\\bself\\.", t);
        addScore(s, "py", 3, "(?m)^\\s*(if|elif|for|while)\\b[^\\n]*:\\s*$", t);
        addScore(s, "java", 10, "\\bpublic\\s+static\\s+void\\s+main\\b", t);
        addScore(s, "java", 6, "\\b(public|private|protected)\\s+(static\\s+)?(class|interface|enum)\\b", t);
        addScore(s, "java", 5, "(?m)^import\\s+java\\.", t);
        addScore(s, "java", 4, "\\bSystem\\.out\\.print", t);
        addScore(s, "kt", 8, "\\bfun\\s+[a-z_]\\w*\\s*\\(", t);
        addScore(s, "kt", 5, "\\b(val|var)\\s+[a-z_]\\w*\\s*[:=]", t);
        addScore(s, "kt", 4, "\\bprintln\\s*\\(", t);
        addScore(s, "c", 8, "(?m)^#include\\s*<[\\w.]+>", t);
        addScore(s, "c", 6, "\\bprintf\\s*\\(", t);
        addScore(s, "c", 5, "\\bint\\s+main\\s*\\(", t);
        addScore(s, "cpp", 8, "(?m)^#include\\s*<(iostream|vector|string|map|algorithm)>", t);
        addScore(s, "cpp", 6, "\\bstd::", t);
        addScore(s, "cpp", 5, "\\bcout\\s*<<|\\bcin\\s*>>", t);
        addScore(s, "cs", 8, "(?m)^using\\s+System\\b", t);
        addScore(s, "cs", 6, "\\bConsole\\.Write(Line)?\\s*\\(", t);
        addScore(s, "cs", 5, "\\bnamespace\\s+[A-Z][\\w.]*", t);
        addScore(s, "sh", 5, "(?m)^\\s*(echo|cd|mkdir|rm|cp|mv|ls|chmod|export)\\b", t);
        addScore(s, "sh", 5, "(?m)^\\s*(if|for|while)\\b[^\\n]*;\\s*(then|do)\\b", t);
        addScore(s, "sh", 4, "\\$\\{[a-z_]\\w*\\}", t);
        addScore(s, "sql", 8, "(?i)\\bselect\\b[\\s\\S]{0,200}?\\bfrom\\b", t);
        addScore(s, "sql", 8, "(?i)\\b(create\\s+table|insert\\s+into|delete\\s+from|update\\s+\\w+\\s+set)\\b", t);
        addScore(s, "sql", 3, "(?i)\\b(where|join|group\\s+by|order\\s+by)\\b", t);
        addScore(s, "go", 10, "(?m)^package\\s+\\w+", t);
        addScore(s, "go", 7, "\\bfunc\\s+[a-zA-Z_]\\w*\\s*\\(", t);
        addScore(s, "go", 5, "\\bfmt\\.(Print|Println|Printf)\\b", t);
        addScore(s, "go", 4, ":=", t);
        addScore(s, "rust", 9, "\\bfn\\s+[a-z_]\\w*\\s*\\(", t);
        addScore(s, "rust", 7, "\\bprintln!\\s*\\(", t);
        addScore(s, "rust", 5, "\\blet\\s+mut\\b", t);
        addScore(s, "rust", 4, "\\b(impl|trait|struct|enum)\\s+[A-Z]", t);
        addScore(s, "ruby", 7, "(?m)^\\s*def\\s+[a-z_]\\w*[^\\n]*\\n[\\s\\S]{0,300}?^end\\b", t);
        addScore(s, "ruby", 6, "\\bputs\\b", t);
        addScore(s, "ruby", 5, "(?m)^\\s*require(_relative)?\\s+['\"]", t);
        addScore(s, "swift", 7, "\\bimport\\s+(Foundation|UIKit|SwiftUI)\\b", t);
        addScore(s, "swift", 5, "\\b(func|let|var)\\s+[a-z_]\\w*\\s*[:(]", t);
        addScore(s, "swift", 4, "\\bguard\\s+let\\b", t);
        addScore(s, "dart", 8, "\\bimport\\s+'package:", t);
        addScore(s, "dart", 6, "\\bvoid\\s+main\\s*\\(", t);
        addScore(s, "dart", 5, "\\b(Widget|StatelessWidget|StatefulWidget|MaterialApp)\\b", t);
        addScore(s, "lua", 7, "\\blocal\\s+[a-z_]\\w*\\s*=", t);
        addScore(s, "lua", 5, "\\bfunction\\s+[a-z_.:]\\w*\\s*\\([^)]*\\)[\\s\\S]{0,200}?\\bend\\b", t);
        addScore(s, "perl", 7, "\\bmy\\s+[$@%][a-z_]\\w*", t);
        addScore(s, "perl", 5, "(?m)^use\\s+(strict|warnings)\\b", t);
        addScore(s, "r", 7, "<-", t);
        addScore(s, "r", 5, "\\blibrary\\s*\\([a-zA-Z.]+\\)", t);
        addScore(s, "scala", 7, "\\bobject\\s+[A-Z]\\w*\\s*(extends|\\{)", t);
        addScore(s, "scala", 5, "\\bdef\\s+[a-z_]\\w*\\s*\\([^)]*\\)\\s*:", t);
        addScore(s, "powershell", 7, "\\b(Write-Host|Get-Content|Set-Content|Import-Module)\\b", t);
        addScore(s, "powershell", 5, "\\$[a-z_]\\w*\\s*=", t);
        addScore(s, "bat", 8, "(?im)^\\s*@echo\\s+off\\b", t);
        addScore(s, "bat", 5, "(?im)^\\s*(set|goto|call|pause)\\b", t);
        addScore(s, "bat", 4, "%[a-z_]\\w*%", t);
        addScore(s, "md", 5, "(?m)^#{1,6}\\s+\\S", t);
        addScore(s, "md", 4, "\\[[^\\]]+\\]\\([^)]+\\)", t);
        addScore(s, "md", 3, "(?m)^\\s*[-*+]\\s+\\S", t);
        addScore(s, "md", 3, "\\*\\*[^*]+\\*\\*", t);
        addScore(s, "md", 4, "(?m)^```", t);
        addScore(s, "yaml", 4, "(?m)^[a-z_][\\w-]*:\\s+\\S", t);
        addScore(s, "yaml", 3, "(?m)^\\s+-\\s+\\S", t);
        addScore(s, "yaml", 5, "(?m)^---\\s*$", t);
        addScore(s, "ini", 6, "(?m)^\\s*\\[[^\\]\\n]+\\]\\s*$", t);
        addScore(s, "ini", 4, "(?m)^[a-z_][\\w.-]*\\s*=\\s*\\S", t);
        addScore(s, "make", 8, "(?m)^[a-z0-9_./%+-]+\\s*:(?!=)[^\\n]*\\n\\t", t);
        addScore(s, "make", 5, "\\$[({][a-z_]+[)}]", t);
        addScore(s, "docker", 10, "(?im)^\\s*FROM\\s+\\S+", t);
        addScore(s, "docker", 5, "(?im)^\\s*(RUN|COPY|WORKDIR|ENTRYPOINT|CMD)\\b", t);
        addScore(s, "diff", 9, "(?m)^diff --git ", t);
        addScore(s, "diff", 7, "(?m)^@@\\s+-\\d+", t);
        addScore(s, "diff", 4, "(?m)^(\\+\\+\\+|---)\\s+\\S", t);
        addScore(s, "graphql", 8, "\\b(type|interface|input|enum)\\s+[A-Z]\\w*\\s*\\{", t);
        addScore(s, "graphql", 6, "\\b(query|mutation|subscription)\\s+[A-Z]\\w*", t);
        addScore(s, "proto", 10, "(?m)^syntax\\s*=\\s*\"proto[23]\"", t);
        addScore(s, "proto", 6, "\\bmessage\\s+[A-Z]\\w*\\s*\\{", t);
        addScore(s, "elixir", 10, "\\bdefmodule\\s+[A-Z]", t);
        addScore(s, "elixir", 6, "\\bdef\\s+[a-z_]\\w*[^\\n]*\\bdo\\b", t);
        addScore(s, "haskell", 8, "(?m)^module\\s+[A-Z][\\w.]*\\s+where\\b", t);
        addScore(s, "haskell", 6, "(?m)^[a-z_]\\w*\\s*::", t);
        addScore(s, "clojure", 8, "\\(defn\\s+[a-z-]", t);
        addScore(s, "clojure", 6, "\\(ns\\s+[a-z]", t);
        addScore(s, "fsharp", 7, "(?m)^let\\s+(mutable\\s+)?[a-z_]\\w*\\s*=", t);
        addScore(s, "fsharp", 5, "\\bprintfn\\s+\"", t);
        addScore(s, "hcl", 9, "\\bresource\\s+\"[^\"]+\"\\s+\"[^\"]+\"\\s*\\{", t);
        addScore(s, "hcl", 6, "\\b(provider|variable|output|module)\\s+\"[^\"]+\"\\s*\\{", t);
        addScore(s, "asm", 7, "(?im)^\\s*(section|global)\\s+\\.", t);
        addScore(s, "asm", 5, "(?im)^\\s*(mov|push|pop|call|ret|jmp|cmp)\\b", t);
        String best = "txt";
        int bestScore = 0;
        int secondScore = 0;
        for (Map.Entry<String, Integer> e : s.entrySet()) {
            int v = e.getValue();
            if (v > bestScore) {
                secondScore = bestScore;
                bestScore = v;
                best = e.getKey();
            } else if (v > secondScore) {
                secondScore = v;
            }
        }
        if (bestScore < 4) return "txt";
        if (bestScore < 8 && bestScore - secondScore < 2) return "txt";
        return best;
    }

    private String extOf(String name) {
        int dot = name.lastIndexOf('.');
        if (dot <= 0 || dot == name.length() - 1) return "";
        return name.substring(dot + 1).toLowerCase();
    }

    private EditText makeInput(String hint) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setSingleLine(true);
        e.setTextSize(14);
        e.setPadding(dp(12), 0, dp(12), 0);
        e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        return e;
    }

    private Button smallBtn(String text, boolean accent) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextSize(14);
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setMinHeight(dp(40));
        b.setMinimumHeight(dp(40));
        b.setPadding(dp(10), 0, dp(10), 0);
        b.setElevation(0);
        b.setStateListAnimator(null);
        if (accent) accentBtns.add(b);
        else normalBtns.add(b);
        return b;
    }

    private LinearLayout.LayoutParams lp(int w, int h) {
        return new LinearLayout.LayoutParams(w, h);
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private void toast(String msg) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
    }
}
