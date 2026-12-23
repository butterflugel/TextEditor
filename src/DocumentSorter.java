import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public final class DocumentSorter {

    public static final class Options {
        public final boolean descending;
        public final boolean caseSensitive;
        public final boolean numeric;
        public final boolean removeDuplicates;
        public final boolean keepBlankLinesAtEnd;

        public Options(boolean descending, boolean caseSensitive, boolean numeric,
                       boolean removeDuplicates, boolean keepBlankLinesAtEnd) {
            this.descending = descending;
            this.caseSensitive = caseSensitive;
            this.numeric = numeric;
            this.removeDuplicates = removeDuplicates;
            this.keepBlankLinesAtEnd = keepBlankLinesAtEnd;
        }

        public static Options defaults() {
            return new Options(false, false, false, false, true);
        }
    }

    private DocumentSorter() {
    }

    public static String sortLines(String text, Options options) {
        String safeText = text == null ? "" : text;
        Options safeOptions = options == null ? Options.defaults() : options;
        boolean trailingNewline = safeText.endsWith("\n");
        String normalized = safeText.replace("\r\n", "\n").replace('\r', '\n');
        String[] rawLines = normalized.split("\n", -1);
        List<String> lines = new ArrayList<String>();
        int blankCount = 0;
        for (int i = 0; i < rawLines.length; i++) {
            String line = rawLines[i];
            if (i == rawLines.length - 1 && line.isEmpty() && trailingNewline) {
                continue;
            }
            if (safeOptions.keepBlankLinesAtEnd && line.trim().isEmpty()) {
                blankCount++;
            } else {
                lines.add(line);
            }
        }
        Collections.sort(lines, new Comparator<String>() {
            @Override
            public int compare(String left, String right) {
                int result = compareLines(left, right, safeOptions);
                return safeOptions.descending ? -result : result;
            }
        });
        if (safeOptions.removeDuplicates) {
            List<String> unique = new ArrayList<String>();
            Set<String> seen = new HashSet<String>();
            for (String line : lines) {
                String key = safeOptions.caseSensitive
                        ? line : line.toLowerCase(Locale.US);
                if (seen.add(key)) {
                    unique.add(line);
                }
            }
            lines = unique;
        }
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < lines.size(); i++) {
            if (i > 0) {
                out.append('\n');
            }
            out.append(lines.get(i));
        }
        for (int i = 0; i < blankCount; i++) {
            if (out.length() > 0) {
                out.append('\n');
            }
            out.append("");
        }
        if (trailingNewline && out.length() > 0
                && out.charAt(out.length() - 1) != '\n') {
            out.append('\n');
        }
        return out.toString();
    }

    private static int compareLines(String left, String right, Options options) {
        String a = left.trim();
        String b = right.trim();
        if (options.numeric) {
            Double numberA = leadingNumber(a);
            Double numberB = leadingNumber(b);
            if (numberA != null && numberB != null) {
                int byNumber = Double.compare(numberA, numberB);
                if (byNumber != 0) {
                    return byNumber;
                }
            } else if (numberA != null) {
                return -1;
            } else if (numberB != null) {
                return 1;
            }
        }
        int result = options.caseSensitive
                ? a.compareTo(b)
                : a.compareToIgnoreCase(b);
        if (result == 0) {
            result = left.compareTo(right);
        }
        return result;
    }

    private static Double leadingNumber(String value) {
        int end = 0;
        if (end < value.length() && (value.charAt(end) == '-'
                || value.charAt(end) == '+')) {
            end++;
        }
        boolean hasDigit = false;
        boolean hasDot = false;
        while (end < value.length()) {
            char c = value.charAt(end);
            if (Character.isDigit(c)) {
                hasDigit = true;
                end++;
            } else if (c == '.' && !hasDot) {
                hasDot = true;
                end++;
            } else {
                break;
            }
        }
        if (!hasDigit) {
            return null;
        }
        try {
            return Double.parseDouble(value.substring(0, end));
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
