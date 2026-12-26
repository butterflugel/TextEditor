package com.butterflugel.texteditor;

import android.content.Context;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import java.io.*;

final class FileStore {
    static File backupDir(Context c) {
        File dir = new File(c.getFilesDir(), "backups");
        dir.mkdirs();
        return dir;
    }

    static byte[] readAll(InputStream in, int limit) throws IOException {
        try (InputStream source = in) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            int n;
            while ((n = source.read(buffer)) > 0) {
                out.write(buffer, 0, n);
                if (out.size() > limit) throw new IOException("File too large (max 5MB)");
            }
            return out.toByteArray();
        }
    }

    static void write(Context c, Uri uri, String name, byte[] bytes) throws IOException {
        String safe = name.replaceAll("[^A-Za-z0-9._-]", "_");
        if (safe.length() > 80) safe = safe.substring(safe.length() - 80);
        File backup = new File(backupDir(c), Integer.toHexString(uri.toString().hashCode()) + "~" + safe);
        if (!backup.exists()) {
            InputStream in = c.getContentResolver().openInputStream(uri);
            if (in == null) throw new IOException("Could not back up file");
            byte[] old = readAll(in, Integer.MAX_VALUE - 8);
            if (old.length > 0) {
                File part = new File(c.getFilesDir(), "backup.part");
                try (FileOutputStream out = new FileOutputStream(part)) {
                    out.write(old);
                    out.getFD().sync();
                }
                if (!part.renameTo(backup)) throw new IOException("Could not back up file");
            }
        }
        try (ParcelFileDescriptor pfd = c.getContentResolver().openFileDescriptor(uri, "wt")) {
            if (pfd == null) throw new IOException("No file descriptor");
            FileOutputStream out = new FileOutputStream(pfd.getFileDescriptor());
            out.write(bytes);
            out.flush();
            pfd.getFileDescriptor().sync();
        }
        backup.delete();
    }
}
