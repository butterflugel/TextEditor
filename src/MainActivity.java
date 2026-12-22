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
import android.provider.DocumentsContract;
import android.provider.OpenableColumns;
import android.text.*;
import android.text.style.ForegroundColorSpan;
import android.text.style.RelativeSizeSpan;
import android.view.*;
import android.view.inputmethod.InputMethodManager;
import android.webkit.*;
import android.widget.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.*;
import org.json.*;

public class MainActivity extends Activity {
    private static final int REQ_OPEN = 1;
    private static final int REQ_SAVE = 2;
    private static final int REQ_FOLDER = 3;
    private static final int MAX_FILE = 5 * 1024 * 1024;
    private int cBg, cSurface, cSurface2, cBorder, cText, cMuted, cAccent, cAccentInk, cAmber, cRed, cKw, cStr, cCom, cNum, cTag;
    private boolean dark, previewOpen, findOpen, loading, highlighting;
    private boolean wrap = true, showLines = true, highlight = true;
    private int themeMode, fontSize = 14;
    private FrameLayout root;
    private LinearLayout mainCol, tabStrip, topBar, findBar, statusBar, drawer, rightPane, recentsBox, settingsBox;
    private HorizontalScrollView tabScroll, hScroll;
    private ScrollView vScroll;
    private View scrim, tabDivider, statusDivider, findDivider;
    private TextView titleText, posText, statsText, findCount;
    private EditorView editor;
    private EditText findInput, replaceInput;
    private WebView preview;
    private LinearLayout previewBox, previewNotice;
    private TextView previewTitle, previewNoticeText;
    private IconView previewBtn, searchBtn, reloadBtn, closePreviewBtn;
    private final List<IconView> iconViews = new ArrayList<IconView>();
    private final List<IconView> findIconBtns = new ArrayList<IconView>();
    private final List<Doc> docs = new ArrayList<Doc>();
    private Doc active;
    private int nextId = 1, matchIndex = -1;
    private final List<Integer> matches = new ArrayList<Integer>();
    private final Set<String> previewMissing = Collections.synchronizedSet(new LinkedHashSet<String>());
    private int previewRestoreX = -1, previewRestoreY = -1;
    private SharedPreferences prefs;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private Runnable highlightTask, saveTask, widthTask;

    static class Doc {
        int id; String name, content, type; boolean dirty;
        int selStart, selEnd, scrollY, previewScrollX, previewScrollY; Uri uri;
        Doc(int id, String name, String content, boolean dirty, String type) {
            this.id = id; this.name = name; this.content = content;
            this.dirty = dirty; this.type = type;
        }
    }

