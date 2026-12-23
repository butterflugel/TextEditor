import \u0061ndroid.content.Context;
import \u0061ndroid.net.Uri;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public final class DocumentManager {

    private final SessionStore sessionStore;
    private final FileGateway gateway;
    private final List<OpenDocument> documents = new ArrayList<OpenDocument>();
    private final List<String> recents = new ArrayList<String>();
    private int activeIndex = -1;

    public DocumentManager(Context context) {
        this.sessionStore = new SessionStore(context);
        this.gateway = new FileGateway(context);
    }

    public FileGateway gateway() {
        return gateway;
    }

    public List<OpenDocument> documents() {
        return Collections.unmodifiableList(documents);
    }

    public List<String> recents() {
        return Collections.unmodifiableList(recents);
    }

    public int activeIndex() {
        return activeIndex;
    }

    public OpenDocument active() {
        if (activeIndex < 0 || activeIndex >= documents.size()) {
            return null;
        }
        return documents.get(activeIndex);
    }

    public void setActiveIndex(int index) {
        if (documents.isEmpty()) {
            activeIndex = -1;
        } else if (index < 0) {
            activeIndex = 0;
        } else if (index >= documents.size()) {
            activeIndex = documents.size() - 1;
        } else {
            activeIndex = index;
        }
    }

    public OpenDocument newDocument(DocKind kind) {
        DocKind safeKind = kind == null ? DocKind.TEXT : kind;
        OpenDocument doc = new OpenDocument();
        doc.kind = safeKind;
        doc.title = uniqueUntitledTitle(safeKind);
        doc.untitled = true;
        doc.setLoadedText("");
        documents.add(doc);
        activeIndex = documents.size() - 1;
        return doc;
    }

    public OpenDocument openUri(Uri uri) throws IOException {
        if (uri == null) {
            throw new IOException("No file selected");
        }
        String key = "uri:" + uri.toString();
        OpenDocument existing = findByLocationKey(key);
        if (existing != null) {
            activeIndex = documents.indexOf(existing);
            return existing;
        }
        byte[] data = gateway.readUri(uri);
        FileGateway.Metadata metadata = gateway.metadataForUri(uri);
        String title = metadata.name.isEmpty() ? "untitled.txt" : metadata.name;
        OpenDocument doc = documentFromBytes(title, data);
        doc.uri = uri.toString();
        doc.untitled = false;
        doc.fileLength = metadata.size >= 0 ? metadata.size : data.length;
        doc.fileModified = metadata.modified;
        doc.fileHash = AtomicIo.sha256Hex(data);
        documents.add(doc);
        activeIndex = documents.size() - 1;
        SessionStore.addRecent(recents, doc.uri);
        return doc;
    }

    public OpenDocument openPath(File file) throws IOException {
        if (file == null) {
            throw new IOException("No file selected");
        }
        String key = "path:" + file.getAbsolutePath();
        OpenDocument existing = findByLocationKey(key);
        if (existing != null) {
            activeIndex = documents.indexOf(existing);
            return existing;
        }
        byte[] data = AtomicIo.readAll(file);
        OpenDocument doc = documentFromBytes(file.getName(), data);
        doc.path = file.getAbsolutePath();
        doc.untitled = false;
        doc.fileLength = file.length();
        doc.fileModified = file.lastModified();
        doc.fileHash = AtomicIo.sha256Hex(data);
        documents.add(doc);
        activeIndex = documents.size() - 1;
        SessionStore.addRecent(recents, doc.path);
        return doc;
    }

    public boolean close(int index) {
        if (index < 0 || index >= documents.size()) {
            return false;
        }
        documents.remove(index);
        if (documents.isEmpty()) {
            activeIndex = -1;
        } else if (index < activeIndex) {
            activeIndex--;
        } else if (activeIndex >= documents.size()) {
            activeIndex = documents.size() - 1;
        }
        return true;
    }

    public boolean canCloseWithoutPrompt(int index) {
        if (index < 0 || index >= documents.size()) {
            return true;
        }
        return documents.get(index).canCloseWithoutPrompt();
    }

    public FileGateway.SaveResult save(int index, boolean force) {
        if (index < 0 || index >= documents.size()) {
            return FileGateway.SaveResult.failed("No document selected");
        }
        OpenDocument doc = documents.get(index);
        FileGateway.SaveResult result = gateway.save(doc, force);
        if (result.isSuccess()) {
            if (doc.isUriBacked()) {
                SessionStore.addRecent(recents, doc.uri);
            } else if (doc.isPathBacked()) {
                SessionStore.addRecent(recents, doc.path);
            }
        }
        return result;
    }

    public FileGateway.SaveResult saveActive(boolean force) {
        return save(activeIndex, force);
    }

    public FileGateway.SaveResult saveAsUri(int index, Uri uri) {
        if (index < 0 || index >= documents.size() || uri == null) {
            return FileGateway.SaveResult.failed("No save location selected");
        }
        OpenDocument doc = documents.get(index);
        String oldUri = doc.uri;
        String oldPath = doc.path;
        String oldTitle = doc.title;
        DocKind oldKind = doc.kind;
        boolean oldUntitled = doc.untitled;
        FileGateway.Metadata metadata = gateway.metadataForUri(uri);
        doc.uri = uri.toString();
        doc.path = "";
        if (!metadata.name.isEmpty()) {
            doc.renameTo(metadata.name);
        }
        doc.untitled = false;
        FileGateway.SaveResult result = gateway.save(doc, true);
        if (!result.isSuccess()) {
            doc.uri = oldUri;
            doc.path = oldPath;
            doc.title = oldTitle;
            doc.kind = oldKind;
            doc.untitled = oldUntitled;
            return result;
        }
        SessionStore.addRecent(recents, doc.uri);
        return result;
    }

    public FileGateway.SaveResult saveAsPath(int index, File file) {
        if (index < 0 || index >= documents.size() || file == null) {
            return FileGateway.SaveResult.failed("No save location selected");
        }
        OpenDocument doc = documents.get(index);
        String oldUri = doc.uri;
        String oldPath = doc.path;
        String oldTitle = doc.title;
        DocKind oldKind = doc.kind;
        boolean oldUntitled = doc.untitled;
        doc.uri = "";
        doc.path = file.getAbsolutePath();
        doc.renameTo(file.getName());
        doc.untitled = false;
        FileGateway.SaveResult result = gateway.save(doc, true);
        if (!result.isSuccess()) {
            doc.uri = oldUri;
            doc.path = oldPath;
            doc.title = oldTitle;
            doc.kind = oldKind;
            doc.untitled = oldUntitled;
            return result;
        }
        SessionStore.addRecent(recents, doc.path);
        return result;
    }

    public void rename(int index, String newName) throws IOException {
        if (index < 0 || index >= documents.size()) {
            throw new IOException("No document selected");
        }
        gateway.rename(documents.get(index), newName);
    }

    public FileGateway.ExternalState checkExternal(int index) {
        if (index < 0 || index >= documents.size()) {
            return FileGateway.ExternalState.UNKNOWN;
        }
        return gateway.checkExternal(documents.get(index));
    }

    public void reload(int index) throws IOException {
        if (index < 0 || index >= documents.size()) {
            throw new IOException("No document selected");
        }
        OpenDocument doc = documents.get(index);
        byte[] data = gateway.readDocument(doc);
        TextCodec.Decoded decoded = TextCodec.decode(data);
        doc.charsetName = decoded.charsetName;
        doc.lineEnding = decoded.lineEnding;
        doc.hadBom = decoded.hadBom;
        doc.setLoadedText(decoded.text);
        doc.fileHash = AtomicIo.sha256Hex(data);
        FileGateway.Metadata metadata = gateway.metadataFor(doc);
        doc.fileLength = metadata.size >= 0 ? metadata.size : data.length;
        doc.fileModified = metadata.modified;
        clampCursor(doc);
    }

    public String displayTitle(int index) {
        if (index < 0 || index >= documents.size()) {
            return "";
        }
        OpenDocument doc = documents.get(index);
        int duplicates = 0;
        for (OpenDocument other : documents) {
            if (other.title.equalsIgnoreCase(doc.title)) {
                duplicates++;
            }
        }
        if (duplicates <= 1) {
            return doc.title;
        }
        String parent = parentLabel(doc);
        return parent.isEmpty() ? doc.title + " (" + (index + 1) + ")"
                : doc.title + " - " + parent;
    }

    public void saveSession() throws IOException {
        SessionStore.Session session = new SessionStore.Session();
        session.activeIndex = Math.max(0, activeIndex);
        for (OpenDocument doc : documents) {
            session.tabs.add(doc.toTabState());
        }
        session.recents.addAll(recents);
        sessionStore.save(session);
    }

    public boolean restoreSession() {
        SessionStore.Session session = sessionStore.load();
        documents.clear();
        recents.clear();
        activeIndex = -1;
        if (session == null) {
            return false;
        }
        recents.addAll(session.recents);
        for (SessionStore.TabState tab : session.tabs) {
            OpenDocument doc = OpenDocument.fromTabState(tab);
            if (!doc.dirty && !doc.untitled && doc.isFileBacked()) {
                try {
                    byte[] data = gateway.readDocument(doc);
                    TextCodec.Decoded decoded = TextCodec.decode(data);
                    doc.charsetName = decoded.charsetName;
                    doc.lineEnding = decoded.lineEnding;
                    doc.hadBom = decoded.hadBom;
                    doc.setLoadedText(decoded.text);
                    doc.fileHash = AtomicIo.sha256Hex(data);
                    FileGateway.Metadata metadata = gateway.metadataFor(doc);
                    doc.fileLength = metadata.size >= 0 ? metadata.size : data.length;
                    doc.fileModified = metadata.modified;
                } catch (IOException e) {
                    if (doc.text.isEmpty()) {
                        continue;
                    }
                    doc.dirty = true;
                } catch (SecurityException e) {
                    if (doc.text.isEmpty()) {
                        continue;
                    }
                    doc.dirty = true;
                }
            }
            clampCursor(doc);
            documents.add(doc);
        }
        if (documents.isEmpty()) {
            return false;
        }
        setActiveIndex(session.activeIndex);
        return true;
    }

    private OpenDocument documentFromBytes(String title, byte[] data) {
        TextCodec.Decoded decoded = TextCodec.decode(data);
        OpenDocument doc = new OpenDocument();
        doc.title = DocKind.sanitizeFileName(title);
        doc.kind = DocKind.fromFileName(doc.title);
        doc.charsetName = decoded.charsetName;
        doc.lineEnding = decoded.lineEnding;
        doc.hadBom = decoded.hadBom;
        doc.setLoadedText(decoded.text);
        return doc;
    }

    private OpenDocument findByLocationKey(String key) {
        for (OpenDocument doc : documents) {
            if (key.equals(doc.locationKey())) {
                return doc;
            }
        }
        return null;
    }

    private String uniqueUntitledTitle(DocKind kind) {
        List<String> titles = new ArrayList<String>();
        for (OpenDocument doc : documents) {
            titles.add(doc.title);
        }
        String ext = kind.primaryExtension();
        String desired = ext.isEmpty() ? "untitled" : "untitled." + ext;
        if (kind == DocKind.DOCKER) {
            desired = "Dockerfile";
        } else if (kind == DocKind.MAKE) {
            desired = "Makefile";
        }
        return DocKind.uniqueName(desired, titles);
    }

    private String parentLabel(OpenDocument doc) {
        String location = doc.isPathBacked() ? doc.path : doc.uri;
        if (location == null || location.isEmpty()) {
            return "";
        }
        String clean = location.replace('\\', '/');
        int lastSlash = clean.lastIndexOf('/');
        if (lastSlash <= 0) {
            return "";
        }
        String before = clean.substring(0, lastSlash);
        int parentSlash = before.lastIndexOf('/');
        String parent = parentSlash >= 0 ? before.substring(parentSlash + 1) : before;
        int colon = parent.lastIndexOf(':');
        if (colon >= 0 && colon + 1 < parent.length()) {
            parent = parent.substring(colon + 1);
        }
        try {
            parent = java.net.URLDecoder.decode(parent, "UTF-8");
        } catch (Exception ignored) {
        }
        return parent;
    }

    private void clampCursor(OpenDocument doc) {
        int length = doc.text.length();
        doc.cursor = clamp(doc.cursor, 0, length);
        doc.selectionStart = clamp(doc.selectionStart, 0, length);
        doc.selectionEnd = clamp(doc.selectionEnd, 0, length);
    }

    private int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }
}
