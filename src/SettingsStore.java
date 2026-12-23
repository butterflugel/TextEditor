import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class SettingsStore {

    public static final int MAX_SEARCH_HISTORY = 20;
    public static final int MAX_PREVIEW_GRANTS = 50;
    private static final int VERSION = 1;
    private static final long SAVE_DELAY_MS = 400;

    private final File file;
    private final File backupFile;
    private final AppSettings settings = new AppSettings();
    private final Map<String, String> previewTreeUris =
            new LinkedHashMap<String, String>();
    private final List<String> searchHistory = new ArrayList<String>();
    private String lastLoadError = "";
    private Handler handler;
    private Runnable pendingSave;

    public SettingsStore(Context context) {
        this(new File(context.getFilesDir(), "settings.json"));
    }

    public SettingsStore(File file) {
        this.file = file;
        File parent = file.getAbsoluteFile().getParentFile();
        this.backupFile = new File(parent, file.getName() + ".bak");
        load();
    }

    public AppSettings settings() {
        return settings;
    }

    public String lastLoadError() {
        return lastLoadError;
    }

    public File file() {
        return file;
    }

    public synchronized AppSettings load() {
        lastLoadError = "";
        if (loadFrom(file)) {
            return settings;
        }
        if (loadFrom(backupFile)) {
            lastLoadError = "Settings were restored from backup";
            return settings;
        }
        settings.copyFrom(new AppSettings());
        previewTreeUris.clear();
        searchHistory.clear();
        if (file.isFile() || backupFile.isFile()) {
            lastLoadError = "Settings could not be read, defaults restored";
        }
        return settings;
    }

    public synchronized void save() throws IOException {
        settings.normalize();
        AtomicIo.writeAtomically(file,
                rootJson().toString().getBytes("UTF-8"), true);
    }

    public void scheduleSave() {
        try {
            if (handler == null) {
                handler = new Handler(Looper.getMainLooper());
            }
            if (pendingSave != null) {
                handler.removeCallbacks(pendingSave);
            }
            pendingSave = new Runnable() {
                @Override
                public void run() {
                    pendingSave = null;
                    saveQuietly();
                }
            };
            handler.postDelayed(pendingSave, SAVE_DELAY_MS);
        } catch (RuntimeException e) {
            saveQuietly();
        }
    }

    public void flush() {
        if (handler != null && pendingSave != null) {
            handler.removeCallbacks(pendingSave);
            pendingSave = null;
        }
        saveQuietly();
    }

    public void saveQuietly() {
        try {
            save();
        } catch (IOException ignored) {
            // Settings stay in memory; the next change retries the write.
        }
    }

    public synchronized void update(AppSettings newSettings) {
        settings.copyFrom(newSettings);
        scheduleSave();
    }

    public synchronized void resetAll() {
        settings.copyFrom(new AppSettings());
        previewTreeUris.clear();
        searchHistory.clear();
        saveQuietly();
    }

    public synchronized String exportJson() {
        try {
            return rootJson().toString(2);
        } catch (JSONException e) {
            return rootJson().toString();
        }
    }

    public synchronized void importJson(String json) throws IOException {
        if (json == null || json.trim().isEmpty()) {
            throw new IOException("Nothing to import");
        }
        try {
            JSONObject root = new JSONObject(json);
            applyRoot(root);
            save();
        } catch (JSONException e) {
            throw new IOException("That file is not valid settings JSON", e);
        }
    }

    // Preview folder grants, keyed by document location.

    public synchronized String previewTreeUriFor(String documentLocation) {
        if (documentLocation == null) {
            return "";
        }
        String uri = previewTreeUris.get(documentLocation);
        return uri == null ? "" : uri;
    }

    public synchronized void putPreviewTreeUri(String documentLocation, String treeUri) {
        if (documentLocation == null || documentLocation.trim().isEmpty()
                || treeUri == null || treeUri.trim().isEmpty()) {
            return;
        }
        previewTreeUris.remove(documentLocation);
        previewTreeUris.put(documentLocation, treeUri.trim());
        while (previewTreeUris.size() > MAX_PREVIEW_GRANTS) {
            Iterator<String> keys = previewTreeUris.keySet().iterator();
            if (keys.hasNext()) {
                keys.next();
                keys.remove();
            } else {
                break;
            }
        }
        scheduleSave();
    }

    public synchronized void removePreviewTreeUri(String documentLocation) {
        if (documentLocation != null
                && previewTreeUris.remove(documentLocation) != null) {
            scheduleSave();
        }
    }

    // Search history.

    public synchronized List<String> searchHistory() {
        return new ArrayList<String>(searchHistory);
    }

    public synchronized void addSearchHistory(String query) {
        if (query == null || query.trim().isEmpty()) {
            return;
        }
        String clean = query.trim();
        searchHistory.remove(clean);
        searchHistory.add(0, clean);
        while (searchHistory.size() > MAX_SEARCH_HISTORY) {
            searchHistory.remove(searchHistory.size() - 1);
        }
        scheduleSave();
    }

    public synchronized void clearSearchHistory() {
        if (!searchHistory.isEmpty()) {
            searchHistory.clear();
            scheduleSave();
        }
    }

    private boolean loadFrom(File source) {
        if (source == null || !source.isFile()) {
            return false;
        }
        try {
            String json = new String(AtomicIo.readAll(source), "UTF-8");
            applyRoot(new JSONObject(json));
            return true;
        } catch (IOException e) {
            return false;
        } catch (JSONException e) {
            return false;
        }
    }

    private JSONObject rootJson() {
        JSONObject root = new JSONObject();
        try {
            root.put("version", VERSION);
            root.put("savedAt", System.currentTimeMillis());
            root.put("settings", settingsToJson(settings));
            JSONObject grants = new JSONObject();
            for (Map.Entry<String, String> entry : previewTreeUris.entrySet()) {
                grants.put(entry.getKey(), entry.getValue());
            }
            root.put("previewTreeUris", grants);
            JSONArray history = new JSONArray();
            for (String query : searchHistory) {
                history.put(query);
            }
            root.put("searchHistory", history);
        } catch (JSONException ignored) {
            // Plain values only; this cannot fail in practice.
        }
        return root;
    }

    private void applyRoot(JSONObject root) {
        JSONObject settingsJson = root.optJSONObject("settings");
        if (settingsJson == null) {
            // Accept a bare settings object as an import too.
            settingsJson = root;
        }
        settingsFromJson(settingsJson, settings);
        settings.normalize();

        previewTreeUris.clear();
        JSONObject grants = root.optJSONObject("previewTreeUris");
        if (grants != null) {
            Iterator<String> keys = grants.keys();
            while (keys.hasNext() && previewTreeUris.size() < MAX_PREVIEW_GRANTS) {
                String key = keys.next();
                String value = grants.optString(key, "");
                if (!key.trim().isEmpty() && !value.trim().isEmpty()) {
                    previewTreeUris.put(key, value);
                }
            }
        }

        searchHistory.clear();
        JSONArray history = root.optJSONArray("searchHistory");
        if (history != null) {
            for (int i = 0; i < history.length()
                    && searchHistory.size() < MAX_SEARCH_HISTORY; i++) {
                String value = history.optString(i, "");
                if (!value.trim().isEmpty() && !searchHistory.contains(value)) {
                    searchHistory.add(value);
                }
            }
        }
    }

    private static JSONObject settingsToJson(AppSettings settings) throws JSONException {
        JSONObject item = new JSONObject();
        item.put("themeId", settings.themeId);
        item.put("followSystemTheme", settings.followSystemTheme);
        item.put("lightThemeId", settings.lightThemeId);
        item.put("darkThemeId", settings.darkThemeId);
        item.put("fontFamily", settings.fontFamily.id);
        item.put("lineHeightMultiplier", settings.lineHeightMultiplier);

        JSONObject editor = new JSONObject();
        editor.put("showLineNumbers", settings.editor.showLineNumbers);
        editor.put("highlightCurrentLine", settings.editor.highlightCurrentLine);
        editor.put("autoIndent", settings.editor.autoIndent);
        editor.put("autoClosePairs", settings.editor.autoClosePairs);
        editor.put("autoCloseAngleBrackets", settings.editor.autoCloseAngleBrackets);
        editor.put("indentAfterColon", settings.editor.indentAfterColon);
        editor.put("useTabs", settings.editor.useTabs);
        editor.put("wrapText", settings.editor.wrapText);
        editor.put("tabWidth", settings.editor.tabWidth);
        editor.put("fontSizeSp", settings.editor.fontSizeSp);
        item.put("editor", editor);

        item.put("restoreSession", settings.restoreSession);
        item.put("confirmCloseDirty", settings.confirmCloseDirty);
        item.put("autosaveSession", settings.autosaveSession);
        item.put("autosaveIntervalSeconds", settings.autosaveIntervalSeconds);
        item.put("defaultKindId", settings.defaultKindId);
        item.put("defaultCharset", settings.defaultCharset);
        item.put("defaultLineEnding", settings.defaultLineEnding);
        item.put("defaultBom", settings.defaultBom);
        item.put("previewDebugDefault", settings.previewDebugDefault);
        item.put("previewFollowEditorTheme", settings.previewFollowEditorTheme);
        item.put("searchCaseSensitive", settings.searchCaseSensitive);
        item.put("searchWholeWord", settings.searchWholeWord);
        item.put("searchRegex", settings.searchRegex);
        item.put("keepScreenOn", settings.keepScreenOn);
        item.put("hapticFeedback", settings.hapticFeedback);
        item.put("animations", settings.animations);
        return item;
    }

    private static void settingsFromJson(JSONObject item, AppSettings settings) {
        AppSettings defaults = new AppSettings();
        settings.themeId = item.optString("themeId", defaults.themeId);
        settings.followSystemTheme = item.optBoolean("followSystemTheme",
                defaults.followSystemTheme);
        settings.lightThemeId = item.optString("lightThemeId", defaults.lightThemeId);
        settings.darkThemeId = item.optString("darkThemeId", defaults.darkThemeId);
        settings.fontFamily = AppSettings.FontFamily.fromId(
                item.optString("fontFamily", defaults.fontFamily.id));
        settings.lineHeightMultiplier = (float) item.optDouble(
                "lineHeightMultiplier", defaults.lineHeightMultiplier);

        JSONObject editor = item.optJSONObject("editor");
        if (editor != null) {
            settings.editor.showLineNumbers = editor.optBoolean("showLineNumbers",
                    defaults.editor.showLineNumbers);
            settings.editor.highlightCurrentLine = editor.optBoolean(
                    "highlightCurrentLine", defaults.editor.highlightCurrentLine);
            settings.editor.autoIndent = editor.optBoolean("autoIndent",
                    defaults.editor.autoIndent);
            settings.editor.autoClosePairs = editor.optBoolean("autoClosePairs",
                    defaults.editor.autoClosePairs);
            settings.editor.autoCloseAngleBrackets = editor.optBoolean(
                    "autoCloseAngleBrackets", defaults.editor.autoCloseAngleBrackets);
            settings.editor.indentAfterColon = editor.optBoolean("indentAfterColon",
                    defaults.editor.indentAfterColon);
            settings.editor.useTabs = editor.optBoolean("useTabs",
                    defaults.editor.useTabs);
            settings.editor.wrapText = editor.optBoolean("wrapText",
                    defaults.editor.wrapText);
            settings.editor.tabWidth = EditorSettings.clampTabWidth(
                    editor.optInt("tabWidth", defaults.editor.tabWidth));
            settings.editor.fontSizeSp = EditorSettings.clampFontSize(
                    (float) editor.optDouble("fontSizeSp", defaults.editor.fontSizeSp));
        }

        settings.restoreSession = item.optBoolean("restoreSession",
                defaults.restoreSession);
        settings.confirmCloseDirty = item.optBoolean("confirmCloseDirty",
                defaults.confirmCloseDirty);
        settings.autosaveSession = item.optBoolean("autosaveSession",
                defaults.autosaveSession);
        settings.autosaveIntervalSeconds = item.optInt("autosaveIntervalSeconds",
                defaults.autosaveIntervalSeconds);
        settings.defaultKindId = item.optString("defaultKindId", defaults.defaultKindId);
        settings.defaultCharset = item.optString("defaultCharset",
                defaults.defaultCharset);
        settings.defaultLineEnding = item.optString("defaultLineEnding",
                defaults.defaultLineEnding);
        settings.defaultBom = item.optBoolean("defaultBom", defaults.defaultBom);
        settings.previewDebugDefault = item.optBoolean("previewDebugDefault",
                defaults.previewDebugDefault);
        settings.previewFollowEditorTheme = item.optBoolean(
                "previewFollowEditorTheme", defaults.previewFollowEditorTheme);
        settings.searchCaseSensitive = item.optBoolean("searchCaseSensitive",
                defaults.searchCaseSensitive);
        settings.searchWholeWord = item.optBoolean("searchWholeWord",
                defaults.searchWholeWord);
        settings.searchRegex = item.optBoolean("searchRegex", defaults.searchRegex);
        settings.keepScreenOn = item.optBoolean("keepScreenOn", defaults.keepScreenOn);
        settings.hapticFeedback = item.optBoolean("hapticFeedback",
                defaults.hapticFeedback);
        settings.animations = item.optBoolean("animations", defaults.animations);
    }
}