    class IconView extends View {
        final String kind;
        int color;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        IconView(String kind) { this(kind, true); }
        IconView(String kind, boolean register) {
            super(MainActivity.this);
            this.kind = kind;
            setClickable(true);
            if (register) iconViews.add(this);
        }
        protected void onDraw(Canvas canvas) {
            float cx = getWidth() / 2f, cy = getHeight() / 2f;
            float u = dp(1);
            float ox = cx - 12 * u, oy = cy - 12 * u;
            paint.setColor(color);
            paint.setStrokeWidth(2f * u);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);
            paint.setStyle(Paint.Style.STROKE);
            if (kind.equals("panelLeft") || kind.equals("panelRight")) {
                paint.setStrokeWidth(1.8f * u);
                RectF r = new RectF(cx - 9 * u, cy - 8 * u, cx + 9 * u, cy + 8 * u);
                canvas.drawRoundRect(r, 2.5f * u, 2.5f * u, paint);
                float x = kind.equals("panelLeft") ? cx - 3 * u : cx + 3 * u;
                canvas.drawLine(x, cy - 8 * u, x, cy + 8 * u, paint);
            } else if (kind.equals("search")) {
                canvas.drawCircle(ox + 11 * u, oy + 11 * u, 7 * u, paint);
                canvas.drawLine(ox + 21 * u, oy + 21 * u, ox + 16.7f * u, oy + 16.7f * u, paint);
            } else if (kind.equals("play")) {
                paint.setStyle(Paint.Style.FILL);
                Path p = new Path();
                p.moveTo(ox + 8 * u, oy + 5.5f * u);
                p.lineTo(ox + 19 * u, oy + 12 * u);
                p.lineTo(ox + 8 * u, oy + 18.5f * u);
                p.close();
                canvas.drawPath(p, paint);
            } else if (kind.equals("reload")) {
                RectF r = new RectF(ox + 3 * u, oy + 3 * u, ox + 21 * u, oy + 21 * u);
                canvas.drawArc(r, 0, 315, false, paint);
                Path p = new Path();
                p.moveTo(ox + 21 * u, oy + 3 * u);
                p.lineTo(ox + 21 * u, oy + 9 * u);
                p.lineTo(ox + 15 * u, oy + 9 * u);
                canvas.drawPath(p, paint);
            } else if (kind.equals("close")) {
                paint.setStrokeWidth(2.2f * u);
                canvas.drawLine(ox + 18 * u, oy + 6 * u, ox + 6 * u, oy + 18 * u, paint);
                canvas.drawLine(ox + 6 * u, oy + 6 * u, ox + 18 * u, oy + 18 * u, paint);
            } else if (kind.equals("up")) {
                Path p = new Path();
                p.moveTo(ox + 18 * u, oy + 15 * u);
                p.lineTo(ox + 12 * u, oy + 9 * u);
                p.lineTo(ox + 6 * u, oy + 15 * u);
                canvas.drawPath(p, paint);
            } else if (kind.equals("down")) {
                Path p = new Path();
                p.moveTo(ox + 6 * u, oy + 9 * u);
                p.lineTo(ox + 12 * u, oy + 15 * u);
                p.lineTo(ox + 18 * u, oy + 9 * u);
                canvas.drawPath(p, paint);
            } else if (kind.equals("plus")) {
                canvas.drawLine(ox + 12 * u, oy + 5 * u, ox + 12 * u, oy + 19 * u, paint);
                canvas.drawLine(ox + 5 * u, oy + 12 * u, ox + 19 * u, oy + 12 * u, paint);
            } else if (kind.equals("folder")) {
                Path p = new Path();
                p.moveTo(ox + 3 * u, oy + 7 * u);
                p.arcTo(new RectF(ox + 3 * u, oy + 5 * u, ox + 7 * u, oy + 9 * u), 180, 90);
                p.lineTo(ox + 9 * u, oy + 5 * u);
                p.lineTo(ox + 11 * u, oy + 7 * u);
                p.lineTo(ox + 19 * u, oy + 7 * u);
                p.arcTo(new RectF(ox + 17 * u, oy + 7 * u, ox + 21 * u, oy + 11 * u), -90, 90);
                p.lineTo(ox + 21 * u, oy + 18 * u);
                p.arcTo(new RectF(ox + 17 * u, oy + 16 * u, ox + 21 * u, oy + 20 * u), 0, 90);
                p.lineTo(ox + 5 * u, oy + 20 * u);
                p.arcTo(new RectF(ox + 3 * u, oy + 16 * u, ox + 7 * u, oy + 20 * u), 90, 90);
                p.close();
                canvas.drawPath(p, paint);
            } else if (kind.equals("save") || kind.equals("saveAs")) {
                Path p = new Path();
                p.moveTo(ox + 19 * u, oy + 21 * u);
                p.lineTo(ox + 5 * u, oy + 21 * u);
                p.arcTo(new RectF(ox + 3 * u, oy + 17 * u, ox + 7 * u, oy + 21 * u), 90, 90);
                p.lineTo(ox + 3 * u, oy + 5 * u);
                p.arcTo(new RectF(ox + 3 * u, oy + 3 * u, ox + 7 * u, oy + 7 * u), 180, 90);
                p.lineTo(ox + 16 * u, oy + 3 * u);
                p.lineTo(ox + 21 * u, oy + 8 * u);
                p.lineTo(ox + 21 * u, oy + 19 * u);
                p.arcTo(new RectF(ox + 17 * u, oy + 17 * u, ox + 21 * u, oy + 21 * u), 0, 90);
                p.close();
                canvas.drawPath(p, paint);
                Path q = new Path();
                q.moveTo(ox + 17 * u, oy + 21 * u);
                q.lineTo(ox + 17 * u, oy + 13 * u);
                q.lineTo(ox + 7 * u, oy + 13 * u);
                q.lineTo(ox + 7 * u, oy + 21 * u);
                q.moveTo(ox + 7 * u, oy + 3 * u);
                q.lineTo(ox + 7 * u, oy + 8 * u);
                q.lineTo(ox + 15 * u, oy + 8 * u);
                canvas.drawPath(q, paint);
                if (kind.equals("saveAs")) {
                    paint.setStrokeWidth(2.2f * u);
                    canvas.drawLine(ox + 18.5f * u, oy + 15.5f * u, ox + 18.5f * u, oy + 20.5f * u, paint);
                    canvas.drawLine(ox + 16 * u, oy + 18 * u, ox + 21 * u, oy + 18 * u, paint);
                }
            } else if (kind.equals("file")) {
                Path p = new Path();
                p.moveTo(ox + 14 * u, oy + 3 * u);
                p.lineTo(ox + 6 * u, oy + 3 * u);
                p.arcTo(new RectF(ox + 4 * u, oy + 3 * u, ox + 8 * u, oy + 7 * u), -90, -90);
                p.lineTo(ox + 4 * u, oy + 19 * u);
                p.arcTo(new RectF(ox + 4 * u, oy + 17 * u, ox + 8 * u, oy + 21 * u), 180, -90);
                p.lineTo(ox + 18 * u, oy + 21 * u);
                p.arcTo(new RectF(ox + 16 * u, oy + 17 * u, ox + 20 * u, oy + 21 * u), 90, -90);
                p.lineTo(ox + 20 * u, oy + 9 * u);
                p.close();
                canvas.drawPath(p, paint);
                Path q = new Path();
                q.moveTo(ox + 14 * u, oy + 3 * u);
                q.lineTo(ox + 14 * u, oy + 9 * u);
                q.lineTo(ox + 20 * u, oy + 9 * u);
                canvas.drawPath(q, paint);
            } else if (kind.equals("trash")) {
                Path p = new Path();
                p.moveTo(ox + 3 * u, oy + 6 * u);
                p.lineTo(ox + 21 * u, oy + 6 * u);
                p.moveTo(ox + 8 * u, oy + 6 * u);
                p.lineTo(ox + 8 * u, oy + 4 * u);
                p.arcTo(new RectF(ox + 8 * u, oy + 3 * u, ox + 10 * u, oy + 5 * u), 180, 90);
                p.lineTo(ox + 15 * u, oy + 3 * u);
                p.arcTo(new RectF(ox + 14 * u, oy + 3 * u, ox + 16 * u, oy + 5 * u), -90, 90);
                p.lineTo(ox + 16 * u, oy + 6 * u);
                p.moveTo(ox + 19 * u, oy + 6 * u);
                p.lineTo(ox + 19 * u, oy + 20 * u);
                p.arcTo(new RectF(ox + 15 * u, oy + 16 * u, ox + 19 * u, oy + 20 * u), 0, 90);
                p.lineTo(ox + 7 * u, oy + 20 * u);
                p.arcTo(new RectF(ox + 5 * u, oy + 16 * u, ox + 9 * u, oy + 20 * u), 90, 90);
                p.lineTo(ox + 5 * u, oy + 6 * u);
                canvas.drawPath(p, paint);
            } else if (kind.equals("copy")) {
                canvas.drawRoundRect(new RectF(ox + 9 * u, oy + 9 * u, ox + 21 * u, oy + 21 * u), 2 * u, 2 * u, paint);
                Path p = new Path();
                p.moveTo(ox + 5 * u, oy + 15 * u);
                p.lineTo(ox + 4 * u, oy + 15 * u);
                p.arcTo(new RectF(ox + 2 * u, oy + 11 * u, ox + 6 * u, oy + 15 * u), 90, 90);
                p.lineTo(ox + 2 * u, oy + 4 * u);
                p.arcTo(new RectF(ox + 2 * u, oy + 2 * u, ox + 6 * u, oy + 6 * u), 180, 90);
                p.lineTo(ox + 13 * u, oy + 2 * u);
                p.arcTo(new RectF(ox + 11 * u, oy + 2 * u, ox + 15 * u, oy + 6 * u), -90, 90);
                p.lineTo(ox + 15 * u, oy + 5 * u);
                canvas.drawPath(p, paint);
            } else if (kind.equals("clip")) {
                canvas.drawRoundRect(new RectF(ox + 8 * u, oy + 2 * u, ox + 16 * u, oy + 6 * u), 1 * u, 1 * u, paint);
                Path p = new Path();
                p.moveTo(ox + 16 * u, oy + 4 * u);
                p.lineTo(ox + 18 * u, oy + 4 * u);
                p.arcTo(new RectF(ox + 16 * u, oy + 4 * u, ox + 20 * u, oy + 8 * u), -90, 90);
                p.lineTo(ox + 20 * u, oy + 20 * u);
                p.arcTo(new RectF(ox + 16 * u, oy + 18 * u, ox + 20 * u, oy + 22 * u), 0, 90);
                p.lineTo(ox + 6 * u, oy + 22 * u);
                p.arcTo(new RectF(ox + 4 * u, oy + 18 * u, ox + 8 * u, oy + 22 * u), 90, 90);
                p.lineTo(ox + 4 * u, oy + 6 * u);
                p.arcTo(new RectF(ox + 4 * u, oy + 4 * u, ox + 8 * u, oy + 8 * u), 180, 90);
                p.lineTo(ox + 8 * u, oy + 4 * u);
                canvas.drawPath(p, paint);
            } else if (kind.equals("code")) {
                Path p = new Path();
                p.moveTo(ox + 8 * u, oy + 6 * u);
                p.lineTo(ox + 2 * u, oy + 12 * u);
                p.lineTo(ox + 8 * u, oy + 18 * u);
                p.moveTo(ox + 16 * u, oy + 6 * u);
                p.lineTo(ox + 22 * u, oy + 12 * u);
                p.lineTo(ox + 16 * u, oy + 18 * u);
                canvas.drawPath(p, paint);
            } else if (kind.equals("wrap")) {
                Path p = new Path();
                p.moveTo(ox + 3 * u, oy + 6 * u);
                p.lineTo(ox + 21 * u, oy + 6 * u);
                p.moveTo(ox + 3 * u, oy + 12 * u);
                p.lineTo(ox + 16 * u, oy + 12 * u);
                p.arcTo(new RectF(ox + 13 * u, oy + 12 * u, ox + 19 * u, oy + 18 * u), -90, 180);
                p.lineTo(ox + 11 * u, oy + 18 * u);
                p.moveTo(ox + 14 * u, oy + 15 * u);
                p.lineTo(ox + 11 * u, oy + 18 * u);
                p.lineTo(ox + 14 * u, oy + 21 * u);
                canvas.drawPath(p, paint);
            } else if (kind.equals("sun")) {
                canvas.drawCircle(cx, cy, 4 * u, paint);
                float[][] rays = {{12,2,12,4},{12,20,12,22},{4.9f,4.9f,6.3f,6.3f},{17.7f,17.7f,19.1f,19.1f},
                    {2,12,4,12},{20,12,22,12},{4.9f,19.1f,6.3f,17.7f},{17.7f,6.3f,19.1f,4.9f}};
                for (float[] r : rays) canvas.drawLine(ox + r[0] * u, oy + r[1] * u, ox + r[2] * u, oy + r[3] * u, paint);
            } else if (kind.equals("moon")) {
                Path p = new Path();
                p.arcTo(new RectF(ox + 3 * u, oy + 3 * u, ox + 21 * u, oy + 21 * u), -32, 285);
                p.arcTo(new RectF(ox + 4.2f * u, oy + 3 * u, ox + 18.2f * u, oy + 17 * u), 55, -235);
                p.close();
                canvas.drawPath(p, paint);
            } else if (kind.equals("undo") || kind.equals("redo")) {
                boolean flip = kind.equals("redo");
                RectF r = new RectF(ox + 5 * u, oy + 6 * u, ox + 19 * u, oy + 20 * u);
                if (flip) canvas.drawArc(r, -35, 250, false, paint);
                else canvas.drawArc(r, 215, -250, false, paint);
                Path p = new Path();
                if (flip) {
                    p.moveTo(ox + 19 * u, oy + 4 * u);
                    p.lineTo(ox + 19 * u, oy + 10 * u);
                    p.lineTo(ox + 13 * u, oy + 10 * u);
                } else {
                    p.moveTo(ox + 5 * u, oy + 4 * u);
                    p.lineTo(ox + 5 * u, oy + 10 * u);
                    p.lineTo(ox + 11 * u, oy + 10 * u);
                }
                canvas.drawPath(p, paint);
            } else if (kind.equals("goto")) {
                Path p = new Path();
                p.moveTo(ox + 15 * u, oy + 10 * u);
                p.lineTo(ox + 20 * u, oy + 15 * u);
                p.lineTo(ox + 15 * u, oy + 20 * u);
                p.moveTo(ox + 4 * u, oy + 4 * u);
                p.lineTo(ox + 4 * u, oy + 11 * u);
                p.arcTo(new RectF(ox + 4 * u, oy + 7 * u, ox + 12 * u, oy + 15 * u), 180, -90);
                p.lineTo(ox + 20 * u, oy + 15 * u);
                canvas.drawPath(p, paint);
            } else if (kind.equals("list")) {
                float[] ys = {6, 12, 18};
                paint.setStyle(Paint.Style.FILL);
                for (float y : ys) canvas.drawCircle(ox + 4 * u, oy + y * u, 1.3f * u, paint);
                paint.setStyle(Paint.Style.STROKE);
                for (float y : ys) canvas.drawLine(ox + 9 * u, oy + y * u, ox + 21 * u, oy + y * u, paint);
            } else if (kind.equals("type")) {
                Path p = new Path();
                p.moveTo(ox + 4 * u, oy + 7 * u);
                p.lineTo(ox + 4 * u, oy + 4 * u);
                p.lineTo(ox + 20 * u, oy + 4 * u);
                p.lineTo(ox + 20 * u, oy + 7 * u);
                p.moveTo(ox + 12 * u, oy + 4 * u);
                p.lineTo(ox + 12 * u, oy + 20 * u);
                p.moveTo(ox + 9 * u, oy + 20 * u);
                p.lineTo(ox + 15 * u, oy + 20 * u);
                canvas.drawPath(p, paint);
            } else if (kind.equals("history")) {
                RectF r = new RectF(ox + 3 * u, oy + 3 * u, ox + 21 * u, oy + 21 * u);
                canvas.drawArc(r, -60, 300, false, paint);
                Path p = new Path();
                p.moveTo(ox + 3 * u, oy + 3 * u);
                p.lineTo(ox + 3 * u, oy + 9 * u);
                p.lineTo(ox + 9 * u, oy + 9 * u);
                p.moveTo(ox + 12 * u, oy + 8 * u);
                p.lineTo(ox + 12 * u, oy + 12 * u);
                p.lineTo(ox + 15 * u, oy + 14 * u);
                canvas.drawPath(p, paint);
            }
        }
    }

    class EditorView extends EditText {
        private final Paint gutterPaint = new Paint();
        private final Paint numPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        EditorView(Context c) { super(c); }
        public boolean onTouchEvent(MotionEvent e) {
            if (showLines && vScroll != null && e.getX() < dp(46)) {
                if (e.getAction() == MotionEvent.ACTION_DOWN || e.getAction() == MotionEvent.ACTION_MOVE) {
                    if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                    int[] loc = new int[2];
                    vScroll.getLocationOnScreen(loc);
                    float rel = e.getRawY() - loc[1];
                    float ratio = Math.max(0f, Math.min(1f, rel / Math.max(1, vScroll.getHeight())));
                    int maxScroll = Math.max(0, getHeight() - vScroll.getHeight());
                    vScroll.scrollTo(0, (int) (ratio * maxScroll));
                    return true;
                }
                if (e.getAction() == MotionEvent.ACTION_UP || e.getAction() == MotionEvent.ACTION_CANCEL) return true;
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

    private void hideKeyboardAndHandle() {
        InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (imm != null && getCurrentFocus() != null) imm.hideSoftInputFromWindow(getCurrentFocus().getWindowToken(), 0);
        editor.clearFocus();
        root.requestFocus();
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
        titleBar.setPadding(dp(14), dp(7), dp(14), dp(7));
        TextView appTitle = new TextView(this);
        appTitle.setText("Text Editor");
        appTitle.setTextColor(0xFFFFFFFF);
        appTitle.setTextSize(13);
        appTitle.setTypeface(null, Typeface.BOLD);
        TextView versionText = new TextView(this);
        versionText.setText("1.24");
        versionText.setTextColor(0xFF9AA3B2);
        versionText.setTextSize(12);
        versionText.setGravity(Gravity.END);
        titleBar.addView(appTitle, new LinearLayout.LayoutParams(0, -2, 1f));
        titleBar.addView(versionText);
        mainCol.addView(titleBar, lp(-1, -2));
        topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        topBar.setPadding(dp(4), dp(4), dp(4), dp(4));
        IconView drawerBtn = new IconView("panelLeft");
        drawerBtn.setContentDescription("Open files panel");
        titleText = new TextView(this);
        titleText.setTextSize(16);
        titleText.setTypeface(null, Typeface.BOLD);
        titleText.setSingleLine(true);
        titleText.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        titleText.setPadding(dp(6), 0, dp(6), 0);
        searchBtn = new IconView("search");
        searchBtn.setContentDescription("Find and replace");
        previewBtn = new IconView("play");
        previewBtn.setContentDescription("Preview");
        IconView menuBtn = new IconView("panelRight");
        menuBtn.setContentDescription("Open actions panel");
        topBar.addView(drawerBtn, new LinearLayout.LayoutParams(dp(44), dp(44)));
        topBar.addView(titleText, new LinearLayout.LayoutParams(0, -2, 1f));
        topBar.addView(searchBtn, new LinearLayout.LayoutParams(dp(44), dp(44)));
        topBar.addView(previewBtn, new LinearLayout.LayoutParams(dp(44), dp(44)));
        topBar.addView(menuBtn, new LinearLayout.LayoutParams(dp(44), dp(44)));
        mainCol.addView(topBar, lp(-1, -2));
        tabScroll = new HorizontalScrollView(this);
        tabScroll.setHorizontalScrollBarEnabled(false);
        tabScroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        tabStrip = new LinearLayout(this);
        tabStrip.setOrientation(LinearLayout.HORIZONTAL);
        tabStrip.setGravity(Gravity.BOTTOM);
        tabStrip.setPadding(0, dp(6), dp(8), 0);
        tabScroll.addView(tabStrip, lp(-2, -2));
        mainCol.addView(tabScroll, lp(-1, -2));
        tabDivider = new View(this);
        mainCol.addView(tabDivider, lp(-1, Math.max(1, dp(1))));
        findBar = new LinearLayout(this);
        findBar.setOrientation(LinearLayout.VERTICAL);
        findBar.setPadding(dp(10), dp(8), dp(10), dp(8));
        findBar.setVisibility(View.GONE);
        LinearLayout fr = new LinearLayout(this);
        findInput = makeInput("Find");
        findCount = new TextView(this);
        findCount.setTextSize(12);
        findCount.setGravity(Gravity.CENTER);
        IconView prevM = findIcon("up");
        IconView nextM = findIcon("down");
        IconView closeF = findIcon("close");
        fr.addView(findInput, new LinearLayout.LayoutParams(0, dp(42), 1f));
        fr.addView(findCount, new LinearLayout.LayoutParams(dp(56), dp(42)));
        fr.addView(prevM, iconLp());
        fr.addView(nextM, iconLp());
        fr.addView(closeF, iconLp());
        findBar.addView(fr);
        LinearLayout rr = new LinearLayout(this);
        rr.setPadding(0, dp(6), 0, 0);
        replaceInput = makeInput("Replace with");
        Button repBtn = smallBtn("Replace"), repAllBtn = smallBtn("Replace all");
        repAllBtn.setTag("accentBtn");
        LinearLayout.LayoutParams rip = new LinearLayout.LayoutParams(0, dp(42), 1f);
        rip.setMargins(0, 0, dp(2), 0);
        LinearLayout.LayoutParams rbp = new LinearLayout.LayoutParams(dp(86), dp(42));
        rbp.setMargins(dp(2), 0, dp(2), 0);
        LinearLayout.LayoutParams rap = new LinearLayout.LayoutParams(dp(104), dp(42));
        rap.setMargins(dp(2), 0, 0, 0);
        rr.addView(replaceInput, rip);
        rr.addView(repBtn, rbp);
        rr.addView(repAllBtn, rap);
        findBar.addView(rr);
        mainCol.addView(findBar, lp(-1, -2));
        findDivider = new View(this);
        findDivider.setVisibility(View.GONE);
        mainCol.addView(findDivider, lp(-1, Math.max(1, dp(1))));
        editor = new EditorView(this);
        editor.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        editor.setTypeface(Typeface.MONOSPACE);
        editor.setTextSize(fontSize);
        editor.setLineSpacing(0, 1.3f);
        editor.setGravity(Gravity.TOP | Gravity.START);
        editor.setHorizontallyScrolling(false);
        editor.setOverScrollMode(View.OVER_SCROLL_NEVER);
        applyEditorPadding();
        vScroll = new ScrollView(this);
        vScroll.setFillViewport(true);
        vScroll.setVerticalScrollBarEnabled(false);
        vScroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        vScroll.addView(editor, new ScrollView.LayoutParams(-1, -2));
        vScroll.setOnScrollChangeListener((v, x, y, ox, oy) -> editor.invalidate());
        hScroll = new HorizontalScrollView(this);
        hScroll.setFillViewport(true);
        hScroll.setHorizontalScrollBarEnabled(true);
        hScroll.setScrollbarFadingEnabled(false);
        hScroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        hScroll.addView(vScroll, new HorizontalScrollView.LayoutParams(-1, -1));
        mainCol.addView(hScroll, new LinearLayout.LayoutParams(-1, 0, 1f));
        statusDivider = new View(this);
        mainCol.addView(statusDivider, lp(-1, Math.max(1, dp(1))));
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
        reloadBtn = new IconView("reload");
        reloadBtn.setContentDescription("Reload preview");
        closePreviewBtn = new IconView("close");
        closePreviewBtn.setContentDescription("Close preview");
        pBar.addView(previewTitle, new LinearLayout.LayoutParams(0, -2, 1f));
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(dp(42), dp(42));
        cp.setMargins(dp(8), 0, 0, 0);
        pBar.addView(reloadBtn, cp);
        LinearLayout.LayoutParams cp2 = new LinearLayout.LayoutParams(dp(42), dp(42));
        cp2.setMargins(dp(8), 0, 0, 0);
        pBar.addView(closePreviewBtn, cp2);
        previewBox.addView(pBar, lp(-1, -2));
        previewNotice = new LinearLayout(this);
        previewNotice.setOrientation(LinearLayout.HORIZONTAL);
        previewNotice.setGravity(Gravity.CENTER_VERTICAL);
        previewNotice.setPadding(dp(14), dp(8), dp(10), dp(8));
        previewNotice.setTag("surface2");
        previewNotice.setVisibility(View.GONE);
        previewNoticeText = new TextView(this);
        previewNoticeText.setTextSize(13);
        Button chooseFolderBtn = smallBtn("Choose folder");
        previewNotice.addView(previewNoticeText, new LinearLayout.LayoutParams(0, -2, 1f));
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
        ws.setAllowContentAccess(false);
        preview.setWebViewClient(new WebViewClient() {
            public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                Uri url = request.getUrl();
                if (url == null || !"pocketpad.local".equals(url.getHost())) return null;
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
                            InputStream in = getContentResolver().openInputStream(doc);
                            return new WebResourceResponse(mimeForPath(path), "UTF-8", in);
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
        reloadBtn.setOnClickListener(v -> loadPreview(true));
        closePreviewBtn.setOnClickListener(v -> closePreview());
        chooseFolderBtn.setOnClickListener(v -> {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
            startActivityForResult(i, REQ_FOLDER);
        });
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

    private IconView findIcon(String kind) {
        IconView iv = new IconView(kind);
        findIconBtns.add(iv);
        return iv;
    }

    private LinearLayout.LayoutParams iconLp() {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(dp(42), dp(42));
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
        inner.setPadding(dp(18), dp(22), dp(18), dp(22));
        sv.addView(inner);
        pane.addView(sv, new LinearLayout.LayoutParams(-1, -1));
    }

    abstract static class SimpleWatcher implements TextWatcher {
        public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
        public void afterTextChanged(Editable s) {}
    }

    private void applyEditorPadding() {
        editor.setPadding(showLines ? dp(56) : dp(14), dp(14), dp(14), dp(120));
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
        if (active.dirty) {
            SpannableString title = new SpannableString(active.name + "  ●");
            int at = title.length() - 1;
            title.setSpan(new ForegroundColorSpan(cAmber), at, at + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            title.setSpan(new RelativeSizeSpan(0.85f), at, at + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            titleText.setText(title);
        } else titleText.setText(active.name);
        previewBtn.setVisibility(active.type.equals("html") ? View.VISIBLE : View.GONE);
        tabStrip.removeAllViews();
        for (final Doc d : docs) {
            LinearLayout tab = new LinearLayout(this);
            tab.setOrientation(LinearLayout.HORIZONTAL);
            tab.setGravity(Gravity.CENTER_VERTICAL);
            tab.setPadding(dp(12), dp(7), dp(3), dp(7));
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(d == active ? cBg : 0);
            bg.setCornerRadii(new float[]{dp(10), dp(10), dp(10), dp(10), 0, 0, 0, 0});
            tab.setBackground(bg);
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
            close.color = cMuted;
            close.setContentDescription("Close " + d.name);
            tab.addView(dot);
            tab.addView(label);
            tab.addView(close, new LinearLayout.LayoutParams(dp(28), dp(28)));
            tab.setOnClickListener(v -> switchDoc(d));
            close.setOnClickListener(v -> closeDoc(d));
            tabStrip.addView(tab, tp);
        }
        IconView plus = new IconView("plus", false);
        plus.color = cMuted;
        plus.setContentDescription("New file");
        plus.setOnClickListener(v -> addDoc(newDoc(uniqueName("untitled", "txt"), "", false)));
        LinearLayout.LayoutParams pp = new LinearLayout.LayoutParams(dp(40), dp(40));
        pp.gravity = Gravity.BOTTOM;
        tabStrip.addView(plus, pp);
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
            if (active.type.equals("html") || active.type.equals("php")) {
                highlightMixed(e, t);
            } else if (active.type.equals("css")) {
                highlightCss(e, t, 0, t.length());
            } else if (active.type.equals("md")) {
                spanIn(e, t, 0, t.length(), "(?m)^#{1,6} .*$", cTag);
                spanIn(e, t, 0, t.length(), "\\*\\*[^*]+\\*\\*|`[^`]+`", cStr);
                spanIn(e, t, 0, t.length(), "\\[[^\\]]+\\]\\([^)]+\\)", cKw);
            } else if (active.type.equals("py")) {
                highlightPy(e, t, 0, t.length());
            } else if (active.type.equals("xml")) {
                highlightHtml(e, t, 0, t.length());
            } else if (active.type.equals("yaml")) {
                highlightYaml(e, t, 0, t.length());
            } else if (active.type.equals("sh")) {
                highlightShell(e, t, 0, t.length());
            } else if (active.type.equals("sql")) {
                highlightSql(e, t, 0, t.length());
            } else if (active.type.equals("java") || active.type.equals("kt") || active.type.equals("c")
                    || active.type.equals("cpp") || active.type.equals("cs")) {
                highlightCFamily(e, t, 0, t.length());
            } else {
                highlightJs(e, t, 0, t.length());
                if (active.type.equals("json")) spanIn(e, t, 0, t.length(), "\"[^\"]+\"(?=\\s*:)", cTag);
            }
        }
        highlighting = false;
    }

    private void highlightMixed(Editable e, String t) {
        List<int[]> regions = new ArrayList<int[]>();
        List<String> kinds = new ArrayList<String>();
        collectRegions(t, "(?is)<style\\b[^>]*>(.*?)</style\\s*>", "css", regions, kinds);
        collectRegions(t, "(?is)<script\\b[^>]*>(.*?)</script\\s*>", "js", regions, kinds);
        collectRegions(t, "(?s)<\\?(?:php|=)(.*?)\\?>", "php", regions, kinds);
        List<Integer> order = new ArrayList<Integer>();
        for (int i = 0; i < regions.size(); i++) order.add(i);
        Collections.sort(order, (a, b) -> regions.get(a)[0] - regions.get(b)[0]);
        int cursor = 0;
        for (int idx : order) {
            int from = regions.get(idx)[0], to = regions.get(idx)[1];
            if (from < cursor) continue;
            highlightHtml(e, t, cursor, from);
            String kind = kinds.get(idx);
            if (kind.equals("css")) highlightCss(e, t, from, to);
            else if (kind.equals("js")) highlightJs(e, t, from, to);
            else highlightPhp(e, t, from, to);
            cursor = to;
        }
        highlightHtml(e, t, cursor, t.length());
    }

    private void collectRegions(String t, String regex, String kind, List<int[]> regions, List<String> kinds) {
        Matcher m = Pattern.compile(regex).matcher(t);
        while (m.find()) {
            regions.add(new int[]{m.start(1), m.end(1)});
            kinds.add(kind);
        }
    }

    private void highlightHtml(Editable e, String t, int from, int to) {
        spanIn(e, t, from, to, "<!--[\\s\\S]*?-->", cCom);
        spanIn(e, t, from, to, "</?[a-zA-Z][^>\\s]*", cTag);
        spanIn(e, t, from, to, "\\s[a-zA-Z-]+(?==)", cKw);
        spanIn(e, t, from, to, "\"[^\"]*\"|'[^']*'", cStr);
    }

    private void highlightCss(Editable e, String t, int from, int to) {
        spanIn(e, t, from, to, "/\\*[\\s\\S]*?\\*/", cCom);
        spanIn(e, t, from, to, "[.#]?[a-zA-Z][\\w-]*(?=\\s*[,{])", cTag);
        spanIn(e, t, from, to, "[a-zA-Z-]+(?=\\s*:)", cKw);
        spanIn(e, t, from, to, "\"[^\"]*\"|'[^']*'", cStr);
        spanIn(e, t, from, to, "#[0-9a-fA-F]{3,8}\\b|\\b\\d+(\\.\\d+)?(px|em|rem|%|vh|vw|s|ms)?\\b", cNum);
    }

    private void highlightJs(Editable e, String t, int from, int to) {
        spanIn(e, t, from, to, "/\\*[\\s\\S]*?\\*/|//[^\\n]*", cCom);
        spanIn(e, t, from, to, "\"(?:\\\\.|[^\"\\\\])*\"|'(?:\\\\.|[^'\\\\])*'|`(?:\\\\.|[^`\\\\])*`", cStr);
        spanIn(e, t, from, to, "\\b(const|let|var|function|return|if|else|for|while|class|new|import|from|export|default|await|async|true|false|null|undefined|this|typeof|instanceof|switch|case|break|continue|try|catch|throw|interface|type|enum|extends|implements|public|private|readonly|void)\\b", cKw);
        spanIn(e, t, from, to, "\\b\\d+(\\.\\d+)?\\b", cNum);
    }

    private void highlightPhp(Editable e, String t, int from, int to) {
        spanIn(e, t, from, to, "/\\*[\\s\\S]*?\\*/|//[^\\n]*|#[^\\n]*", cCom);
        spanIn(e, t, from, to, "\"(?:\\\\.|[^\"\\\\])*\"|'(?:\\\\.|[^'\\\\])*'", cStr);
        spanIn(e, t, from, to, "\\$[a-zA-Z_]\\w*", cTag);
        spanIn(e, t, from, to, "\\b(echo|print|function|return|if|else|elseif|foreach|while|for|class|new|public|private|protected|static|try|catch|throw|as|use|namespace|extends|implements|true|false|null|and|or|not|require|include|require_once|include_once|isset|empty|array)\\b", cKw);
        spanIn(e, t, from, to, "\\b\\d+(\\.\\d+)?\\b", cNum);
    }

    private void highlightPy(Editable e, String t, int from, int to) {
        spanIn(e, t, from, to, "#[^\\n]*", cCom);
        spanIn(e, t, from, to, "\"\"\"[\\s\\S]*?\"\"\"|'''[\\s\\S]*?'''|\"(?:\\\\.|[^\"\\\\])*\"|'(?:\\\\.|[^'\\\\])*'", cStr);
        spanIn(e, t, from, to, "@[a-zA-Z_]\\w*", cTag);
        spanIn(e, t, from, to, "\\b(def|class|return|if|elif|else|for|while|import|from|as|with|try|except|finally|raise|pass|break|continue|lambda|yield|global|nonlocal|assert|del|in|is|not|and|or|True|False|None|async|await|print|len|range|str|int|float|list|dict|set|self)\\b", cKw);
        spanIn(e, t, from, to, "\\b\\d+(\\.\\d+)?\\b", cNum);
    }

    private void highlightCFamily(Editable e, String t, int from, int to) {
        spanIn(e, t, from, to, "/\\*[\\s\\S]*?\\*/|//[^\\n]*", cCom);
        spanIn(e, t, from, to, "(?m)^\\s*#[a-zA-Z]+[^\\n]*", cTag);
        spanIn(e, t, from, to, "\"(?:\\\\.|[^\"\\\\])*\"|'(?:\\\\.|[^'\\\\])*'", cStr);
        spanIn(e, t, from, to, "@[a-zA-Z_]\\w*", cTag);
        spanIn(e, t, from, to, "\\b(public|private|protected|static|final|void|int|long|double|float|boolean|bool|char|byte|short|class|interface|enum|extends|implements|new|return|if|else|for|while|do|switch|case|break|continue|try|catch|finally|throw|throws|import|package|namespace|using|struct|union|typedef|const|unsigned|signed|virtual|override|abstract|fun|val|var|object|companion|when|is|in|as|this|super|null|true|false|String|async|await|internal|sealed|data|init|sizeof|auto|template|typename|nullptr|foreach|delegate|event|get|set)\\b", cKw);
        spanIn(e, t, from, to, "\\b\\d+(\\.\\d+)?[fFlLuU]*\\b", cNum);
    }

    private void highlightYaml(Editable e, String t, int from, int to) {
        spanIn(e, t, from, to, "#[^\\n]*", cCom);
        spanIn(e, t, from, to, "(?m)^\\s*-?\\s*[a-zA-Z_][\\w-]*(?=\\s*:)", cTag);
        spanIn(e, t, from, to, "\"[^\"]*\"|'[^']*'", cStr);
        spanIn(e, t, from, to, "\\b(true|false|null|yes|no|on|off)\\b", cKw);
        spanIn(e, t, from, to, "\\b\\d+(\\.\\d+)?\\b", cNum);
    }

    private void highlightShell(Editable e, String t, int from, int to) {
        spanIn(e, t, from, to, "#[^\\n]*", cCom);
        spanIn(e, t, from, to, "\"(?:\\\\.|[^\"\\\\])*\"|'[^']*'", cStr);
        spanIn(e, t, from, to, "\\$\\{?[a-zA-Z_]\\w*\\}?|\\$[0-9@#?]", cTag);
        spanIn(e, t, from, to, "\\b(if|then|else|elif|fi|for|while|until|do|done|case|esac|function|return|exit|echo|printf|read|local|export|source|set|shift|test|in)\\b", cKw);
        spanIn(e, t, from, to, "\\b\\d+\\b", cNum);
    }

    private void highlightSql(Editable e, String t, int from, int to) {
        spanIn(e, t, from, to, "/\\*[\\s\\S]*?\\*/|--[^\\n]*", cCom);
        spanIn(e, t, from, to, "'(?:''|[^'])*'|\"[^\"]*\"", cStr);
        spanIn(e, t, from, to, "(?i)\\b(select|from|where|insert|into|values|update|set|delete|create|table|drop|alter|add|primary|key|foreign|references|join|left|right|inner|outer|on|group|by|order|having|limit|offset|as|and|or|not|null|is|in|like|between|exists|case|when|then|else|end|distinct|union|all|count|sum|avg|max|min|index|view|trigger|begin|commit|rollback|transaction|int|integer|varchar|text|boolean|date|timestamp)\\b", cKw);
        spanIn(e, t, from, to, "\\b\\d+(\\.\\d+)?\\b", cNum);
    }

    private void spanIn(Editable e, String t, int from, int to, String regex, int color) {
        if (from >= to) return;
        Matcher m = Pattern.compile(regex).matcher(t);
        m.region(from, to);
        while (m.find()) e.setSpan(new ForegroundColorSpan(color), m.start(), m.end(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
    }

    private void applyTheme() {
        if (dark) {
            cBg = 0xFF0F1116; cSurface = 0xFF161922; cSurface2 = 0xFF1C202B; cBorder = 0xFF272C38;
            cText = 0xFFE7E9F0; cMuted = 0xFF8F97AB; cAccent = 0xFF008B8B; cAccentInk = 0xFFFFFFFF;
            cAmber = 0xFFE2C08D; cRed = 0xFFF47067; cKw = 0xFFC792EA; cStr = 0xFFC3E88D; cCom = 0xFF697098; cNum = 0xFFF78C6C; cTag = 0xFF7DD3C8;
        } else {
            cBg = 0xFFF4F6F9; cSurface = 0xFFFFFFFF; cSurface2 = 0xFFECEFF4; cBorder = 0xFFD7DCE6;
            cText = 0xFF171A21; cMuted = 0xFF667085; cAccent = 0xFF008B8B; cAccentInk = 0xFFFFFFFF;
            cAmber = 0xFFB7791F; cRed = 0xFFD92D20; cKw = 0xFF7C3AED; cStr = 0xFF15803D; cCom = 0xFF94A3B8; cNum = 0xFFEA580C; cTag = 0xFF008B8B;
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
        drawer.setBackgroundColor(cSurface);
        rightPane.setBackgroundColor(cSurface);
        previewBox.setBackgroundColor(cSurface);
        editor.setBackgroundColor(cBg);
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
        titleText.setTextColor(cText);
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
            if (iv == previewBtn) iv.color = cAccent;
            else if (iv == searchBtn) iv.color = findOpen ? cAccent : cText;
            else if (iv == closePreviewBtn) iv.color = cAccentInk;
            else if ("danger".equals(iv.getTag())) iv.color = cRed;
            else if ("muted".equals(iv.getTag())) iv.color = cMuted;
            else iv.color = cText;
            iv.invalidate();
        }
        for (IconView iv : findIconBtns) iv.setBackground(round(cSurface2, cBorder, 10));
        GradientDrawable reloadBg = new GradientDrawable();
        reloadBg.setShape(GradientDrawable.OVAL);
        reloadBg.setColor(cSurface2);
        reloadBg.setStroke(dp(1), cBorder);
        reloadBtn.setBackground(reloadBg);
        GradientDrawable closeBg = new GradientDrawable();
        closeBg.setShape(GradientDrawable.OVAL);
        closeBg.setColor(cAccent);
        closePreviewBtn.setBackground(closeBg);
        recolorTree(drawer);
        recolorTree(rightPane);
        recolorTree(previewBox);
        recolorTree(findBar);
        getWindow().setStatusBarColor(0xFF000000);
        getWindow().setNavigationBarColor(cSurface);
        int flags = getWindow().getDecorView().getSystemUiVisibility();
        flags &= ~View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
        if (dark) flags &= ~View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
        else flags |= View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
        getWindow().getDecorView().setSystemUiVisibility(flags);
        editor.invalidate();
    }

    private void recolorTree(View v) {
        if (v instanceof TextView && !(v instanceof Button)) {
            Object tag = v.getTag();
            if ("dot".equals(tag)) ((TextView) v).setTextColor(active != null && active.dirty ? cAmber : cMuted);
            else if ("danger".equals(tag)) ((TextView) v).setTextColor(cRed);
            else ((TextView) v).setTextColor("muted".equals(tag) ? cMuted : cText);
        }
        if (v instanceof Button) {
            Button b = (Button) v;
            if ("accentBtn".equals(b.getTag())) {
                b.setTextColor(cAccentInk);
                b.setBackground(round(cAccent, cAccent, 10));
            } else {
                b.setTextColor(cText);
                b.setBackground(round(cSurface2, cBorder, 10));
            }
        }
        if ("surface".equals(v.getTag())) v.setBackgroundColor(cSurface);
        if ("surface2".equals(v.getTag())) v.setBackgroundColor(cSurface2);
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

    private void addActiveHeader(LinearLayout inner) {
        if (active == null) return;
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(2), 0, dp(2));
        TextView dot = new TextView(this);
        dot.setText(active.dirty ? "●" : "○");
        dot.setTextSize(13);
        dot.setTag("dot");
        dot.setPadding(0, 0, dp(8), 0);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        TextView name = new TextView(this);
        name.setText(active.name);
        name.setTextSize(16);
        name.setTypeface(null, Typeface.BOLD);
        name.setSingleLine(true);
        name.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        TextView meta = new TextView(this);
        meta.setText(active.type.toUpperCase() + (active.dirty ? "  ·  Unsaved changes" : "  ·  Saved"));
        meta.setTextSize(12);
        meta.setTag("muted");
        col.addView(name);
        col.addView(meta);
        row.addView(dot);
        row.addView(col, new LinearLayout.LayoutParams(0, -2, 1f));
        inner.addView(row);
    }

    private void buildDrawer() {
        LinearLayout inner = new LinearLayout(this);
        paneScroll(drawer, inner);
        addActiveHeader(inner);
        inner.addView(sectionLabel("FILE"));
        View newBtn = paneRow("New file", "plus");
        View openBtn = paneRow("Open file", "folder");
        View saveBtn = paneRow("Save", "save", active == null || !active.dirty ? "muted" : null);
        View saveAsBtn = paneRow("Save as", "saveAs");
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
            View b = paneRow(r[1], "file");
            b.setOnClickListener(v -> { closePanes(); openUri(Uri.parse(r[0])); });
            recentsBox.addView(b);
        }
        if (!recents.isEmpty()) {
            View clearHist = paneRow("Clear history", "history", "danger");
            clearHist.setOnClickListener(v -> {
                new AlertDialog.Builder(this)
                    .setTitle("Clear history")
                    .setMessage("Remove all recent files from this list? Open files are not affected.")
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
        addThemeSlider(settingsBox);
        settingsBox.addView(settingRow("Word wrap", wrap ? "On" : "Off", "wrap", () -> {
            wrap = !wrap;
            prefs.edit().putBoolean("wrap", wrap).apply();
            updateEditorWidth();
            buildDrawer();
        }));
        settingsBox.addView(settingRow("Line numbers", showLines ? "On" : "Off", "list", () -> {
            showLines = !showLines;
            prefs.edit().putBoolean("lines", showLines).apply();
            applyEditorPadding();
            updateEditorWidth();
            editor.invalidate();
            buildDrawer();
        }));
        settingsBox.addView(settingRow("Syntax colors", highlight ? "On" : "Off", "code", () -> {
            highlight = !highlight;
            prefs.edit().putBoolean("highlight", highlight).apply();
            scheduleHighlight();
            buildDrawer();
        }));
        LinearLayout fontRow = new LinearLayout(this);
        fontRow.setOrientation(LinearLayout.HORIZONTAL);
        fontRow.setGravity(Gravity.CENTER_VERTICAL);
        fontRow.setPadding(0, dp(11), 0, dp(2));
        IconView fontIcon = new IconView("type");
        fontIcon.setTag("muted");
        fontIcon.color = cMuted;
        fontIcon.setClickable(false);
        TextView fontLabel = new TextView(this);
        fontLabel.setText("Font size");
        fontLabel.setTextSize(14);
        fontLabel.setPadding(dp(10), 0, 0, 0);
        final TextView fontValue = new TextView(this);
        fontValue.setText(fontSize + "sp");
        fontValue.setTextSize(14);
        fontValue.setTag("muted");
        fontValue.setGravity(Gravity.END);
        fontRow.addView(fontIcon, new LinearLayout.LayoutParams(dp(24), dp(24)));
        fontRow.addView(fontLabel, new LinearLayout.LayoutParams(0, -2, 1f));
        fontRow.addView(fontValue);
        settingsBox.addView(fontRow);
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
        settingsBox.addView(fontSlider);
        recolorTree(drawer);
    }

    private SeekBar makeSlider(int max, int progress) {
        SeekBar sb = new SeekBar(this);
        sb.setMax(max);
        sb.setProgress(progress);
        sb.setThumbOffset(0);
        sb.setPadding(dp(14), dp(4), dp(14), dp(8));
        sb.getProgressDrawable().setColorFilter(cAccent, PorterDuff.Mode.SRC_IN);
        if (sb.getThumb() != null) sb.getThumb().setColorFilter(cAccent, PorterDuff.Mode.SRC_IN);
        return sb;
    }

    private void addThemeSlider(LinearLayout box) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(11), 0, dp(2));
        IconView icon = new IconView(themeMode == 1 ? "sun" : "moon");
        icon.setTag("muted");
        icon.color = cMuted;
        icon.setClickable(false);
        TextView label = new TextView(this);
        label.setText("Theme");
        label.setTextSize(14);
        label.setPadding(dp(10), 0, 0, 0);
        final TextView value = new TextView(this);
        value.setText(themeName());
        value.setTextSize(14);
        value.setTag("muted");
        value.setGravity(Gravity.END);
        row.addView(icon, new LinearLayout.LayoutParams(dp(24), dp(24)));
        row.addView(label, new LinearLayout.LayoutParams(0, -2, 1f));
        row.addView(value);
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
        labels.setPadding(dp(4), 0, dp(4), dp(6));
        String[] names = {"System", "Day", "Night"};
        int[] gravities = {Gravity.START, Gravity.CENTER, Gravity.END};
        for (int i = 0; i < 3; i++) {
            TextView t = new TextView(this);
            t.setText(names[i]);
            t.setTextSize(12);
            t.setTag(themeMode == i ? null : "muted");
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
        View undoBtn = paneRow("Undo", "undo");
        View redoBtn = paneRow("Redo", "redo");
        View gotoBtn = paneRow("Go to line", "goto");
        inner.addView(undoBtn);
        inner.addView(redoBtn);
        inner.addView(gotoBtn);
        undoBtn.setOnClickListener(v -> { closePanes(); editor.onTextContextMenuItem(android.R.id.undo); });
        redoBtn.setOnClickListener(v -> { closePanes(); editor.onTextContextMenuItem(android.R.id.redo); });
        gotoBtn.setOnClickListener(v -> { closePanes(); goToLine(); });
        inner.addView(sectionLabel("FILE"));
        View dupBtn = paneRow("Duplicate", "copy");
        View copyBtn = paneRow("Copy all", "clip");
        View clearBtn = paneRow("Clear", "trash", "danger");
        View closeBtn = paneRow("Close file", "close", "danger");
        inner.addView(dupBtn);
        inner.addView(copyBtn);
        inner.addView(clearBtn);
        inner.addView(closeBtn);
        dupBtn.setOnClickListener(v -> { closePanes(); duplicateDoc(); });
        copyBtn.setOnClickListener(v -> { closePanes(); copyAll(); });
        clearBtn.setOnClickListener(v -> { closePanes(); clearDoc(); });
        closeBtn.setOnClickListener(v -> { closePanes(); closeDoc(active); });
        recolorTree(rightPane);
    }

    private View settingRow(String label, String value, String iconKind, Runnable action) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(11), 0, dp(11));
        IconView icon = new IconView(iconKind);
        icon.setTag("muted");
        icon.color = cMuted;
        icon.setClickable(false);
        TextView l = new TextView(this);
        l.setText(label);
        l.setTextSize(14);
        l.setPadding(dp(10), 0, 0, 0);
        TextView v = new TextView(this);
        v.setText(value);
        v.setTextSize(14);
        v.setTag("muted");
        v.setGravity(Gravity.END);
        row.addView(icon, new LinearLayout.LayoutParams(dp(24), dp(24)));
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

    private Uri findInTree(Uri treeUri, String path) {
        String[] parts = path.split("/");
        String currentId = DocumentsContract.getTreeDocumentId(treeUri);
        for (int i = 0; i < parts.length; i++) {
            Uri children = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, currentId);
            Cursor c = null;
            String foundId = null;
            try {
                c = getContentResolver().query(children,
                    new String[]{DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME},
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
        String ext = extOf(path);
        switch (ext) {
            case "css": return "text/css";
            case "js": case "mjs": return "text/javascript";
            case "json": return "application/json";
            case "html": case "htm": return "text/html";
            case "png": return "image/png";
            case "jpg": case "jpeg": return "image/jpeg";
            case "gif": return "image/gif";
            case "svg": return "image/svg+xml";
            case "webp": return "image/webp";
            case "woff": return "font/woff";
            case "woff2": return "font/woff2";
            case "ttf": return "font/ttf";
            default: return "application/octet-stream";
        }
    }

    private void openPreview() {
        if (active == null) return;
        hideKeyboardAndHandle();
        syncActive();
        previewTitle.setText(active.name);
        previewBox.setVisibility(View.VISIBLE);
        previewOpen = true;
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
        preview.loadDataWithBaseURL("https://pocketpad.local/", editor.getText().toString(), "text/html", "UTF-8", null);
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
    }

    private void openFind() {
        findOpen = true;
        searchBtn.color = cAccent;
        searchBtn.invalidate();
        findBar.setVisibility(View.VISIBLE);
        findDivider.setVisibility(View.VISIBLE);
        int s = editor.getSelectionStart(), e = editor.getSelectionEnd();
        String t = editor.getText().toString();
        if (e > s && !t.substring(s, e).contains("\n")) findInput.setText(t.substring(s, e));
        findInput.requestFocus();
        findInput.selectAll();
        computeMatches(false);
    }

    private void closeFind() {
        findOpen = false;
        searchBtn.color = cText;
        searchBtn.invalidate();
        findBar.setVisibility(View.GONE);
        findDivider.setVisibility(View.GONE);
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
            .setMessage("Delete all text in this file?")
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
            case "php": return "php";
            case "css": return "css";
            case "js": case "mjs": case "cjs": case "ts": case "tsx": case "jsx": return "js";
            case "json": return "json";
            case "md": case "markdown": return "md";
            case "py": return "py";
            case "java": return "java";
            case "kt": case "kts": return "kt";
            case "c": case "h": return "c";
            case "cpp": case "cc": case "cxx": case "hpp": return "cpp";
            case "cs": return "cs";
            case "xml": case "svg": return "xml";
            case "yml": case "yaml": return "yaml";
            case "sh": case "bash": case "zsh": return "sh";
            case "sql": return "sql";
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
            case "xml": return "text/xml";
            default: return "text/plain";
        }
    }

    private String detectType(String name, String content) {
        String fromExt = typeFromExt(extOf(name));
        if (fromExt != null && !fromExt.equals("txt")) return fromExt;
        String head = content == null ? "" : content.trim();
        if (head.length() > 2000) head = head.substring(0, 2000);
        String low = head.toLowerCase();
        if (low.startsWith("<?php")) return "php";
        if (low.startsWith("<?xml")) return "xml";
        if (low.startsWith("<!doctype html") || low.startsWith("<html")) return "html";
        if (low.startsWith("#!/") && low.contains("python")) return "py";
        if (low.startsWith("#!/") && (low.contains("bash") || low.contains("/sh") || low.contains("zsh"))) return "sh";
        if (head.startsWith("{") || head.startsWith("[")) {
            try { new JSONObject(content); return "json"; } catch (Exception e) {}
            try { new JSONArray(content); return "json"; } catch (Exception e) {}
        }
        if (low.startsWith("select ") || low.startsWith("insert into") || low.startsWith("create table")
            || low.startsWith("update ") || low.startsWith("delete from")) return "sql";
        if (head.startsWith("def ") || head.startsWith("from ") && head.contains(" import ")
            || head.startsWith("print(") || head.startsWith("import os") || head.startsWith("import sys")) return "py";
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
        b.setMinHeight(dp(42)); b.setMinimumHeight(dp(42));
        b.setElevation(0);
        b.setStateListAnimator(null);
        b.setTag("small");
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2, dp(42));
        p.setMargins(dp(2), 0, dp(2), 0);
        b.setLayoutParams(p);
        return b;
    }

    private View paneRow(String text, String iconKind) {
        return paneRow(text, iconKind, null);
    }

    private View paneRow(String text, String iconKind, String state) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(11), 0, dp(11));
        IconView icon = new IconView(iconKind);
        icon.setTag("danger".equals(state) ? "danger" : "muted");
        icon.color = "danger".equals(state) ? cRed : cMuted;
        icon.setClickable(false);
        TextView label = new TextView(this);
        label.setText(text);
        label.setTextSize(15);
        label.setTag(state);
        label.setSingleLine(true);
        label.setEllipsize(TextUtils.TruncateAt.END);
        label.setPadding(dp(10), 0, 0, 0);
        row.addView(icon, new LinearLayout.LayoutParams(dp(24), dp(24)));
        row.addView(label, new LinearLayout.LayoutParams(0, -2, 1f));
        return row;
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
