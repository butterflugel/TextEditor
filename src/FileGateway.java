import \u0061ndroid.content.ContentResolver;
import \u0061ndroid.content.Context;
import \u0061ndroid.content.Intent;
import \u0061ndroid.database.Cursor;
import \u0061ndroid.net.Uri;
import \u0061ndroid.provider.DocumentsContract;
import \u0061ndroid.provider.OpenableColumns;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

public final class FileGateway {

    public enum ExternalState {
        UNCHANGED,
        CHANGED,
        MISSING,
        UNKNOWN
    }

    public static final class Metadata {
        public String name = "";
        public long size = -1;
        public long modified = 0;
        public String mime = "";
    }

    public static final class SaveResult {
        public enum Status {
            SUCCESS,
            NEED_SAVE_AS,
            EXTERNAL_CHANGED,
            FAILED
        }

        public final Status status;
        public final String message;

        private SaveResult(Status status, String message) {
            this.status = status;
            this.message = message == null ? "" : message;
        }

        public boolean isSuccess() {
            return status == Status.SUCCESS;
        }

        public static SaveResult success() {
            return new SaveResult(Status.SUCCESS, "");
        }

        public static SaveResult needSaveAs() {
            return new SaveResult(Status.NEED_SAVE_AS, "Choose where to save this file");
        }

        public static SaveResult externalChanged() {
            return new SaveResult(Status.EXTERNAL_CHANGED,
                    "This file changed outside the app");
        }

        public static SaveResult failed(String message) {
            return new SaveResult(Status.FAILED,
                    message == null || message.trim().isEmpty() ? "Save failed" : message);
        }
    }

    private final Context context;

    public FileGateway(Context context) {
        this.context = context.getApplicationContext();
    }

