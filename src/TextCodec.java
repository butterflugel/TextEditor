import java.io.UnsupportedEncodingException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CodingErrorAction;

public final class TextCodec {

    public enum LineEnding {
        LF("\n", "LF"),
        CRLF("\r\n", "CRLF"),
        CR("\r", "CR");

        private final String sequence;
        private final String label;

        LineEnding(String sequence, String label) {
            this.sequence = sequence;
            this.label = label;
        }

        public String sequence() {
            return sequence;
        }

        public String label() {
            return label;
        }

        public static LineEnding fromName(String name) {
            if (name != null) {
                for (LineEnding ending : values()) {
                    if (ending.name().equalsIgnoreCase(name.trim())
                            || ending.label.equalsIgnoreCase(name.trim())) {
                        return ending;
                    }
                }
            }
            return LF;
        }
    }

    public static final class Decoded {
        public final String text;
        public final String charsetName;
        public final LineEnding lineEnding;
        public final boolean hadBom;

        public Decoded(String text, String charsetName, LineEnding lineEnding, boolean hadBom) {
            this.text = text == null ? "" : text;
            this.charsetName = charsetName == null ? "UTF-8" : charsetName;
            this.lineEnding = lineEnding == null ? LineEnding.LF : lineEnding;
            this.hadBom = hadBom;
        }
    }

    private TextCodec() {
    }

    public static Decoded decode(byte[] bytes) {
        if (bytes == null || bytes.length == 0) {
            return new Decoded("", "UTF-8", LineEnding.LF, false);
        }
        if (startsWith(bytes, 0x00, 0x00, 0xFE, 0xFF)) {
            return finish(decodeLoose(bytes, 4, "UTF-32BE"), "UTF-32BE", true);
        }
        if (startsWith(bytes, 0xFF, 0xFE, 0x00, 0x00)) {
            return finish(decodeLoose(bytes, 4, "UTF-32LE"), "UTF-32LE", true);
        }
        if (startsWith(bytes, 0xEF, 0xBB, 0xBF)) {
            String text = decodeStrictOrNull(bytes, 3, "UTF-8");
            if (text == null) {
                text = decodeLoose(bytes, 3, "windows-1252");
                return finish(text, "windows-1252", true);
            }
            return finish(text, "UTF-8", true);
        }
        if (startsWith(bytes, 0xFE, 0xFF)) {
            return finish(decodeLoose(bytes, 2, "UTF-16BE"), "UTF-16BE", true);
        }
        if (startsWith(bytes, 0xFF, 0xFE)) {
            return finish(decodeLoose(bytes, 2, "UTF-16LE"), "UTF-16LE", true);
        }
        String guessed = guessUtf16(bytes);
        if (guessed != null) {
            return finish(decodeLoose(bytes, 0, guessed), guessed, false);
        }
        String utf8 = decodeStrictOrNull(bytes, 0, "UTF-8");
        if (utf8 != null) {
            return finish(utf8, "UTF-8", false);
        }
        return finish(decodeLoose(bytes, 0, "windows-1252"), "windows-1252", false);
    }

    public static byte[] encode(String text, String charsetName, LineEnding lineEnding,
                                boolean includeBom) throws UnsupportedEncodingException {
        String charset = charsetName == null ? "UTF-8" : charsetName;
        LineEnding ending = lineEnding == null ? LineEnding.LF : lineEnding;
        String converted = applyLineEnding(text == null ? "" : text, ending);
        byte[] body = converted.getBytes(charset);
        if (!includeBom) {
            return body;
        }
        byte[] bom = bomFor(charset);
        if (bom.length == 0) {
            return body;
        }
        byte[] out = new byte[bom.length + body.length];
        System.arraycopy(bom, 0, out, 0, bom.length);
        System.arraycopy(body, 0, out, bom.length, body.length);
        return out;
    }

