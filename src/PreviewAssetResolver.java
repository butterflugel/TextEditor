import android.content.Context;
import android.net.Uri;
import android.provider.DocumentsContract;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public final class PreviewAssetResolver {

    public static final class Asset {
        public final byte[] data;
        public final String mime;
        public final String relativePath;
        public final String source;

        Asset(byte[] data, String mime, String relativePath, String source) {
            this.data = data;
            this.mime = mime;
            this.relativePath = relativePath;
            this.source = source;
        }
    }

    public static final class Location {
        public final String relativePath;
        public final String path;
        public final String uri;

        Location(String relativePath, String path, String uri) {
            this.relativePath = relativePath;
            this.path = path;
            this.uri = uri;
        }
    }

    private static final int MAX_ASSET_BYTES = 32 * 1024 * 1024;
    private static final Set<String> ALLOWED_EXTENSIONS = wordSet(
            "png jpg jpeg gif webp svg avif ico bmp css js mjs json txt md markdown "
                    + "html htm xhtml xml woff woff2 ttf otf eot mp3 wav ogg m4a "
                    + "mp4 webm mov pdf csv wasm map");
    private static final Set<String> BLOCKED_EXTENSIONS = wordSet(
            "key pem p12 keystore properties ini env");
    private static final Set<String> BLOCKED_NAMES = wordSet(
            ".env id_rsa id_dsa id_ecdsa id_ed25519 credentials .npmrc "
                    + ".git-credentials");

    private final Context context;
    private OpenDocument document;
    private File rootFile;
    private String treeUri = "";
    private String rootDescription = "";
    private final List<String> servedAssets = new ArrayList<String>();
    private final List<String> missingAssets = new ArrayList<String>();
    private final List<String> blockedAssets = new ArrayList<String>();

    public PreviewAssetResolver(Context context, OpenDocument document) {
        this.context = context.getApplicationContext();
        reset(document);
    }

    public synchronized void reset(OpenDocument document) {
        this.document = document;
        this.treeUri = "";
        servedAssets.clear();
        missingAssets.clear();
        blockedAssets.clear();
        rootFile = null;
        rootDescription = "No folder yet. Save the file to load relative assets.";
        if (document == null) {
            return;
        }
        if (document.isPathBacked()) {
            File file = new File(document.path);
            rootFile = file.getAbsoluteFile().getParentFile();
            rootDescription = rootFile == null ? file.getAbsolutePath()
                    : rootFile.getAbsolutePath();
            return;
        }
        if (document.isUriBacked()) {
            Uri uri = Uri.parse(document.uri);
            if ("file".equals(uri.getScheme()) && uri.getPath() != null) {
                File file = new File(uri.getPath());
                rootFile = file.getAbsoluteFile().getParentFile();
                rootDescription = rootFile == null ? file.getAbsolutePath()
                        : rootFile.getAbsolutePath();
            } else if (DocumentsContract.isDocumentUri(context, uri)) {
                String documentId = DocumentsContract.getDocumentId(uri);
                int slash = documentId.lastIndexOf('/');
                String parent = slash > 0 ? documentId.substring(0, slash) : documentId;
                rootDescription = "Document folder: " + parent;
            } else {
                rootDescription = "Document folder: " + uri.getAuthority();
            }
        }
    }

    public synchronized void setTreeUri(String uri) {
        treeUri = uri == null ? "" : uri.trim();
        if (!treeUri.isEmpty()) {
            Uri parsed = Uri.parse(treeUri);
            if (DocumentsContract.isTreeUri(parsed)) {
                rootDescription = "Granted folder: "
                        + DocumentsContract.getTreeDocumentId(parsed);
            }
        }
    }

    public synchronized String treeUri() {
        return treeUri;
    }

    public String rootDescription() {
        return rootDescription;
    }

    public boolean hasFolder() {
        return document != null && document.isFileBacked();
    }

    public synchronized List<String> servedAssets() {
        return new ArrayList<String>(servedAssets);
    }

    public synchronized List<String> missingAssets() {
        return new ArrayList<String>(missingAssets);
    }

    public synchronized List<String> blockedAssets() {
        return new ArrayList<String>(blockedAssets);
    }

    public synchronized void clearRequestLog() {
        servedAssets.clear();
        missingAssets.clear();
        blockedAssets.clear();
    }

    public synchronized Asset resolve(String relativePath) {
        String normalized = normalizeRelative(relativePath);
        if (normalized.isEmpty()) {
            return null;
        }
        if (!isAllowed(normalized)) {
            remember(blockedAssets, normalized);
            return null;
        }
        Asset asset = null;
        if (rootFile != null) {
            asset = resolveFromFile(normalized);
        } else if (document != null && document.isUriBacked()) {
            asset = resolveFromUri(normalized);
        }
        if (asset == null) {
            remember(missingAssets, normalized);
        } else {
            remember(servedAssets, normalized);
            missingAssets.remove(normalized);
        }
        return asset;
    }

    public synchronized Location locationFor(String relativePath) {
        String normalized = normalizeRelative(relativePath);
        if (normalized.isEmpty() || !isAllowed(normalized)) {
            return null;
        }
        if (rootFile != null) {
            File candidate = new File(rootFile, normalized);
            if (candidate.isFile()) {
                return new Location(normalized, candidate.getAbsolutePath(), "");
            }
            return null;
        }
        if (document != null && document.isUriBacked()) {
            Uri sibling = siblingUri(normalized);
            if (sibling == null) {
                return null;
            }
            InputStream in = null;
            try {
                in = context.getContentResolver().openInputStream(sibling);
                if (in != null) {
                    return new Location(normalized, "", sibling.toString());
                }
            } catch (IOException ignored) {
            } catch (SecurityException ignored) {
            } finally {
                closeQuietly(in);
            }
        }
        return null;
    }

    public boolean exists(String relativePath) {
        return locationFor(relativePath) != null;
    }

    private Asset resolveFromFile(String normalized) {
        File candidate = new File(rootFile, normalized);
        if (!candidate.isFile() || candidate.length() > MAX_ASSET_BYTES) {
            return null;
        }
        InputStream in = null;
        try {
            in = new FileInputStream(candidate);
            byte[] data = readCapped(in);
            if (data == null) {
                return null;
            }
            return new Asset(data, mimeFor(normalized), normalized,
                    candidate.getAbsolutePath());
        } catch (IOException e) {
            return null;
        } catch (SecurityException e) {
            return null;
        } finally {
            closeQuietly(in);
        }
    }

    private Asset resolveFromUri(String normalized) {
        Uri sibling = siblingUri(normalized);
        if (sibling == null) {
            return null;
        }
        InputStream in = null;
        try {
            in = context.getContentResolver().openInputStream(sibling);
            if (in == null) {
                return null;
            }
            byte[] data = readCapped(in);
            if (data == null) {
                return null;
            }
            String mime = null;
            try {
                mime = context.getContentResolver().getType(sibling);
            } catch (RuntimeException ignored) {
                mime = null;
            }
            if (mime == null || mime.trim().isEmpty()
                    || mime.equals("application/octet-stream")) {
                mime = mimeFor(normalized);
            }
            return new Asset(data, mime, normalized, sibling.toString());
        } catch (IOException e) {
            return null;
        } catch (SecurityException e) {
            return null;
        } finally {
            closeQuietly(in);
        }
    }

    private Uri siblingUri(String normalized) {
        if (document == null || !document.isUriBacked()) {
            return null;
        }
        Uri uri = Uri.parse(document.uri);
        List<String> relativeSegments = splitPath(normalized);
        if (!treeUri.isEmpty()) {
            Uri tree = Uri.parse(treeUri);
            if (DocumentsContract.isTreeUri(tree)) {
                List<String> segments = splitPath(
                        DocumentsContract.getTreeDocumentId(tree));
                applyRelative(segments, relativeSegments);
                String siblingId = joinPath(segments);
                if (!siblingId.isEmpty()) {
                    return DocumentsContract.buildDocumentUriUsingTree(
                            tree, siblingId);
                }
            }
        }
        if (DocumentsContract.isDocumentUri(context, uri)) {
            String documentId = DocumentsContract.getDocumentId(uri);
            List<String> segments = splitPath(documentId);
            if (!segments.isEmpty()) {
                segments.remove(segments.size() - 1);
            }
            applyRelative(segments, relativeSegments);
            String siblingId = joinPath(segments);
            if (siblingId.isEmpty()) {
                return null;
            }
            if (DocumentsContract.isTreeUri(uri)) {
                return DocumentsContract.buildDocumentUriUsingTree(uri, siblingId);
            }
            return DocumentsContract.buildDocumentUri(uri.getAuthority(), siblingId);
        }
        if ("content".equals(uri.getScheme())) {
            List<String> segments = new ArrayList<String>(uri.getPathSegments());
            if (segments.isEmpty()) {
                return null;
            }
            segments.remove(segments.size() - 1);
            applyRelative(segments, relativeSegments);
            Uri.Builder builder = new Uri.Builder()
                    .scheme(uri.getScheme())
                    .authority(uri.getAuthority());
            for (String segment : segments) {
                builder.appendPath(segment);
            }
            return builder.build();
        }
        return null;
    }

    private static void applyRelative(List<String> base, List<String> relative) {
        for (String segment : relative) {
            if (segment.equals("..")) {
                if (!base.isEmpty()) {
                    base.remove(base.size() - 1);
                }
            } else if (!segment.equals(".") && !segment.isEmpty()) {
                base.add(segment);
            }
        }
    }

    private static List<String> splitPath(String path) {
        List<String> segments = new ArrayList<String>();
        if (path == null) {
            return segments;
        }
        for (String segment : path.split("/")) {
            if (!segment.isEmpty()) {
                segments.add(segment);
            }
        }
        return segments;
    }

    private static String joinPath(List<String> segments) {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < segments.size(); i++) {
            if (i > 0) {
                out.append('/');
            }
            out.append(segments.get(i));
        }
        return out.toString();
    }

    public static String normalizeRelative(String relativePath) {
        if (relativePath == null) {
            return "";
        }
        String value = relativePath.trim();
        int hash = value.indexOf('#');
        if (hash >= 0) {
            value = value.substring(0, hash);
        }
        int query = value.indexOf('?');
        if (query >= 0) {
            value = value.substring(0, query);
        }
        value = Uri.decode(value).replace('\\', '/');
        while (value.startsWith("/")) {
            value = value.substring(1);
        }
        List<String> segments = new ArrayList<String>();
        for (String segment : value.split("/")) {
            if (segment.isEmpty() || segment.equals(".")) {
                continue;
            }
            if (segment.equals("..")) {
                if (!segments.isEmpty()
                        && !segments.get(segments.size() - 1).equals("..")) {
                    segments.remove(segments.size() - 1);
                } else {
                    segments.add(segment);
                }
            } else {
                segments.add(segment);
            }
        }
        return joinPath(segments);
    }

    private static boolean isAllowed(String normalized) {
        String fileName = normalized;
        int slash = fileName.lastIndexOf('/');
        if (slash >= 0) {
            fileName = fileName.substring(slash + 1);
        }
        String lowerName = fileName.toLowerCase(Locale.US);
        if (BLOCKED_NAMES.contains(lowerName) || lowerName.startsWith(".env.")) {
            return false;
        }
        String extension = DocKind.extensionOf(fileName).toLowerCase(Locale.US);
        if (BLOCKED_EXTENSIONS.contains(extension)) {
            return false;
        }
        return ALLOWED_EXTENSIONS.contains(extension);
    }

    public static String mimeFor(String path) {
        String extension = DocKind.extensionOf(path).toLowerCase(Locale.US);
        if (extension.equals("png")) {
            return "image/png";
        }
        if (extension.equals("jpg") || extension.equals("jpeg")) {
            return "image/jpeg";
        }
        if (extension.equals("gif")) {
            return "image/gif";
        }
        if (extension.equals("webp")) {
            return "image/webp";
        }
        if (extension.equals("svg")) {
            return "image/svg+xml";
        }
        if (extension.equals("avif")) {
            return "image/avif";
        }
        if (extension.equals("ico")) {
            return "image/x-icon";
        }
        if (extension.equals("bmp")) {
            return "image/bmp";
        }
        if (extension.equals("css")) {
            return "text/css";
        }
        if (extension.equals("js") || extension.equals("mjs")) {
            return "text/javascript";
        }
        if (extension.equals("json") || extension.equals("map")) {
            return "application/json";
        }
        if (extension.equals("html") || extension.equals("htm")
                || extension.equals("xhtml")) {
            return "text/html";
        }
        if (extension.equals("xml")) {
            return "application/xml";
        }
        if (extension.equals("md") || extension.equals("markdown")
                || extension.equals("txt") || extension.equals("csv")) {
            return "text/plain";
        }
        if (extension.equals("woff")) {
            return "font/woff";
        }
        if (extension.equals("woff2")) {
            return "font/woff2";
        }
        if (extension.equals("ttf")) {
            return "font/ttf";
        }
        if (extension.equals("otf")) {
            return "font/otf";
        }
        if (extension.equals("mp3")) {
            return "audio/mpeg";
        }
        if (extension.equals("wav")) {
            return "audio/wav";
        }
        if (extension.equals("ogg")) {
            return "audio/ogg";
        }
        if (extension.equals("m4a")) {
            return "audio/mp4";
        }
        if (extension.equals("mp4") || extension.equals("mov")) {
            return "video/mp4";
        }
        if (extension.equals("webm")) {
            return "video/webm";
        }
        if (extension.equals("pdf")) {
            return "application/pdf";
        }
        if (extension.equals("wasm")) {
            return "application/wasm";
        }
        return "application/octet-stream";
    }

    private static byte[] readCapped(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        int total = 0;
        int read;
        while ((read = in.read(buffer)) >= 0) {
            total += read;
            if (total > MAX_ASSET_BYTES) {
                return null;
            }
            out.write(buffer, 0, read);
        }
        return out.toByteArray();
    }

    private static void remember(List<String> list, String value) {
        if (!list.contains(value)) {
            list.add(value);
        }
    }

    private static Set<String> wordSet(String words) {
        return new HashSet<String>(Arrays.asList(words.split(" ")));
    }

    private static void closeQuietly(InputStream in) {
        if (in != null) {
            try {
                in.close();
            } catch (IOException ignored) {
            }
        }
    }
}