    public static Intent openDocumentIntent() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");
        intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                | Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        return intent;
    }

    public static Intent createDocumentIntent(String title, DocKind kind) {
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType(kind == null ? "text/plain" : kind.mime());
        intent.putExtra(Intent.EXTRA_TITLE, DocKind.sanitizeFileName(title));
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                | Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        return intent;
    }

    public void takePersistablePermission(Uri uri, int flags) {
        if (uri == null) {
            return;
        }
        int takeFlags = flags & (Intent.FLAG_GRANT_READ_URI_PERMISSION
                | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
        if (takeFlags == 0) {
            takeFlags = Intent.FLAG_GRANT_READ_URI_PERMISSION
                    | Intent.FLAG_GRANT_WRITE_URI_PERMISSION;
        }
        try {
            context.getContentResolver().takePersistableUriPermission(uri, takeFlags);
        } catch (SecurityException ignored) {
        }
    }

    public byte[] readUri(Uri uri) throws IOException {
        InputStream in = context.getContentResolver().openInputStream(uri);
        if (in == null) {
            throw new IOException("Cannot open file");
        }
        try {
            return AtomicIo.readAll(in, AtomicIo.MAX_TEXT_BYTES);
        } finally {
            in.close();
        }
    }

    public byte[] readDocument(OpenDocument doc) throws IOException {
        if (doc.isUriBacked()) {
            return readUri(Uri.parse(doc.uri));
        }
        if (doc.isPathBacked()) {
            return AtomicIo.readAll(new File(doc.path));
        }
        throw new IOException("This document has no file yet");
    }

    public Metadata metadataForUri(Uri uri) {
        Metadata metadata = new Metadata();
        if (uri == null) {
            return metadata;
        }
        ContentResolver resolver = context.getContentResolver();
        try {
            metadata.mime = safe(resolver.getType(uri));
        } catch (RuntimeException ignored) {
            metadata.mime = "";
        }
        Cursor cursor = null;
        try {
            String[] projection = new String[]{
                    OpenableColumns.DISPLAY_NAME,
                    OpenableColumns.SIZE,
                    DocumentsContract.Document.COLUMN_LAST_MODIFIED,
                    DocumentsContract.Document.COLUMN_MIME_TYPE
            };
            cursor = resolver.query(uri, projection, null, null, null);
            if (cursor != null && cursor.moveToFirst()) {
                metadata.name = stringColumn(cursor, OpenableColumns.DISPLAY_NAME);
                metadata.size = longColumn(cursor, OpenableColumns.SIZE, -1);
                metadata.modified = longColumn(cursor,
                        DocumentsContract.Document.COLUMN_LAST_MODIFIED, 0);
                String mime = stringColumn(cursor,
                        DocumentsContract.Document.COLUMN_MIME_TYPE);
                if (!mime.isEmpty()) {
                    metadata.mime = mime;
                }
            }
        } catch (RuntimeException ignored) {
        } finally {
            if (cursor != null) {
                cursor.close();
            }
        }
        if (metadata.name.isEmpty()) {
            metadata.name = DocKind.fileNameOnly(uri.getPath());
        }
        return metadata;
    }

    public Metadata metadataForPath(File file) {
        Metadata metadata = new Metadata();
        if (file == null) {
            return metadata;
        }
        metadata.name = file.getName();
        metadata.size = file.isFile() ? file.length() : -1;
        metadata.modified = file.isFile() ? file.lastModified() : 0;
        metadata.mime = DocKind.fromFileName(file.getName()).mime();
        return metadata;
    }

    public Metadata metadataFor(OpenDocument doc) {
        if (doc.isUriBacked()) {
            return metadataForUri(Uri.parse(doc.uri));
        }
        if (doc.isPathBacked()) {
            return metadataForPath(new File(doc.path));
        }
        Metadata metadata = new Metadata();
        metadata.name = doc.title;
        metadata.size = doc.text.length();
        metadata.mime = doc.kind.mime();
        return metadata;
    }

    public ExternalState checkExternal(OpenDocument doc) {
        if (!doc.isFileBacked()) {
            return ExternalState.UNCHANGED;
        }
        if (doc.isPathBacked()) {
            File file = new File(doc.path);
            if (!file.isFile()) {
                return ExternalState.MISSING;
            }
            AtomicIo.Stamp now = AtomicIo.stampOf(file);
            AtomicIo.Stamp known = new AtomicIo.Stamp(true, doc.fileLength,
                    doc.fileModified, doc.fileHash);
            return now.sameAs(known) ? ExternalState.UNCHANGED : ExternalState.CHANGED;
        }
        Uri uri = Uri.parse(doc.uri);
        Metadata metadata = metadataForUri(uri);
        if (metadata.size < 0 && metadata.modified == 0 && metadata.name.isEmpty()) {
            return ExternalState.UNKNOWN;
        }
        boolean metadataSame = (metadata.size < 0 || metadata.size == doc.fileLength)
                && (metadata.modified == 0 || doc.fileModified == 0
                || metadata.modified == doc.fileModified);
        if (metadataSame) {
            return ExternalState.UNCHANGED;
        }
        if (doc.fileHash == null || doc.fileHash.isEmpty()) {
            return ExternalState.CHANGED;
        }
        try {
            String hash = AtomicIo.sha256Hex(readUri(uri));
            return hash.equals(doc.fileHash)
                    ? ExternalState.UNCHANGED : ExternalState.CHANGED;
        } catch (FileNotFoundException e) {
            return ExternalState.MISSING;
        } catch (IOException e) {
            return ExternalState.UNKNOWN;
        } catch (SecurityException e) {
            return ExternalState.UNKNOWN;
        }
    }

    public SaveResult save(OpenDocument doc, boolean force) {
        if (!doc.isFileBacked()) {
            return SaveResult.needSaveAs();
        }
        if (!force && checkExternal(doc) == ExternalState.CHANGED) {
            return SaveResult.externalChanged();
        }
        try {
            byte[] data = TextCodec.encode(doc.text, doc.charsetName,
                    doc.lineEnding, doc.hadBom);
            if (doc.isPathBacked()) {
                File file = new File(doc.path);
                AtomicIo.writeAtomically(file, data, false);
                doc.markSaved(AtomicIo.sha256Hex(data), file.length(), file.lastModified());
            } else {
                Uri uri = Uri.parse(doc.uri);
                writeUri(uri, data);
                Metadata metadata = metadataForUri(uri);
                long size = metadata.size >= 0 ? metadata.size : data.length;
                doc.markSaved(AtomicIo.sha256Hex(data), size, metadata.modified);
            }
            return SaveResult.success();
        } catch (IOException e) {
            return SaveResult.failed(e.getMessage());
        } catch (SecurityException e) {
            return SaveResult.failed("No permission to write this file");
        }
    }

    public void rename(OpenDocument doc, String newName) throws IOException {
        String clean = DocKind.sanitizeFileName(newName);
        if (!DocKind.isValidFileName(clean)) {
            throw new IOException("Invalid file name");
        }
        if (doc.isPathBacked()) {
            File source = new File(doc.path);
            File parent = source.getAbsoluteFile().getParentFile();
            File target = new File(parent, clean);
            if (!source.getAbsolutePath().equals(target.getAbsolutePath())) {
                if (target.exists()) {
                    throw new IOException("A file with that name already exists");
                }
                if (source.isFile() && !source.renameTo(target)) {
                    throw new IOException("Rename failed");
                }
                doc.path = target.getAbsolutePath();
            }
        } else if (doc.isUriBacked()) {
            try {
                Uri renamed = DocumentsContract.renameDocument(
                        context.getContentResolver(), Uri.parse(doc.uri), clean);
                if (renamed != null) {
                    doc.uri = renamed.toString();
                }
            } catch (FileNotFoundException e) {
                throw new IOException("File not found", e);
            } catch (UnsupportedOperationException e) {
                throw new IOException("This location does not support rename", e);
            } catch (SecurityException e) {
                throw new IOException("No permission to rename this file", e);
            }
        }
        doc.renameTo(clean);
    }

    private void writeUri(Uri uri, byte[] data) throws IOException {
        OutputStream out = context.getContentResolver().openOutputStream(uri, "wt");
        if (out == null) {
            throw new IOException("Cannot open file for writing");
        }
        try {
            out.write(data);
            out.flush();
        } finally {
            out.close();
        }
    }

    private static String stringColumn(Cursor cursor, String name) {
        int index = cursor.getColumnIndex(name);
        if (index < 0 || cursor.isNull(index)) {
            return "";
        }
        return safe(cursor.getString(index));
    }

    private static long longColumn(Cursor cursor, String name, long fallback) {
        int index = cursor.getColumnIndex(name);
        if (index < 0 || cursor.isNull(index)) {
            return fallback;
        }
        return cursor.getLong(index);
    }

    private static String safe(String value) {
        return value == null ? "" : value;
    }
}
