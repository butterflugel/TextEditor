import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

public final class AtomicIo {

    public static final long MAX_TEXT_BYTES = 32L * 1024L * 1024L;

    public static final class Stamp {
        public final boolean exists;
        public final long length;
        public final long lastModified;
        public final String hash;

        public Stamp(boolean exists, long length, long lastModified, String hash) {
            this.exists = exists;
            this.length = length;
            this.lastModified = lastModified;
            this.hash = hash == null ? "" : hash;
        }

        public boolean sameAs(Stamp other) {
            if (other == null) {
                return false;
            }
            if (exists != other.exists) {
                return false;
            }
            if (!exists) {
                return true;
            }
            if (!hash.isEmpty() && !other.hash.isEmpty()) {
                return hash.equals(other.hash);
            }
            return length == other.length && lastModified == other.lastModified;
        }
    }

    private AtomicIo() {
    }

    public static byte[] readAll(File file) throws IOException {
        FileInputStream in = new FileInputStream(file);
        try {
            return readAll(in, MAX_TEXT_BYTES);
        } finally {
            in.close();
        }
    }

    public static byte[] readAll(InputStream in, long maxBytes) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[16384];
        long total = 0;
        int read;
        while ((read = in.read(buffer)) != -1) {
            total += read;
            if (maxBytes > 0 && total > maxBytes) {
                throw new IOException("File is too large");
            }
            out.write(buffer, 0, read);
        }
        return out.toByteArray();
    }

    public static synchronized void writeAtomically(File target, byte[] data,
                                                    boolean keepBackup) throws IOException {
        if (target == null) {
            throw new IOException("No target file");
        }
        File parent = target.getAbsoluteFile().getParentFile();
        if (parent != null && !parent.exists() && !parent.mkdirs()) {
            throw new IOException("Cannot create folder " + parent.getPath());
        }
        File temp = new File(parent, target.getName() + ".tmp");
        writeAndSync(temp, data == null ? new byte[0] : data);
        if (keepBackup && target.isFile()) {
            File backup = new File(parent, target.getName() + ".bak");
            File backupTemp = new File(parent, target.getName() + ".bak.tmp");
            writeAndSync(backupTemp, readAll(target));
            replace(backupTemp, backup);
        }
        replace(temp, target);
    }

    public static Stamp stampOf(File file) {
        if (file == null || !file.isFile()) {
            return new Stamp(false, 0, 0, "");
        }
        String hash = "";
        try {
            hash = sha256Hex(readAll(file));
        } catch (IOException ignored) {
            hash = "";
        }
        return new Stamp(true, file.length(), file.lastModified(), hash);
    }

    public static String sha256Hex(byte[] data) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(data == null ? new byte[0] : data);
            StringBuilder out = new StringBuilder(hash.length * 2);
            for (byte value : hash) {
                out.append(Character.forDigit((value >> 4) & 0xF, 16));
                out.append(Character.forDigit(value & 0xF, 16));
            }
            return out.toString();
        } catch (NoSuchAlgorithmException e) {
            return "";
        }
    }

    private static void writeAndSync(File file, byte[] data) throws IOException {
        FileOutputStream out = new FileOutputStream(file);
        try {
            out.write(data);
            out.flush();
            out.getFD().sync();
        } finally {
            out.close();
        }
    }

    private static void replace(File temp, File target) throws IOException {
        if (temp.renameTo(target)) {
            return;
        }
        if (target.exists() && !target.delete()) {
            throw new IOException("Cannot replace " + target.getPath());
        }
        if (!temp.renameTo(target)) {
            throw new IOException("Cannot move " + temp.getPath() + " to " + target.getPath());
        }
    }
}
