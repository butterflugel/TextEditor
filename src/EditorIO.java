package com.butterflugel.texteditor;

import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.DocumentsContract;
import android.provider.OpenableColumns;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

class EditorIO {
    private final MainActivity host;
    private final int maxFile;

    EditorIO(MainActivity host, int maxFile) {
        this.host = host;
        this.maxFile = maxFile;
    }

    String extOf(String name) {
        if (name == null) return "";
        String n = name.toLowerCase(Locale.US);
        if (n.equals("dockerfile") || n.endsWith("/dockerfile")) return "docker";
        if (n.equals("makefile") || n.endsWith("/makefile")) return "make";
        int dot = n.lastIndexOf('.');
        if (dot < 0 || dot == n.length() - 1) return "";
        return n.substring(dot + 1);
    }

    String detectType(String name, String content) {
        String ext = extOf(name);
        switch (ext) {
            case "htm": return "html";
            case "mjs": case "cjs": case "jsx": case "ts": case "tsx": return "js";
            case "yml": return "yaml";
            case "h": case "hpp": case "cc": case "cxx": return "cpp";
            case "kts": return "kt";
            case "rb": return "ruby";
            case "rs": return "rust";
            case "ps1": case "psm1": return "powershell";
            case "cmd": return "bat";
            case "toml": case "cfg": case "conf": case "properties": return "ini";
            case "markdown": return "md";
            case "svg": return "xml";
            case "gql": return "graphql";
            case "ex": case "exs": return "elixir";
            case "hs": return "haskell";
            case "clj": case "cljs": return "clojure";
            case "fs": case "fsx": return "fsharp";
            case "s": case "asm": return "asm";
            case "tf": case "tfvars": return "hcl";
            case "pl": case "pm": return "perl";
            case "pyw": return "py";
            case "bash": case "zsh": return "sh";
        }
        for (String lang : MainActivity.LANGS) if (lang.equals(ext)) return lang;
        if (ext.equals("txt") || ext.isEmpty()) {
            return sniffType(content == null ? "" : content.substring(0, Math.min(content.length(), 8000)));
        }
        return "txt";
    }

    String sniffType(String t) {
        String s = t.trim().toLowerCase(Locale.US);
        if (s.isEmpty()) return "txt";
        if (s.startsWith("<!doctype html") || s.startsWith("<html") || s.contains("<body")
                || s.contains("<div") || s.contains("<script")) return "html";
        if (s.startsWith("<?xml") || (s.startsWith("<") && s.contains("</"))) return "xml";
        if (s.startsWith("{") || s.startsWith("[")) {
            try { new JSONObject(t); return "json"; } catch (Exception ignored) {}
            try { new JSONArray(t); return "json"; } catch (Exception ignored) {}
        }
        if (s.startsWith("#!/bin/sh") || s.startsWith("#!/bin/bash") || s.startsWith("#!/usr/bin/env bash")) return "sh";
        if (s.startsWith("#!/usr/bin/env python") || s.contains("\ndef ")
                || (s.startsWith("import ") && s.contains("print("))) return "py";
        if (s.contains("function ") || s.contains("const ") || s.contains("=>")) return "js";
        if (s.matches("(?s).*\\{[^}]*:[^}]*;.*\\}.*") && (s.contains("color") || s.contains("margin")
                || s.contains("padding") || s.contains("display"))) return "css";
        if (s.startsWith("# ") || s.contains("\n## ")) return "md";
        return "txt";
    }

    private void takePerm(Uri uri) {
        try {
            host.getContentResolver().takePersistableUriPermission(uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
        } catch (Exception ignored) {}
    }

    String displayName(Uri uri) {
        Cursor c = null;
        try {
            c = host.getContentResolver().query(uri, null, null, null, null);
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

    String[] readUriContent(Uri uri) throws Exception {
        InputStream in = host.getContentResolver().openInputStream(uri);
        if (in == null) throw new IOException("Could not open file");
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) {
            bos.write(buf, 0, n);
            if (bos.size() > maxFile) { in.close(); throw new IOException("File too large (max 5MB)"); }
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

    void writeUri(Uri uri, String text, String charset) throws Exception {
        ParcelFileDescriptor pfd = host.getContentResolver().openFileDescriptor(uri, "wt");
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

    boolean externalChanged(MainActivity.Doc d) {
        if (d.uri == null || d.mtime <= 0) return false;
        Cursor c = null;
        try {
            c = host.getContentResolver().query(d.uri,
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

    void updateDocMeta(MainActivity.Doc d) {
        if (d.uri == null) return;
        Cursor c = null;
        try {
            c = host.getContentResolver().query(d.uri,
                    new String[]{DocumentsContract.Document.COLUMN_LAST_MODIFIED, DocumentsContract.Document.COLUMN_SIZE},
                    null, null, null);
            if (c != null && c.moveToFirst()) {
                d.mtime = c.getLong(0);
                d.size = c.getLong(1);
            }
        } catch (Exception ignored) {
        } finally { if (c != null) c.close(); }
    }

    Uri findInTree(Uri treeUri, String path) {
        String[] parts = path.split("/");
        String currentId = DocumentsContract.getTreeDocumentId(treeUri);
        for (int i = 0; i < parts.length; i++) {
            Uri children = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, currentId);
            Cursor c = null;
            String foundId = null;
            try {
                c = host.getContentResolver().query(children,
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

    String mimeForPath(String path) {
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

    List<String[]> loadRecents() {
        List<String[]> out = new ArrayList<String[]>();
        try {
            JSONArray arr = new JSONArray(host.prefs.getString("recents", "[]"));
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                out.add(new String[]{o.optString("uri"), o.optString("name")});
            }
        } catch (Exception ignored) {}
        return out;
    }

    void rememberRecent(Uri uri, String name) {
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
            host.prefs.edit().putString("recents", arr.toString()).apply();
        } catch (Exception ignored) {}
    }

    void takeUriPerm(Uri uri) {
        takePerm(uri);
    }
}
