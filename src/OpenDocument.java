import java.util.UUID;

public final class OpenDocument {

    public String id = UUID.randomUUID().toString();
    public String uri = "";
    public String path = "";
    public String title = "untitled.txt";
    public DocKind kind = DocKind.TEXT;
    public String text = "";
    public String charsetName = "UTF-8";
    public TextCodec.LineEnding lineEnding = TextCodec.LineEnding.LF;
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

    private String savedText = "";

    public boolean isUriBacked() {
        return uri != null && !uri.trim().isEmpty();
    }

    public boolean isPathBacked() {
        return path != null && !path.trim().isEmpty();
    }

    public boolean isFileBacked() {
        return isUriBacked() || isPathBacked();
    }

    public String locationKey() {
        if (isUriBacked()) {
            return "uri:" + uri.trim();
        }
        if (isPathBacked()) {
            return "path:" + path.trim();
        }
        return "id:" + id;
    }

    public String savedText() {
        return savedText;
    }

    public void setText(String newText) {
        text = newText == null ? "" : newText;
        refreshDirty();
    }

    public void setLoadedText(String loadedText) {
        text = loadedText == null ? "" : loadedText;
        savedText = text;
        dirty = false;
    }

    public void refreshDirty() {
        dirty = !text.equals(savedText);
        if (untitled && text.isEmpty()) {
            dirty = false;
        }
    }

    public boolean canCloseWithoutPrompt() {
        return !dirty || text.trim().isEmpty();
    }

    public void markSaved(String hash, long length, long modified) {
        savedText = text;
        dirty = false;
        untitled = false;
        fileHash = hash == null ? "" : hash;
        fileLength = length;
        fileModified = modified;
    }

    public void renameTo(String newTitle) {
        title = DocKind.sanitizeFileName(newTitle);
        kind = DocKind.fromFileName(title);
    }

    public String encodingLabel() {
        return TextCodec.labelForCharset(charsetName);
    }

    public String lineEndingLabel() {
        return lineEnding == null ? "LF" : lineEnding.label();
    }

    public SessionStore.TabState toTabState() {
        SessionStore.TabState tab = new SessionStore.TabState();
        tab.id = id;
        tab.uri = uri == null ? "" : uri;
        tab.path = path == null ? "" : path;
        tab.title = title;
        tab.kindId = kind == null ? DocKind.TEXT.id() : kind.id();
        tab.text = text;
        tab.charsetName = charsetName;
        tab.lineEnding = lineEnding == null
                ? TextCodec.LineEnding.LF.name() : lineEnding.name();
        tab.hadBom = hadBom;
        tab.dirty = dirty;
        tab.untitled = untitled;
        tab.cursor = cursor;
        tab.selectionStart = selectionStart;
        tab.selectionEnd = selectionEnd;
        tab.scrollX = scrollX;
        tab.scrollY = scrollY;
        tab.fileLength = fileLength;
        tab.fileModified = fileModified;
        tab.fileHash = fileHash == null ? "" : fileHash;
        return tab;
    }

    public static OpenDocument fromTabState(SessionStore.TabState tab) {
        OpenDocument doc = new OpenDocument();
        if (tab == null) {
            return doc;
        }
        doc.id = tab.id == null || tab.id.trim().isEmpty() ? doc.id : tab.id;
        doc.uri = tab.uri == null ? "" : tab.uri;
        doc.path = tab.path == null ? "" : tab.path;
        doc.title = DocKind.sanitizeFileName(tab.title);
        doc.kind = DocKind.fromId(tab.kindId);
        doc.text = tab.text == null ? "" : tab.text;
        doc.charsetName = tab.charsetName == null ? "UTF-8" : tab.charsetName;
        doc.lineEnding = TextCodec.LineEnding.fromName(tab.lineEnding);
        doc.hadBom = tab.hadBom;
        doc.dirty = tab.dirty;
        doc.untitled = tab.untitled;
        doc.cursor = Math.max(0, tab.cursor);
        doc.selectionStart = Math.max(0, tab.selectionStart);
        doc.selectionEnd = Math.max(0, tab.selectionEnd);
        doc.scrollX = Math.max(0, tab.scrollX);
        doc.scrollY = Math.max(0, tab.scrollY);
        doc.fileLength = tab.fileLength;
        doc.fileModified = tab.fileModified;
        doc.fileHash = tab.fileHash == null ? "" : tab.fileHash;
        doc.savedText = doc.dirty ? "" : doc.text;
        return doc;
    }
}
