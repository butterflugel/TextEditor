public final class TextNavigation {

    private TextNavigation() {
    }

    public static int lineCount(String text) {
        String safeText = text == null ? "" : text;
        int count = 1;
        for (int i = 0; i < safeText.length(); i++) {
            if (safeText.charAt(i) == '\n') {
                count++;
            }
        }
        return count;
    }

    public static int lineStartOffset(String text, int line) {
        String safeText = text == null ? "" : text;
        int targetLine = Math.max(1, line);
        int currentLine = 1;
        int offset = 0;
        while (currentLine < targetLine) {
            int newline = safeText.indexOf('\n', offset);
            if (newline < 0) {
                return safeText.length();
            }
            offset = newline + 1;
            currentLine++;
        }
        return offset;
    }

    public static int lineEndOffset(String text, int line) {
        String safeText = text == null ? "" : text;
        int start = lineStartOffset(safeText, line);
        int newline = safeText.indexOf('\n', start);
        return newline < 0 ? safeText.length() : newline;
    }

    public static int offsetForLineColumn(String text, int line, int column) {
        String safeText = text == null ? "" : text;
        int safeLine = clamp(line, 1, lineCount(safeText));
        int start = lineStartOffset(safeText, safeLine);
        int end = lineEndOffset(safeText, safeLine);
        int safeColumn = Math.max(1, column);
        return Math.min(end, start + safeColumn - 1);
    }

    public static int lineForOffset(String text, int offset) {
        String safeText = text == null ? "" : text;
        int safeOffset = clamp(offset, 0, safeText.length());
        int line = 1;
        for (int i = 0; i < safeOffset; i++) {
            if (safeText.charAt(i) == '\n') {
                line++;
            }
        }
        return line;
    }

    public static int columnForOffset(String text, int offset) {
        String safeText = text == null ? "" : text;
        int safeOffset = clamp(offset, 0, safeText.length());
        int lineStart = safeText.lastIndexOf('\n', Math.max(0, safeOffset - 1));
        return safeOffset - lineStart;
    }

    public static int[] parseLineInput(String input) {
        if (input == null) {
            return null;
        }
        String value = input.trim();
        if (value.isEmpty()) {
            return null;
        }
        int separator = -1;
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c == ':' || c == ',' || c == ' ') {
                separator = i;
                break;
            }
        }
        try {
            if (separator < 0) {
                int line = Integer.parseInt(value);
                return line >= 1 ? new int[]{line, 1} : null;
            }
            String linePart = value.substring(0, separator).trim();
            String columnPart = value.substring(separator + 1).trim();
            if (linePart.isEmpty()) {
                return null;
            }
            int line = Integer.parseInt(linePart);
            int column = columnPart.isEmpty() ? 1 : Integer.parseInt(columnPart);
            if (line < 1 || column < 1) {
                return null;
            }
            return new int[]{line, column};
        } catch (NumberFormatException e) {
            return null;
        }
    }

    public static int[] wordRangeAtOffset(String text, int offset) {
        String safeText = text == null ? "" : text;
        if (safeText.isEmpty()) {
            return null;
        }
        int safeOffset = clamp(offset, 0, safeText.length());
        int probe = safeOffset;
        if (probe == safeText.length() || !isWordChar(safeText.charAt(probe))) {
            probe = safeOffset - 1;
        }
        if (probe < 0 || !isWordChar(safeText.charAt(probe))) {
            return null;
        }
        int start = probe;
        while (start > 0 && isWordChar(safeText.charAt(start - 1))) {
            start--;
        }
        int end = probe + 1;
        while (end < safeText.length() && isWordChar(safeText.charAt(end))) {
            end++;
        }
        return new int[]{start, end};
    }

    public static String wordAtOffset(String text, int offset) {
        int[] range = wordRangeAtOffset(text, offset);
        if (range == null) {
            return "";
        }
        return text.substring(range[0], range[1]);
    }

    private static boolean isWordChar(char c) {
        return Character.isLetterOrDigit(c) || c == '_' || c == '$';
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }
}
