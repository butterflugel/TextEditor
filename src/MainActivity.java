import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class MainActivity extends Activity {

    private static final int REQ_OPEN = 1;
    private static final int REQ_SAVE_AS = 2;
    private static final int REQ_TREE = 3;
    private static final int REQ_EXPORT = 4;
    private static final int REQ_IMPORT = 5;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private SettingsStore store;
    private ThemeManager themes;
    private DocumentManager documents;
    private CodeEditText editor;
    private PreviewController preview;
    private SearchPanel searchPanel;
    private SidePanel leftPanel;
    private SidePanel rightPanel;
    private SettingsPanel settingsPanel;
    private FrameLayout root;
    private LinearLayout toolbar;
    private LinearLayout tabBar;
    private HorizontalScrollView tabScroller;
    private TextView titleView;
    private TextView statusView;
    private View scrim;
    private LinearLayout previewBox;
    private LinearLayout previewBar;
    private TextView previewTitle;
    private TextView debugButton;
    private ScrollView debugScroller;
    private TextView debugView;
    private boolean previewVisible;
    private boolean loadingEditor;
    private List<SearchEngine.Match> matches = new ArrayList<SearchEngine.Match>();
    private int currentMatch = -1;
    private Runnable highlightTask;
    private Runnable autosaveTask;
    private Runnable previewTask;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        installCrashCatcher();
        try {
            onCreateReal(savedInstanceState);
        } catch (Throwable t) {
            try {
                super.onCreate(savedInstanceState);
            } catch (Throwable ignored) {
            }
            showCrashDialog(t);
        }
    }

    private void installCrashCatcher() {
        Thread.setDefaultUncaughtExceptionHandler(
                new Thread.UncaughtExceptionHandler() {
                    public void uncaughtException(Thread thread, Throwable t) {
                        Log.e("TextEditor", "crash on " + thread.getName(), t);
                        showCrashDialog(t);
                        if (thread == Looper.getMainLooper().getThread()) {
                            Looper.loop();
                        }
                    }
                });
    }

    private void showCrashDialog(final Throwable t) {
        handler.post(new Runnable() {
            public void run() {
                StringWriter writer = new StringWriter();
                t.printStackTrace(new PrintWriter(writer));
                TextView view = new TextView(MainActivity.this);
                view.setText(writer.toString());
                view.setTextSize(11);
                view.setTextIsSelectable(true);
                view.setPadding(dp(16), dp(16), dp(16), dp(16));
                ScrollView scroller = new ScrollView(MainActivity.this);
                scroller.addView(view);
                new AlertDialog.Builder(MainActivity.this)
                        .setTitle("Crash: " + t.getClass().getSimpleName())
                        .setView(scroller)
                        .setPositiveButton("Close", null)
                        .show();
            }
        });
    }

    protected void onCreateReal(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        store = new SettingsStore(this);
        themes = new ThemeManager(this, store);
        documents = new DocumentManager(this);
        buildLayout();
        themes.addListener(new ThemeManager.Listener() {
            public void onThemeChanged(AppTheme theme, AppSettings settings) {
                applyAll();
            }
        });
        boolean restored = false;
        if (store.settings().restoreSession) {
            restored = documents.restoreSession();
        }
        if (!restored || documents.documents().isEmpty()) {
            newDocument();
        }
        handleIntent(getIntent());
        showActiveDocument();
        applyAll();
        scheduleAutosave();
        if (!store.lastLoadError().isEmpty()) {
            toast(store.lastLoadError());
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleIntent(intent);
        showActiveDocument();
    }

    @Override
    protected void onResume() {
        super.onResume();
        try {
            if (preview != null) preview.onResume();
            checkExternal();
        } catch (Throwable t) {
            showCrashDialog(t);
        }
    }

    @Override
    protected void onPause() {
        syncEditor();
        saveSessionQuietly();
        store.flush();
        if (preview != null) preview.onPause();
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        if (autosaveTask != null) handler.removeCallbacks(autosaveTask);
        if (preview != null) preview.destroy();
        executor.shutdownNow();
        super.onDestroy();
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        themes.refreshFromSystem();
        if (settingsPanel.getVisibility() == View.VISIBLE) settingsPanel.rebuild();
    }

    @Override
    public void onBackPressed() {
        if (settingsPanel.getVisibility() == View.VISIBLE) {
            settingsPanel.setVisibility(View.GONE);
        } else if (leftPanel.getVisibility() == View.VISIBLE
                || rightPanel.getVisibility() == View.VISIBLE) {
            closePanels();
        } else if (searchPanel.isShowing()) {
            closeSearch();
        } else if (previewVisible && preview.canGoBack()) {
            preview.goBack();
        } else if (previewVisible) {
            hidePreview();
        } else {
            super.onBackPressed();
        }
    }

    private void buildLayout() {
        root = new FrameLayout(this);
        LinearLayout main = new LinearLayout(this);
        main.setOrientation(LinearLayout.VERTICAL);
        root.addView(main, matchParent());

        toolbar = new LinearLayout(this);
        toolbar.setOrientation(LinearLayout.HORIZONTAL);
        toolbar.setGravity(Gravity.CENTER_VERTICAL);
        toolbar.setPadding(dp(4), dp(4), dp(4), dp(4));
        toolbar.addView(iconButton("☰", new Runnable() {
            public void run() { toggleLeftPanel(); }
        }));
        titleView = new TextView(this);
        titleView.setTextSize(16);
        titleView.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        titleView.setSingleLine(true);
        titleView.setPadding(dp(8), dp(8), dp(8), dp(8));
        titleView.setClickable(true);
        titleView.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { toggleRightPanel(); }
        });
        toolbar.addView(titleView, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        toolbar.addView(iconButton("↶", new Runnable() {
            public void run() { if (editor.undo()) afterEdit(); }
        }));
        toolbar.addView(iconButton("↷", new Runnable() {
            public void run() { if (editor.redo()) afterEdit(); }
        }));
        toolbar.addView(iconButton("🔍", new Runnable() {
            public void run() { openSearch(); }
        }));
        toolbar.addView(iconButton("👁", new Runnable() {
            public void run() { togglePreview(); }
        }));
        toolbar.addView(iconButton("💾", new Runnable() {
            public void run() { save(false); }
        }));
        toolbar.addView(iconButton("⋮", new Runnable() {
            public void run() { showMoreMenu(); }
        }));
        main.addView(toolbar);

        tabScroller = new HorizontalScrollView(this);
        tabScroller.setHorizontalScrollBarEnabled(false);
        tabBar = new LinearLayout(this);
        tabBar.setOrientation(LinearLayout.HORIZONTAL);
        tabBar.setPadding(dp(6), dp(5), dp(6), dp(5));
        tabScroller.addView(tabBar);
        main.addView(tabScroller);

        searchPanel = new SearchPanel(this, store.settings(), new SearchPanel.Listener() {
            public void onQueryChanged() { runSearch(false); }
            public void onNext() { stepMatch(1); }
            public void onPrevious() { stepMatch(-1); }
            public void onReplace() { replaceCurrent(); }
            public void onReplaceAll() { replaceAll(); }
            public void onClose() { closeSearch(); }
        });
        main.addView(searchPanel);

        FrameLayout content = new FrameLayout(this);
        editor = new CodeEditText(this);
        editor.setOnEditorChangeListener(new CodeEditText.OnEditorChangeListener() {
            public void onEditorChanged(CodeEditText view) {
                if (!loadingEditor) afterEdit();
            }
        });
        content.addView(editor, matchParent());
        buildPreviewBox(content);
        main.addView(content, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        statusView = new TextView(this);
        statusView.setTextSize(12);
        statusView.setSingleLine(true);
        statusView.setPadding(dp(10), dp(5), dp(10), dp(5));
        main.addView(statusView);

        scrim = new View(this);
        scrim.setBackgroundColor(0x66000000);
        scrim.setVisibility(View.GONE);
        scrim.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { closePanels(); }
        });
        root.addView(scrim, matchParent());

        SidePanel.Listener sideListener = sideListener();
        leftPanel = new SidePanel(this, themes, sideListener);
        FrameLayout.LayoutParams leftParams = new FrameLayout.LayoutParams(
                dp(300), ViewGroup.LayoutParams.MATCH_PARENT);
        leftParams.gravity = Gravity.START;
        root.addView(leftPanel, leftParams);
        rightPanel = new SidePanel(this, themes, sideListener);
        FrameLayout.LayoutParams rightParams = new FrameLayout.LayoutParams(
                dp(300), ViewGroup.LayoutParams.MATCH_PARENT);
        rightParams.gravity = Gravity.END;
        root.addView(rightPanel, rightParams);

        settingsPanel = new SettingsPanel(this, themes, new SettingsPanel.Listener() {
            public void onSettingsChanged(AppSettings settings) { }
            public void onExportSettings() { exportSettings(); }
            public void onImportSettings() { importSettings(); }
            public void onResetSettings() { toast("Settings reset"); }
        });
        settingsPanel.setVisibility(View.GONE);
        root.addView(settingsPanel, matchParent());
        setContentView(root);
    }

    private void buildPreviewBox(FrameLayout content) {
        preview = new PreviewController(this, new PreviewController.Listener() {
            public void onExternalLink(final String url) {
                try {
                    startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
                } catch (Exception e) {
                    toast("No app can open that link");
                }
            }
            public void onLocalDocument(String relativePath, String path, String uri) {
                if (uri != null && !uri.isEmpty()) {
                    openUri(Uri.parse(uri), 0);
                } else if (path != null && !path.isEmpty()) {
                    openPath(new File(path));
                }
            }
            public void onNotice(String message) { toast(message); }
            public void onDebugChanged(String debugText) {
                debugView.setText(debugText);
            }
            public void onTitleChanged(String title) {
                previewTitle.setText(title == null || title.isEmpty()
                        ? "Preview" : title);
            }
            public void onLoadingChanged(boolean loading) {
                if (loading) previewTitle.setText("Loading…");
            }
            public void onFindResult(int activeMatch, int totalMatches) { }
        });
        preview.setDebugEnabled(store.settings().previewDebugDefault);
        previewBox = new LinearLayout(this);
        previewBox.setOrientation(LinearLayout.VERTICAL);
        previewBox.setVisibility(View.GONE);
        previewBar = new LinearLayout(this);
        previewBar.setOrientation(LinearLayout.HORIZONTAL);
        previewBar.setGravity(Gravity.CENTER_VERTICAL);
        previewBar.setPadding(dp(6), dp(4), dp(6), dp(4));
        debugButton = barButton("🐞 Debug", new Runnable() {
            public void run() { toggleDebug(); }
        });
        previewBar.addView(debugButton);
        previewBar.addView(barButton("↻ Restart", new Runnable() {
            public void run() { restartPreview(); }
        }));
        previewTitle = new TextView(this);
        previewTitle.setText("Preview");
        previewTitle.setTextSize(14);
        previewTitle.setSingleLine(true);
        previewTitle.setPadding(dp(10), dp(6), dp(6), dp(6));
        previewBar.addView(previewTitle, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        previewBar.addView(barButton("✕", new Runnable() {
            public void run() { hidePreview(); }
        }));
        previewBox.addView(previewBar);
        FrameLayout webHolder = new FrameLayout(this);
        webHolder.addView(preview.getWebView(), matchParent());
        previewBox.addView(webHolder, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        debugView = new TextView(this);
        debugView.setTextSize(11);
        debugView.setTypeface(Typeface.MONOSPACE);
        debugView.setPadding(dp(10), dp(8), dp(10), dp(8));
        debugScroller = new ScrollView(this);
        debugScroller.addView(debugView);
        debugScroller.setVisibility(preview.isDebugEnabled()
                ? View.VISIBLE : View.GONE);
        previewBox.addView(debugScroller, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(150)));
        content.addView(previewBox, matchParent());
    }

    private SidePanel.Listener sideListener() {
        return new SidePanel.Listener() {
            public void onNew() { closePanels(); newDocument(); showActiveDocument(); }
            public void onOpen() { closePanels(); openPicker(); }
            public void onRecent(String location) {
                closePanels();
                if (location.startsWith("content://")) {
                    openUri(Uri.parse(location), 0);
                } else {
                    openPath(new File(location));
                }
            }
            public void onOutlineItem(OutlineParser.Item item) {
                closePanels();
                hidePreview();
                jumpTo(item.offset);
            }
            public void onSettings() {
                closePanels();
                settingsPanel.rebuild();
                settingsPanel.setVisibility(View.VISIBLE);
            }
            public void onRename() { closePanels(); renameDialog(); }
            public void onInfo() { closePanels(); showInfo(); }
            public void onFormat() { closePanels(); formatDocument(); }
            public void onValidate() { closePanels(); validateDocument(); }
            public void onSort() { closePanels(); sortDialog(); }
            public void onEncoding() { closePanels(); encodingDialog(); }
            public void onLineEnding() { closePanels(); lineEndingDialog(); }
            public void onPreviewFolder() { closePanels(); previewFolderPicker(); }
            public void onSaveAs() { closePanels(); saveAsPicker(); }
            public void onCloseTab() {
                closePanels();
                closeTab(documents.activeIndex());
            }
        };
    }

    private void applyAll() {
        AppTheme theme = themes.theme();
        themes.applyWindow(this);
        root.setBackgroundColor(theme.background);
        toolbar.setBackgroundColor(theme.toolbar);
        tabScroller.setBackgroundColor(theme.tabBar);
        statusView.setBackgroundColor(theme.surface);
        statusView.setTextColor(theme.muted);
        titleView.setTextColor(theme.text);
        for (int i = 0; i < toolbar.getChildCount(); i++) {
            View child = toolbar.getChildAt(i);
            if (child instanceof TextView) {
                ((TextView) child).setTextColor(theme.text);
            }
        }
        themes.applyEditor(editor);
        searchPanel.applyTheme(themes);
        previewBar.setBackgroundColor(theme.surface);
        previewTitle.setTextColor(theme.text);
        debugView.setTextColor(theme.muted);
        debugScroller.setBackgroundColor(theme.surface);
        for (int i = 0; i < previewBar.getChildCount(); i++) {
            View child = previewBar.getChildAt(i);
            if (child instanceof TextView) {
                ((TextView) child).setTextColor(theme.text);
            }
        }
        updateDebugButton();
        rebuildTabs();
        updateStatus();
        scheduleHighlight();
        if (leftPanel.getVisibility() == View.VISIBLE) rebuildLeft();
        if (rightPanel.getVisibility() == View.VISIBLE) {
            rightPanel.rebuildRight(documents.active());
        }
        if (previewVisible) schedulePreviewReload();
    }

    private void rebuildTabs() {
        tabBar.removeAllViews();
        AppTheme theme = themes.theme();
        List<OpenDocument> docs = documents.documents();
        for (int i = 0; i < docs.size(); i++) {
            final int index = i;
            OpenDocument doc = docs.get(i);
            boolean active = i == documents.activeIndex();
            LinearLayout chip = new LinearLayout(this);
            chip.setOrientation(LinearLayout.HORIZONTAL);
            chip.setGravity(Gravity.CENTER_VERTICAL);
            chip.setPadding(dp(10), dp(6), dp(4), dp(6));
            chip.setBackground(themes.roundedBackground(
                    active ? theme.tabActive : theme.tabInactive,
                    active ? theme.accent : theme.border, 10f));
            TextView label = new TextView(this);
            label.setText((doc.dirty ? "● " : "") + documents.displayTitle(i));
            label.setTextSize(13);
            label.setSingleLine(true);
            label.setTextColor(active ? theme.text : theme.muted);
            chip.addView(label);
            TextView close = new TextView(this);
            close.setText("✕");
            close.setTextSize(12);
            close.setTextColor(theme.muted);
            close.setPadding(dp(8), dp(2), dp(6), dp(2));
            close.setClickable(true);
            close.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { closeTab(index); }
            });
            chip.addView(close);
            chip.setClickable(true);
            chip.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { selectTab(index); }
            });
            chip.setOnLongClickListener(new View.OnLongClickListener() {
                public boolean onLongClick(View v) {
                    selectTab(index);
                    renameDialog();
                    return true;
                }
            });
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            params.rightMargin = dp(6);
            tabBar.addView(chip, params);
        }
        OpenDocument active = documents.active();
        titleView.setText(active == null ? "TextEditor"
                : documents.displayTitle(documents.activeIndex())
                + (active.dirty ? " ●" : ""));
    }

    private void updateStatus() {
        OpenDocument doc = documents.active();
        if (doc == null) {
            statusView.setText("");
            return;
        }
        statusView.setText("Ln " + editor.getCursorLine()
                + ", Col " + editor.getCursorColumn()
                + "  ·  " + doc.kind.label()
                + "  ·  " + doc.encodingLabel()
                + "  ·  " + doc.lineEndingLabel()
                + "  ·  " + (doc.dirty ? "Unsaved" : "Saved")
                + "  ·  " + editor.countWords() + " words"
                + (editor.getSelectedCharCount() > 0
                ? "  ·  " + editor.getSelectedCharCount() + " selected" : ""));
    }

    private void selectTab(int index) {
        if (index == documents.activeIndex()) return;
        syncEditor();
        documents.setActiveIndex(index);
        showActiveDocument();
    }

    private void showActiveDocument() {
        OpenDocument doc = documents.active();
        if (doc == null) {
            newDocument();
            doc = documents.active();
        }
        loadingEditor = true;
        editor.loadText(doc.text, doc.cursor);
        if (doc.selectionStart != doc.selectionEnd) {
            editor.setSelection(clamp(doc.selectionStart, doc.text.length()),
                    clamp(doc.selectionEnd, doc.text.length()));
        }
        editor.scrollTo(doc.scrollX, doc.scrollY);
        loadingEditor = false;
        themes.applyEditor(editor);
        rebuildTabs();
        updateStatus();
        scheduleHighlight();
        if (searchPanel.isShowing()) runSearch(false);
        if (previewVisible) {
            if (doc.kind.supportsPreview()) {
                showPreview();
            } else {
                hidePreview();
            }
        }
    }

    private void syncEditor() {
        OpenDocument doc = documents.active();
        if (doc == null || loadingEditor) return;
        doc.setText(editor.getDocumentText());
        doc.cursor = Math.max(0, editor.getSelectionEnd());
        doc.selectionStart = Math.max(0, editor.getSelectionStart());
        doc.selectionEnd = Math.max(0, editor.getSelectionEnd());
        doc.scrollX = editor.getScrollX();
        doc.scrollY = editor.getScrollY();
    }

    private void afterEdit() {
        syncEditor();
        rebuildTabs();
        updateStatus();
        scheduleHighlight();
        if (searchPanel.isShowing()) runSearch(false);
        if (previewVisible) schedulePreviewReload();
    }

    private void scheduleHighlight() {
        if (highlightTask != null) handler.removeCallbacks(highlightTask);
        highlightTask = new Runnable() {
            public void run() { applyHighlight(); }
        };
        handler.postDelayed(highlightTask, 250);
    }

    private void applyHighlight() {
        OpenDocument doc = documents.active();
        if (doc == null || editor.getText() == null) return;
        SyntaxHighlighter.apply(editor.getText(), doc.kind, themes.syntaxTheme());
        if (searchPanel.isShowing() && !matches.isEmpty()) {
            SearchHighlighter.apply(editor.getText(), matches, currentMatch,
                    themes.theme().searchHighlight, themes.theme().accent);
        }
    }

    private OpenDocument newDocument() {
        AppSettings settings = store.settings();
        OpenDocument doc = documents.newDocument(
                DocKind.fromId(settings.defaultKindId));
        doc.charsetName = settings.defaultCharset;
        doc.lineEnding = TextCodec.LineEnding.fromName(settings.defaultLineEnding);
        doc.hadBom = settings.defaultBom;
        return doc;
    }

    private void closeTab(int index) {
        if (index < 0 || index >= documents.documents().size()) return;
        syncEditor();
        OpenDocument doc = documents.documents().get(index);
        if (doc.dirty && store.settings().confirmCloseDirty
                && !documents.canCloseWithoutPrompt(index)) {
            new AlertDialog.Builder(this)
                    .setTitle("Close " + doc.title + "?")
                    .setMessage("This tab has unsaved changes.")
                    .setNegativeButton("Cancel", null)
                    .setNeutralButton("Discard", new DialogInterface.OnClickListener() {
                        public void onClick(DialogInterface d, int w) {
                            doCloseTab(index);
                        }
                    })
                    .setPositiveButton("Save", new DialogInterface.OnClickListener() {
                        public void onClick(DialogInterface d, int w) {
                            documents.setActiveIndex(index);
                            showActiveDocument();
                            save(false);
                        }
                    })
                    .show();
            return;
        }
        doCloseTab(index);
    }

    private void doCloseTab(int index) {
        documents.close(index);
        if (documents.documents().isEmpty()) newDocument();
        showActiveDocument();
        saveSessionQuietly();
    }

    private void openPicker() {
        startActivityForResult(FileGateway.openDocumentIntent(), REQ_OPEN);
    }

    private void saveAsPicker() {
        OpenDocument doc = documents.active();
        if (doc == null) return;
        syncEditor();
        startActivityForResult(
                FileGateway.createDocumentIntent(doc.title, doc.kind), REQ_SAVE_AS);
    }

    private void previewFolderPicker() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                | Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        startActivityForResult(intent, REQ_TREE);
    }

    private void exportSettings() {
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("application/json");
        intent.putExtra(Intent.EXTRA_TITLE, "texteditor-settings.json");
        startActivityForResult(intent, REQ_EXPORT);
    }

    private void importSettings() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");
        startActivityForResult(intent, REQ_IMPORT);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (resultCode != RESULT_OK || data == null) return;
        int flags = data.getFlags();
        if (requestCode == REQ_OPEN) {
            ClipData clip = data.getClipData();
            if (clip != null && clip.getItemCount() > 0) {
                for (int i = 0; i < clip.getItemCount(); i++) {
                    openUri(clip.getItemAt(i).getUri(), flags);
                }
            } else if (data.getData() != null) {
                openUri(data.getData(), flags);
            }
        } else if (requestCode == REQ_SAVE_AS && data.getData() != null) {
            final Uri uri = data.getData();
            documents.gateway().takePersistablePermission(uri, flags);
            syncEditor();
            executor.execute(new Runnable() {
                public void run() {
                    final FileGateway.SaveResult result = documents.saveAsUri(
                            documents.activeIndex(), uri);
                    handler.post(new Runnable() {
                        public void run() { afterSave(result); }
                    });
                }
            });
        } else if (requestCode == REQ_TREE && data.getData() != null) {
            Uri uri = data.getData();
            documents.gateway().takePersistablePermission(uri, flags);
            OpenDocument doc = documents.active();
            if (doc != null) {
                store.putPreviewTreeUri(doc.locationKey(), uri.toString());
                store.flush();
            }
            preview.setAssetTreeUri(uri.toString());
            if (previewVisible) restartPreview();
            toast("Preview folder set");
        } else if (requestCode == REQ_EXPORT && data.getData() != null) {
            writeSettingsExport(data.getData());
        } else if (requestCode == REQ_IMPORT && data.getData() != null) {
            readSettingsImport(data.getData());
        }
    }

    private void openUri(final Uri uri, final int flags) {
        if (uri == null) return;
        documents.gateway().takePersistablePermission(uri, flags);
        syncEditor();
        executor.execute(new Runnable() {
            public void run() {
                try {
                    documents.openUri(uri);
                    handler.post(new Runnable() {
                        public void run() {
                            showActiveDocument();
                            saveSessionQuietly();
                        }
                    });
                } catch (final IOException e) {
                    handler.post(new Runnable() {
                        public void run() { toast("Cannot open: " + e.getMessage()); }
                    });
                }
            }
        });
    }

    private void openPath(final File file) {
        syncEditor();
        executor.execute(new Runnable() {
            public void run() {
                try {
                    documents.openPath(file);
                    handler.post(new Runnable() {
                        public void run() {
                            showActiveDocument();
                            saveSessionQuietly();
                        }
                    });
                } catch (final IOException e) {
                    handler.post(new Runnable() {
                        public void run() { toast("Cannot open: " + e.getMessage()); }
                    });
                }
            }
        });
    }

    private void save(final boolean force) {
        syncEditor();
        executor.execute(new Runnable() {
            public void run() {
                final FileGateway.SaveResult result = documents.saveActive(force);
                handler.post(new Runnable() {
                    public void run() { afterSave(result); }
                });
            }
        });
    }

    private void afterSave(FileGateway.SaveResult result) {
        if (result.isSuccess()) {
            rebuildTabs();
            updateStatus();
            saveSessionQuietly();
            toast("Saved");
        } else if (result.status == FileGateway.SaveResult.Status.NEED_SAVE_AS) {
            saveAsPicker();
        } else if (result.status
                == FileGateway.SaveResult.Status.EXTERNAL_CHANGED) {
            new AlertDialog.Builder(this)
                    .setTitle("File changed on disk")
                    .setMessage("Overwrite it with your version, or reload theirs?")
                    .setNegativeButton("Cancel", null)
                    .setNeutralButton("Reload", new DialogInterface.OnClickListener() {
                        public void onClick(DialogInterface d, int w) { reloadActive(); }
                    })
                    .setPositiveButton("Overwrite", new DialogInterface.OnClickListener() {
                        public void onClick(DialogInterface d, int w) { save(true); }
                    })
                    .show();
        } else {
            toast("Save failed: " + result.message);
        }
    }

    private void reloadActive() {
        executor.execute(new Runnable() {
            public void run() {
                try {
                    documents.reload(documents.activeIndex());
                    handler.post(new Runnable() {
                        public void run() {
                            showActiveDocument();
                            toast("Reloaded");
                        }
                    });
                } catch (final IOException e) {
                    handler.post(new Runnable() {
                        public void run() { toast("Reload failed: " + e.getMessage()); }
                    });
                }
            }
        });
    }

    private void checkExternal() {
        final OpenDocument doc = documents.active();
        if (doc == null || !doc.isFileBacked() || doc.dirty) return;
        executor.execute(new Runnable() {
            public void run() {
                final FileGateway.ExternalState state =
                        documents.checkExternal(documents.activeIndex());
                if (state == FileGateway.ExternalState.CHANGED) {
                    handler.post(new Runnable() {
                        public void run() {
                            new AlertDialog.Builder(MainActivity.this)
                                    .setTitle(doc.title + " changed on disk")
                                    .setMessage("Reload the new version?")
                                    .setNegativeButton("Keep mine", null)
                                    .setPositiveButton("Reload",
                                            new DialogInterface.OnClickListener() {
                                                public void onClick(
                                                        DialogInterface d, int w) {
                                                    reloadActive();
                                                }
                                            })
                                    .show();
                        }
                    });
                }
            }
        });
    }

    private void handleIntent(Intent intent) {
        if (intent == null) return;
        String action = intent.getAction();
        if (Intent.ACTION_VIEW.equals(action) && intent.getData() != null) {
            openUri(intent.getData(), intent.getFlags());
        } else if (Intent.ACTION_SEND.equals(action)) {
            Uri stream = intent.getParcelableExtra(Intent.EXTRA_STREAM);
            String text = intent.getStringExtra(Intent.EXTRA_TEXT);
            if (stream != null) {
                openUri(stream, intent.getFlags());
            } else if (text != null) {
                OpenDocument doc = newDocument();
                doc.setText(text);
                String subject = intent.getStringExtra(Intent.EXTRA_SUBJECT);
                if (subject != null && !subject.trim().isEmpty()) {
                    doc.renameTo(subject.trim() + ".txt");
                }
            }
        }
    }

    private void togglePreview() {
        if (previewVisible) {
            hidePreview();
        } else {
            showPreview();
        }
    }

    private void showPreview() {
        syncEditor();
        OpenDocument doc = documents.active();
        if (doc == null) return;
        if (!doc.kind.supportsPreview()) {
            toast(doc.kind.label() + " has no preview");
            return;
        }
        previewVisible = true;
        editor.setVisibility(View.GONE);
        previewBox.setVisibility(View.VISIBLE);
        String grant = store.previewTreeUriFor(doc.locationKey());
        if (!grant.isEmpty()) preview.setAssetTreeUri(grant);
        preview.show(doc, themes.previewTheme());
        debugView.setText(preview.debugText());
    }

    private void hidePreview() {
        previewVisible = false;
        preview.saveScroll();
        previewBox.setVisibility(View.GONE);
        editor.setVisibility(View.VISIBLE);
        editor.requestFocus();
    }

    private void restartPreview() {
        syncEditor();
        OpenDocument doc = documents.active();
        if (doc == null) return;
        preview.restart(doc, themes.previewTheme());
        debugView.setText(preview.debugText());
        toast("Preview restarted");
    }

    private void schedulePreviewReload() {
        if (previewTask != null) handler.removeCallbacks(previewTask);
        previewTask = new Runnable() {
            public void run() {
                OpenDocument doc = documents.active();
                if (previewVisible && doc != null
                        && doc.kind.supportsPreview()) {
                    syncEditor();
                    preview.reload(doc, themes.previewTheme());
                    debugView.setText(preview.debugText());
                }
            }
        };
        handler.postDelayed(previewTask, 700);
    }

    private void toggleDebug() {
        boolean enabled = !preview.isDebugEnabled();
        preview.setDebugEnabled(enabled);
        debugScroller.setVisibility(enabled ? View.VISIBLE : View.GONE);
        debugView.setText(preview.debugText());
        updateDebugButton();
    }

    private void updateDebugButton() {
        if (debugButton == null) return;
        boolean enabled = preview != null && preview.isDebugEnabled();
        debugButton.setBackground(themes.roundedBackground(
                enabled ? themes.theme().accent : themes.theme().surfaceVariant,
                themes.theme().border, 9f));
        debugButton.setTextColor(enabled
                ? themes.theme().onAccent : themes.theme().text);
    }

    private void openSearch() {
        String selected = "";
        int start = editor.getSelectionStart();
        int end = editor.getSelectionEnd();
        if (start >= 0 && end > start && end <= editor.length()) {
            selected = editor.getText().subSequence(start, end).toString();
            if (selected.contains("\n")) selected = "";
        }
        hidePreviewIfVisible();
        searchPanel.show(selected);
    }

    private void hidePreviewIfVisible() {
        if (previewVisible) hidePreview();
    }

    private void closeSearch() {
        if (!searchPanel.query().trim().isEmpty()) {
            store.addSearchHistory(searchPanel.query());
        }
        searchPanel.hide();
        matches.clear();
        currentMatch = -1;
        if (editor.getText() != null) SearchHighlighter.clear(editor.getText());
        editor.requestFocus();
    }

    private void runSearch(boolean jump) {
        if (!searchPanel.isShowing()) return;
        SearchEngine.Result result = SearchEngine.findAll(
                editor.getDocumentText(), searchPanel.options());
        matches = result.matches;
        if (result.hasError()) {
            currentMatch = -1;
            searchPanel.setCount(-1, 0, result.error);
        } else {
            currentMatch = SearchEngine.indexForOffset(
                    matches, Math.max(0, editor.getSelectionStart()));
            searchPanel.setCount(currentMatch, matches.size(), "");
            if (jump && currentMatch >= 0) selectMatch(currentMatch);
        }
        applyHighlight();
    }

    private void stepMatch(int direction) {
        if (matches.isEmpty()) {
            runSearch(true);
            return;
        }
        currentMatch = (currentMatch + direction + matches.size()) % matches.size();
        selectMatch(currentMatch);
        searchPanel.setCount(currentMatch, matches.size(), "");
        applyHighlight();
    }

    private void selectMatch(int index) {
        if (index < 0 || index >= matches.size()) return;
        SearchEngine.Match match = matches.get(index);
        editor.requestFocus();
        editor.setSelection(match.start, match.end);
        editor.ensureCursorVisible();
        updateStatus();
    }

    private void replaceCurrent() {
        if (currentMatch < 0 || currentMatch >= matches.size()) {
            runSearch(true);
            return;
        }
        SearchEngine.ReplaceResult result = SearchEngine.replaceOne(
                editor.getDocumentText(), searchPanel.options(),
                matches.get(currentMatch), searchPanel.replacement());
        if (result.hasError()) {
            toast(result.error);
            return;
        }
        int cursor = matches.get(currentMatch).start
                + searchPanel.replacement().length();
        replaceEditorText(result.text, cursor);
        runSearch(false);
    }

    private void replaceAll() {
        SearchEngine.ReplaceResult result = SearchEngine.replaceAll(
                editor.getDocumentText(), searchPanel.options(),
                searchPanel.replacement());
        if (result.hasError()) {
            toast(result.error);
            return;
        }
        replaceEditorText(result.text, Math.max(0, editor.getSelectionStart()));
        toast(result.count + " replaced");
        runSearch(false);
    }

    private void replaceEditorText(String text, int cursor) {
        loadingEditor = true;
        editor.loadText(text, clamp(cursor, text.length()));
        loadingEditor = false;
        afterEdit();
    }

    private void toggleLeftPanel() {
        boolean show = leftPanel.getVisibility() != View.VISIBLE;
        closePanels();
        if (show) {
            rebuildLeft();
            leftPanel.setVisibility(View.VISIBLE);
            scrim.setVisibility(View.VISIBLE);
        }
    }

    private void toggleRightPanel() {
        boolean show = rightPanel.getVisibility() != View.VISIBLE;
        closePanels();
        if (show) {
            syncEditor();
            rightPanel.rebuildRight(documents.active());
            rightPanel.setVisibility(View.VISIBLE);
            scrim.setVisibility(View.VISIBLE);
        }
    }

    private void rebuildLeft() {
        syncEditor();
        OpenDocument doc = documents.active();
        List<OutlineParser.Item> outline = doc == null
                ? new ArrayList<OutlineParser.Item>()
                : OutlineParser.parse(doc.text, doc.kind);
        leftPanel.rebuildLeft(documents.recents(), outline);
    }

    private void closePanels() {
        leftPanel.setVisibility(View.GONE);
        rightPanel.setVisibility(View.GONE);
        scrim.setVisibility(View.GONE);
    }

    private void showMoreMenu() {
        final String[] items = {
                "New file", "Open file", "Save", "Save as", "Rename",
                "Go to line", "Indent selection", "Outdent selection",
                "Format", "Validate syntax", "Sort lines", "File info",
                "Share", "Settings"
        };
        new AlertDialog.Builder(this)
                .setItems(items, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) {
                        switch (which) {
                            case 0: newDocument(); showActiveDocument(); break;
                            case 1: openPicker(); break;
                            case 2: save(false); break;
                            case 3: saveAsPicker(); break;
                            case 4: renameDialog(); break;
                            case 5: goToLineDialog(); break;
                            case 6: editor.indentSelection(); afterEdit(); break;
                            case 7: editor.outdentSelection(); afterEdit(); break;
                            case 8: formatDocument(); break;
                            case 9: validateDocument(); break;
                            case 10: sortDialog(); break;
                            case 11: showInfo(); break;
                            case 12: shareDocument(); break;
                            case 13:
                                settingsPanel.rebuild();
                                settingsPanel.setVisibility(View.VISIBLE);
                                break;
                            default: break;
                        }
                    }
                })
                .show();
    }

    private void renameDialog() {
        final OpenDocument doc = documents.active();
        if (doc == null) return;
        final EditText input = dialogInput(doc.title);
        new AlertDialog.Builder(this)
                .setTitle("Rename")
                .setView(input)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Rename", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        final String name = input.getText().toString().trim();
                        if (name.isEmpty()) return;
                        executor.execute(new Runnable() {
                            public void run() {
                                try {
                                    documents.rename(documents.activeIndex(), name);
                                    handler.post(new Runnable() {
                                        public void run() {
                                            rebuildTabs();
                                            scheduleHighlight();
                                            saveSessionQuietly();
                                        }
                                    });
                                } catch (final IOException e) {
                                    handler.post(new Runnable() {
                                        public void run() {
                                            toast("Rename failed: " + e.getMessage());
                                        }
                                    });
                                }
                            }
                        });
                    }
                })
                .show();
    }

    private void goToLineDialog() {
        final EditText input = dialogInput("");
        input.setHint("Line or line:column");
        input.setInputType(InputType.TYPE_CLASS_TEXT);
        new AlertDialog.Builder(this)
                .setTitle("Go to line")
                .setView(input)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Go", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        int[] parsed = TextNavigation.parseLineInput(
                                input.getText().toString());
                        if (parsed == null || parsed.length == 0) {
                            toast("Enter a line number");
                            return;
                        }
                        int column = parsed.length > 1 ? parsed[1] : 1;
                        int offset = TextNavigation.offsetForLineColumn(
                                editor.getDocumentText(), parsed[0], column);
                        jumpTo(offset);
                    }
                })
                .show();
    }

    private void jumpTo(int offset) {
        int safe = clamp(offset, editor.length());
        editor.requestFocus();
        editor.setSelection(safe);
        editor.ensureCursorVisible();
        updateStatus();
    }

    private void formatDocument() {
        syncEditor();
        final OpenDocument doc = documents.active();
        if (doc == null) return;
        if (!doc.kind.supportsFormat()) {
            toast(doc.kind.label() + " cannot be formatted");
            return;
        }
        executor.execute(new Runnable() {
            public void run() {
                final DocumentFormatter.Result result = DocumentFormatter.format(
                        doc.text, doc.kind, store.settings().editor.tabWidth,
                        store.settings().editor.useTabs);
                handler.post(new Runnable() {
                    public void run() {
                        if (result.hasError()) {
                            toast("Format failed: " + result.error);
                        } else if (!result.text.equals(doc.text)) {
                            replaceEditorText(result.text,
                                    Math.max(0, editor.getSelectionStart()));
                            toast("Formatted");
                        } else {
                            toast("Already formatted");
                        }
                    }
                });
            }
        });
    }

    private void validateDocument() {
        syncEditor();
        OpenDocument doc = documents.active();
        if (doc == null) return;
        DocumentValidator.Result result =
                DocumentValidator.validate(doc.text, doc.kind);
        if (result.issues.isEmpty()) {
            toast("No issues found");
            return;
        }
        final List<DocumentValidator.Issue> issues = result.issues;
        String[] labels = new String[issues.size()];
        for (int i = 0; i < issues.size(); i++) {
            DocumentValidator.Issue issue = issues.get(i);
            labels[i] = issue.severity.name() + " · line " + issue.line
                    + ": " + issue.message;
        }
        new AlertDialog.Builder(this)
                .setTitle(result.errorCount() + " errors, "
                        + result.warningCount() + " warnings")
                .setItems(labels, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) {
                        hidePreviewIfVisible();
                        jumpTo(issues.get(which).offset);
                    }
                })
                .setNegativeButton("Close", null)
                .show();
    }

    private void sortDialog() {
        final String[] items = {
                "A to Z", "Z to A", "Numeric", "Remove duplicates"
        };
        new AlertDialog.Builder(this)
                .setTitle("Sort lines")
                .setItems(items, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) {
                        DocumentSorter.Options options;
                        switch (which) {
                            case 1:
                                options = new DocumentSorter.Options(
                                        true, false, false, false, true);
                                break;
                            case 2:
                                options = new DocumentSorter.Options(
                                        false, false, true, false, true);
                                break;
                            case 3:
                                options = new DocumentSorter.Options(
                                        false, false, false, true, true);
                                break;
                            default:
                                options = DocumentSorter.Options.defaults();
                                break;
                        }
                        String sorted = DocumentSorter.sortLines(
                                editor.getDocumentText(), options);
                        replaceEditorText(sorted,
                                Math.max(0, editor.getSelectionStart()));
                        toast("Lines sorted");
                    }
                })
                .show();
    }

    private void showInfo() {
        syncEditor();
        OpenDocument doc = documents.active();
        if (doc == null) return;
        FileInfo info = FileInfo.of(doc.title, doc.kind, doc.text);
        StringBuilder message = new StringBuilder();
        for (FileInfo.Entry entry : info.entries()) {
            message.append(entry.label).append(": ")
                    .append(entry.value).append('\n');
        }
        message.append("Location: ").append(doc.isFileBacked()
                ? (doc.isUriBacked() ? doc.uri : doc.path) : "Not saved yet");
        new AlertDialog.Builder(this)
                .setTitle(doc.title)
                .setMessage(message.toString())
                .setPositiveButton("Close", null)
                .show();
    }

    private void encodingDialog() {
        final String[] charsets = {
                "UTF-8", "UTF-16LE", "UTF-16BE", "ISO-8859-1", "windows-1252"
        };
        final OpenDocument doc = documents.active();
        if (doc == null) return;
        int checked = 0;
        for (int i = 0; i < charsets.length; i++) {
            if (charsets[i].equalsIgnoreCase(doc.charsetName)) checked = i;
        }
        new AlertDialog.Builder(this)
                .setTitle("Encoding for next save")
                .setSingleChoiceItems(charsets, checked,
                        new DialogInterface.OnClickListener() {
                            public void onClick(DialogInterface d, int which) {
                                doc.charsetName = charsets[which];
                                doc.dirty = true;
                                rebuildTabs();
                                updateStatus();
                                d.dismiss();
                            }
                        })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void lineEndingDialog() {
        final TextCodec.LineEnding[] endings = TextCodec.LineEnding.values();
        final OpenDocument doc = documents.active();
        if (doc == null) return;
        String[] labels = new String[endings.length];
        int checked = 0;
        for (int i = 0; i < endings.length; i++) {
            labels[i] = endings[i].label();
            if (endings[i] == doc.lineEnding) checked = i;
        }
        new AlertDialog.Builder(this)
                .setTitle("Line ending for next save")
                .setSingleChoiceItems(labels, checked,
                        new DialogInterface.OnClickListener() {
                            public void onClick(DialogInterface d, int which) {
                                doc.lineEnding = endings[which];
                                doc.dirty = true;
                                rebuildTabs();
                                updateStatus();
                                d.dismiss();
                            }
                        })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void shareDocument() {
        syncEditor();
        OpenDocument doc = documents.active();
        if (doc == null) return;
        Intent intent = new Intent(Intent.ACTION_SEND);
        intent.setType(doc.kind.mime());
        intent.putExtra(Intent.EXTRA_SUBJECT, doc.title);
        intent.putExtra(Intent.EXTRA_TEXT, doc.text);
        startActivity(Intent.createChooser(intent, "Share " + doc.title));
    }

    private void writeSettingsExport(final Uri uri) {
        executor.execute(new Runnable() {
            public void run() {
                try {
                    java.io.OutputStream out =
                            getContentResolver().openOutputStream(uri, "wt");
                    if (out == null) throw new IOException("No output stream");
                    out.write(store.exportJson().getBytes("UTF-8"));
                    out.close();
                    handler.post(new Runnable() {
                        public void run() { toast("Settings exported"); }
                    });
                } catch (final Exception e) {
                    handler.post(new Runnable() {
                        public void run() {
                            toast("Export failed: " + e.getMessage());
                        }
                    });
                }
            }
        });
    }

    private void readSettingsImport(final Uri uri) {
        executor.execute(new Runnable() {
            public void run() {
                try {
                    byte[] data = documents.gateway().readUri(uri);
                    store.importJson(new String(data, "UTF-8"));
                    handler.post(new Runnable() {
                        public void run() {
                            themes.settingsChanged();
                            settingsPanel.rebuild();
                            toast("Settings imported");
                        }
                    });
                } catch (final Exception e) {
                    handler.post(new Runnable() {
                        public void run() {
                            toast("Import failed: " + e.getMessage());
                        }
                    });
                }
            }
        });
    }

    private void scheduleAutosave() {
        if (autosaveTask != null) handler.removeCallbacks(autosaveTask);
        autosaveTask = new Runnable() {
            public void run() {
                if (store.settings().autosaveSession) {
                    syncEditor();
                    saveSessionQuietly();
                }
                scheduleAutosave();
            }
        };
        long delay = Math.max(5, store.settings().autosaveIntervalSeconds) * 1000L;
        handler.postDelayed(autosaveTask, delay);
    }

    private void saveSessionQuietly() {
        executor.execute(new Runnable() {
            public void run() {
                try {
                    documents.saveSession();
                } catch (IOException ignored) {
                }
            }
        });
    }

    private EditText dialogInput(String value) {
        EditText input = new EditText(this);
        input.setText(value);
        input.setSingleLine(true);
        input.setSelection(input.length());
        input.setPadding(dp(16), dp(12), dp(16), dp(12));
        return input;
    }

    private TextView iconButton(String label, final Runnable action) {
        TextView button = new TextView(this);
        button.setText(label);
        button.setTextSize(17);
        button.setGravity(Gravity.CENTER);
        button.setPadding(dp(9), dp(8), dp(9), dp(8));
        button.setClickable(true);
        button.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { action.run(); }
        });
        return button;
    }

    private TextView barButton(String label, final Runnable action) {
        TextView button = new TextView(this);
        button.setText(label);
        button.setTextSize(13);
        button.setGravity(Gravity.CENTER);
        button.setPadding(dp(10), dp(7), dp(10), dp(7));
        button.setClickable(true);
        button.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { action.run(); }
        });
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        params.rightMargin = dp(6);
        button.setLayoutParams(params);
        return button;
    }

    private FrameLayout.LayoutParams matchParent() {
        return new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT);
    }

    private int clamp(int value, int max) {
        return Math.max(0, Math.min(Math.max(0, max), value));
    }

    private int dp(float value) {
        return themes == null
                ? Math.round(value * getResources().getDisplayMetrics().density)
                : themes.dp(value);
    }

    private void toast(String message) {
        if (message != null && !message.isEmpty()) {
            Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
        }
    }
}