    public static LineEnding detectLineEnding(String text) {
        if (text == null || text.isEmpty()) {
            return LineEnding.LF;
        }
        int crlf = 0;
        int lf = 0;
        int cr = 0;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '\r') {
                if (i + 1 < text.length() && text.charAt(i + 1) == '\n') {
                    crlf++;
                    i++;
                } else {
                    cr++;
                }
            } else if (c == '\n') {
                lf++;
            }
        }
        if (crlf == 0 && lf == 0 && cr == 0) {
            return LineEnding.LF;
        }
        if (crlf >= lf && crlf >= cr) {
            return LineEnding.CRLF;
        }
        return cr > lf ? LineEnding.CR : LineEnding.LF;
    }

    public static String normalizeToLf(String text) {
        if (text == null) {
            return "";
        }
        return text.replace("\r\n", "\n").replace('\r', '\n');
    }

    public static String applyLineEnding(String text, LineEnding lineEnding) {
        String lf = normalizeToLf(text);
        LineEnding ending = lineEnding == null ? LineEnding.LF : lineEnding;
        if (ending == LineEnding.LF) {
            return lf;
        }
        return lf.replace("\n", ending.sequence());
    }

    public static String labelForCharset(String charsetName) {
        if (charsetName == null) {
            return "UTF-8";
        }
        String name = charsetName.trim();
        if (name.equalsIgnoreCase("UTF-8")) {
            return "UTF-8";
        }
        if (name.equalsIgnoreCase("UTF-16LE")) {
            return "UTF-16 LE";
        }
        if (name.equalsIgnoreCase("UTF-16BE")) {
            return "UTF-16 BE";
        }
        if (name.equalsIgnoreCase("UTF-32LE")) {
            return "UTF-32 LE";
        }
        if (name.equalsIgnoreCase("UTF-32BE")) {
            return "UTF-32 BE";
        }
        if (name.equalsIgnoreCase("windows-1252")) {
            return "Windows-1252";
        }
        return name;
    }

    public static boolean isSupportedCharset(String charsetName) {
        if (charsetName == null) {
            return false;
        }
        try {
            return Charset.isSupported(charsetName.trim());
        } catch (RuntimeException e) {
            return false;
        }
    }

    private static Decoded finish(String raw, String charsetName, boolean hadBom) {
        LineEnding ending = detectLineEnding(raw);
        return new Decoded(normalizeToLf(raw), charsetName, ending, hadBom);
    }

    private static boolean startsWith(byte[] bytes, int... prefix) {
        if (bytes.length < prefix.length) {
            return false;
        }
        for (int i = 0; i < prefix.length; i++) {
            if ((bytes[i] & 0xFF) != prefix[i]) {
                return false;
            }
        }
        return true;
    }

    private static String decodeStrictOrNull(byte[] bytes, int offset, String charsetName) {
        try {
            return Charset.forName(charsetName).newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(bytes, offset, bytes.length - offset))
                    .toString();
        } catch (CharacterCodingException e) {
            return null;
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static String decodeLoose(byte[] bytes, int offset, String charsetName) {
        try {
            return new String(bytes, offset, bytes.length - offset, charsetName);
        } catch (UnsupportedEncodingException e) {
            try {
                return new String(bytes, offset, bytes.length - offset, "UTF-8");
            } catch (UnsupportedEncodingException ignored) {
                return "";
            }
        }
    }

    private static String guessUtf16(byte[] bytes) {
        int limit = Math.min(bytes.length, 2048);
        if (limit < 4) {
            return null;
        }
        int evenNulls = 0;
        int oddNulls = 0;
        for (int i = 0; i < limit; i++) {
            if (bytes[i] == 0) {
                if (i % 2 == 0) {
                    evenNulls++;
                } else {
                    oddNulls++;
                }
            }
        }
        int pairs = limit / 2;
        if (oddNulls > pairs / 4 && evenNulls < pairs / 16) {
            return "UTF-16LE";
        }
        if (evenNulls > pairs / 4 && oddNulls < pairs / 16) {
            return "UTF-16BE";
        }
        return null;
    }

    private static byte[] bomFor(String charsetName) {
        if (charsetName.equalsIgnoreCase("UTF-8")) {
            return new byte[]{(byte) 0xEF, (byte) 0xBB, (byte) 0xBF};
        }
        if (charsetName.equalsIgnoreCase("UTF-16LE")) {
            return new byte[]{(byte) 0xFF, (byte) 0xFE};
        }
        if (charsetName.equalsIgnoreCase("UTF-16BE")) {
            return new byte[]{(byte) 0xFE, (byte) 0xFF};
        }
        if (charsetName.equalsIgnoreCase("UTF-32LE")) {
            return new byte[]{(byte) 0xFF, (byte) 0xFE, 0, 0};
        }
        if (charsetName.equalsIgnoreCase("UTF-32BE")) {
            return new byte[]{0, 0, (byte) 0xFE, (byte) 0xFF};
        }
        return new byte[0];
    }
}
