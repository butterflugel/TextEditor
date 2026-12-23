import 【entity-android¦canonical_name=android】.content.Context;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public final class SessionStore {

    public static final int MAX_RECENTS = 30;

    public static final class TabState {
        public String id = UUID.randomUUID().toString();
        public String uri = "";
        public String path = "";
        public String title = "untitled.txt";
        public String kindId = DocKind.TEXT.id();
        public String text = "";
        public String charsetName = "UTF-8";
        public String lineEnding = TextCodec.LineEnding.LF.name();
        public boolean hadBom = false;
        public boolean dirty = false;
        public boolean untitled = true;
        public int cursor = 0;
        public int selectionStart = 0;
        public int selectionEnd = 0;
        public int scrollX = 0;
        public int scrollY = 0;
        public long fileLength = 0;
        public long fileModified = 0;
        public String fileHash = "";

        public DocKind kind() {
            return DocKind.fromId(kindId);
        }
    }

    public static final class Session {
        public final List<TabState> tabs = new ArrayList<TabState>();
        public final List<String> recents = new ArrayList<String>();
        public int activeIndex = 0;
        public long savedAt = 0;
    }

    private final File file;
    private final File backupFile;

    public SessionStore(Context context) {
        this(new File(context.getFilesDir(), "session.json"));
    }

    public SessionStore(File file) {
        this.file = file;
        File parent = file.getAbsoluteFile().getParentFile();
        this.backupFile = new File(parent, file.getName() + ".bak");
    }

    public synchronized void save(Session session) throws IOException {
        if (session == null) {
            return;
        }
        try {
            JSONObject root = new JSONObject();
            root.put("version", 1);
            root.put("savedAt", System.currentTimeMillis());
            root.put("activeIndex", session.activeIndex);
            JSONArray tabs = new JSONArray();
            for (TabState tab : session.tabs) {
                tabs.put(tabToJson(tab));
            }
            root.put("tabs", tabs);
            JSONArray recents = new JSONArray();
            for (String recent : session.recents) {
                if (recent != null && !recent.trim().isEmpty()) {
                    recents.put(recent);
                }
            }
            root.put("recents", recents);
            AtomicIo.writeAtomically(file, root.toString().getBytes("UTF-8"), true);
        } catch (JSONException e) {
            throw new IOException("Cannot save session", e);
        }
    }

    public synchronized Session load() {
        Session session = loadFrom(file);
        if (session != null) {
            return session;
        }
        return loadFrom(backupFile);
    }

    public static void addRecent(List<String> recents, String value) {
        if (recents == null || value == null || value.trim().isEmpty()) {
            return;
        }
        String clean = value.trim();
        for (int i = recents.size() - 1; i >= 0; i--) {
            if (clean.equals(recents.get(i))) {
                recents.remove(i);
            }
        }
        recents.add(0, clean);
        while (recents.size() > MAX_RECENTS) {
            recents.remove(recents.size() - 1);
        }
    }

    private Session loadFrom(File source) {
        if (source == null || !source.isFile()) {
            return null;
        }
        try {
            String json = new String(AtomicIo.readAll(source), "UTF-8");
            JSONObject root = new JSONObject(json);
            Session session = new Session();
            session.savedAt = root.optLong("savedAt", 0);
            session.activeIndex = root.optInt("activeIndex", 0);
            JSONArray tabs = root.optJSONArray("tabs");
            if (tabs != null) {
                for (int i = 0; i < tabs.length(); i++) {
                    JSONObject item = tabs.optJSONObject(i);
                    if (item != null) {
                        session.tabs.add(tabFromJson(item));
                    }
                }
            }
            JSONArray recents = root.optJSONArray("recents");
            if (recents != null) {
                for (int i = 0; i < recents.length() && session.recents.size() < MAX_RECENTS; i++) {
                    String value = recents.optString(i, "");
                    if (!value.trim().isEmpty() && !session.recents.contains(value)) {
                        session.recents.add(value);
                    }
                }
            }
            if (session.tabs.isEmpty()) {
                session.activeIndex = 0;
            } else if (session.activeIndex < 0) {
                session.activeIndex = 0;
            } else if (session.activeIndex >= session.tabs.size()) {
                session.activeIndex = session.tabs.size() - 1;
            }
            return session;
        } catch (IOException e) {
            return null;
        } catch (JSONException e) {
            return null;
        }
    }

    private static JSONObject tabToJson(TabState tab) throws JSONException {
        JSONObject item = new JSONObject();
        item.put("id", safe(tab.id));
        item.put("uri", safe(tab.uri));
        item.put("path", safe(tab.path));
        item.put("title", safe(tab.title));
        item.put("kindId", safe(tab.kindId));
        item.put("text", tab.dirty || tab.untitled ? safe(tab.text) : "");
        item.put("charsetName", safe(tab.charsetName));
        item.put("lineEnding", safe(tab.lineEnding));
        item.put("hadBom", tab.hadBom);
        item.put("dirty", tab.dirty);
        item.put("untitled", tab.untitled);
        item.put("cursor", tab.cursor);
        item.put("selectionStart", tab.selectionStart);
        item.put("selectionEnd", tab.selectionEnd);
        item.put("scrollX", tab.scrollX);
        item.put("scrollY", tab.scrollY);
        item.put("fileLength", tab.fileLength);
        item.put("fileModified", tab.fileModified);
        item.put("fileHash", safe(tab.fileHash));
        return item;
    }

    private static TabState tabFromJson(JSONObject item) {
        TabState tab = new TabState();
        tab.id = item.optString("id", tab.id);
        tab.uri = item.optString("uri", "");
        tab.path = item.optString("path", "");
        tab.title = item.optString("title", "untitled.txt");
        tab.kindId = DocKind.fromId(item.optString("kindId", DocKind.TEXT.id())).id();
        tab.text = item.optString("text", "");
        tab.charsetName = item.optString("charsetName", "UTF-8");
        tab.lineEnding = TextCodec.LineEnding.fromName(
                item.optString("lineEnding", TextCodec.LineEnding.LF.name())).name();
        tab.hadBom = item.optBoolean("hadBom", false);
        tab.dirty = item.optBoolean("dirty", false);
        tab.untitled = item.optBoolean("untitled", tab.uri.isEmpty() && tab.path.isEmpty());
        tab.cursor = Math.max(0, item.optInt("cursor", 0));
        tab.selectionStart = Math.max(0, item.optInt("selectionStart", tab.cursor));
        tab.selectionEnd = Math.max(0, item.optInt("selectionEnd", tab.cursor));
        tab.scrollX = Math.max(0, item.optInt("scrollX", 0));
        tab.scrollY = Math.max(0, item.optInt("scrollY", 0));
        tab.fileLength = item.optLong("fileLength", 0);
        tab.fileModified = item.optLong("fileModified", 0);
        tab.fileHash = item.optString("fileHash", "");
        if (tab.title.trim().isEmpty()) {
            tab.title = "untitled.txt";
        }
        return tab;
    }

    private static String safe(String value) {
        return value == null ? "" : value;
    }
}
