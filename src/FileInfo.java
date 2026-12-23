import java.io.UnsupportedEncodingException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public final class FileInfo {

    public static final class Entry {
        public final String label;
        public final String value;

        Entry(String label, String value) {
            this.label = label;
            this.value = value;
        }
    }

    public final String fileName;
    public final DocKind kind;
    public final int characters;
    public final int bytes;
    public final int lines;
    public final int words;
    public final int uniqueWords;
    public final int sentences;
    public final int paragraphs;
    public final int blankLines;
    public final int longestLineLength;
    public final int longestLineNumber;
    public final double averageLineLength;
    public final int tabCount;
    public final int todoCount;
    public final boolean endsWithNewline;
    public final String lineEnding;

    private FileInfo(String fileName, DocKind kind, String text) {
        this.fileName = fileName == null ? "" : fileName;
        this.kind = kind == null ? DocKind.TEXT : kind;
        String safeText = text == null ? "" : text;
        this.characters = safeText.length();
        this.bytes = utf8Length(safeText);
        this.lines = safeText.isEmpty() ? 0 : TextNavigation.lineCount(safeText);
        this.endsWithNewline = safeText.endsWith("\n");
        this.lineEnding = detectLineEnding(safeText);

        int wordCount = 0;
        Set<String> unique = new HashSet<String>();
        int i = 0;
        while (i < safeText.length()) {
            if (Character.isLetterOrDigit(safeText.charAt(i))
                    || safeText.charAt(i) == '_') {
                int end = i;
                while (end < safeText.length()
                        && (Character.isLetterOrDigit(safeText.charAt(end))
                        || safeText.charAt(end) == '_')) {
                    end++;
                }
                wordCount++;
                unique.add(safeText.substring(i, end).toLowerCase(Locale.US));
                i = end;
            } else {
                i++;
            }
        }
        this.words = wordCount;
        this.uniqueWords = unique.size();

        int sentenceCount = 0;
        for (int j = 0; j < safeText.length(); j++) {
            char c = safeText.charAt(j);
            if (c == '.' || c == '!' || c == '?') {
                sentenceCount++;
            }
        }
        this.sentences = sentenceCount;

        String[] rawLines = safeText.split("\n", -1);
        int blank = 0;
        int paragraphCount = 0;
        boolean inParagraph = false;
        int longest = 0;
        int longestNumber = 0;
        long totalLength = 0;
        int tabs = 0;
        for (int index = 0; index < rawLines.length; index++) {
            String line = rawLines[index].replace("\r", "");
            if (line.trim().isEmpty()) {
                if (!(index == rawLines.length - 1 && endsWithNewline)) {
                    blank++;
                }
                inParagraph = false;
            } else if (!inParagraph) {
                paragraphCount++;
                inParagraph = true;
            }
            if (line.length() > longest) {
                longest = line.length();
                longestNumber = index + 1;
            }
            totalLength += line.length();
            for (int j = 0; j < line.length(); j++) {
                if (line.charAt(j) == '\t') {
                    tabs++;
                }
            }
        }
        this.blankLines = blank;
        this.paragraphs = paragraphCount;
        this.longestLineLength = longest;
        this.longestLineNumber = longestNumber;
        this.averageLineLength = lines == 0 ? 0 : (double) totalLength / lines;
        this.tabCount = tabs;
        this.todoCount = countOccurrences(safeText, "TODO")
                + countOccurrences(safeText, "FIXME");
    }

    public static FileInfo of(String fileName, DocKind kind, String text) {
        return new FileInfo(fileName, kind, text);
    }

    public int readingTimeMinutes() {
        if (words == 0) {
            return 0;
        }
        return Math.max(1, (int) Math.ceil(words / 200.0));
    }

    public List<Entry> entries() {
        List<Entry> entries = new ArrayList<Entry>();
        if (!fileName.isEmpty()) {
            entries.add(new Entry("Name", fileName));
        }
        entries.add(new Entry("Type", kind.label()));
        entries.add(new Entry("Size", formatBytes(bytes)));
        entries.add(new Entry("Characters", String.valueOf(characters)));
        entries.add(new Entry("Lines", String.valueOf(lines)));
        entries.add(new Entry("Words", String.valueOf(words)));
        entries.add(new Entry("Unique words", String.valueOf(uniqueWords)));
        entries.add(new Entry("Sentences", String.valueOf(sentences)));
        entries.add(new Entry("Paragraphs", String.valueOf(paragraphs)));
        entries.add(new Entry("Blank lines", String.valueOf(blankLines)));
        entries.add(new Entry("Longest line",
                longestLineLength + " chars (line " + longestLineNumber + ")"));
        entries.add(new Entry("Average line",
                String.format(Locale.US, "%.1f chars", averageLineLength)));
        entries.add(new Entry("Tabs", String.valueOf(tabCount)));
        entries.add(new Entry("Line endings", lineEnding));
        entries.add(new Entry("Ends with newline", endsWithNewline ? "Yes" : "No"));
        entries.add(new Entry("Reading time", readingTimeMinutes() + " min"));
        if (todoCount > 0) {
            entries.add(new Entry("TODO / FIXME", String.valueOf(todoCount)));
        }
        return entries;
    }

    public static String formatBytes(int bytes) {
        if (bytes < 1024) {
            return bytes + " B";
        }
        if (bytes < 1024 * 1024) {
            return String.format(Locale.US, "%.1f KB", bytes / 1024.0);
        }
        return String.format(Locale.US, "%.2f MB", bytes / (1024.0 * 1024.0));
    }

    private static int utf8Length(String text) {
        try {
            return text.getBytes("UTF-8").length;
        } catch (UnsupportedEncodingException e) {
            return text.length();
        }
    }

    private static String detectLineEnding(String text) {
        boolean hasCrLf = text.contains("\r\n");
        boolean hasLf = text.replace("\r\n", "").contains("\n");
        boolean hasCr = text.replace("\r\n", "").contains("\r");
        if (hasCrLf && !hasLf && !hasCr) {
            return "CRLF";
        }
        if (hasLf && !hasCrLf && !hasCr) {
            return "LF";
        }
        if (hasCr && !hasCrLf && !hasLf) {
            return "CR";
        }
        if (!hasCrLf && !hasLf && !hasCr) {
            return "None";
        }
        return "Mixed";
    }

    private static int countOccurrences(String text, String needle) {
        int count = 0;
        int index = 0;
        while ((index = text.indexOf(needle, index)) >= 0) {
            count++;
            index += needle.length();
        }
        return count;
    }
}
