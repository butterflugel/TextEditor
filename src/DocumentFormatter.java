import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public final class DocumentFormatter {

    public static final class Result {
        public final String text;
        public final boolean changed;
        public final String message;
        public final String error;

        Result(String text, boolean changed, String message, String error) {
            this.text = text;
            this.changed = changed;
            this.message = message;
            this.error = error;
        }

        public boolean hasError() {
            return error != null;
        }
    }

    private static final Set<String> VOID_TAGS = wordSet(
            "area base br col embed hr img input link meta param source track wbr");
    private static final Set<String> RAW_TAGS = wordSet(
            "pre textarea script style");
    private static final Set<String> BLOCK_TAGS = wordSet(
            "address article aside blockquote body dd div dl dt fieldset figcaption "
                    + "figure footer form h1 h2 h3 h4 h5 h6 head header hr html li main "
                    + "nav ol p pre section table tbody td tfoot th thead tr ul");
    private static final Set<String> SQL_CLAUSES = wordSet(
            "SELECT FROM WHERE GROUP ORDER HAVING LIMIT OFFSET INSERT UPDATE DELETE "
                    + "VALUES SET UNION INTERSECT EXCEPT CREATE ALTER DROP JOIN LEFT "
                    + "RIGHT INNER OUTER FULL CROSS ON AND OR RETURNING WINDOW FETCH");
    private static final Set<String> SQL_KEYWORDS = wordSet(
            "SELECT FROM WHERE GROUP BY ORDER HAVING LIMIT OFFSET INSERT INTO VALUES "
                    + "UPDATE SET DELETE CREATE TABLE VIEW INDEX DROP ALTER ADD COLUMN "
                    + "PRIMARY KEY FOREIGN REFERENCES NOT NULL UNIQUE CHECK DEFAULT AS ON "
                    + "JOIN LEFT RIGHT INNER OUTER FULL CROSS AND OR IN IS LIKE BETWEEN "
                    + "EXISTS CASE WHEN THEN ELSE END DISTINCT UNION ALL RETURNING");

    private DocumentFormatter() {
    }

    public static Result format(String text, DocKind kind) {
        return format(text, kind, 2, false);
    }

    public static Result format(String text, DocKind kind,
                                int indentSize, boolean useTabs) {
        String safeText = text == null ? "" : text;
        DocKind safeKind = kind == null ? DocKind.TEXT : kind;
        String unit = indentUnit(indentSize, useTabs);
        try {
            String formatted;
            String message = null;
            switch (safeKind) {
                case JSON: {
                    JsonParser parser = new JsonParser(safeText, unit);
                    formatted = parser.format();
                    if (parser.commentsRemoved) {
                        message = "Comments were removed";
                    }
                    break;
                }
                case HTML:
                case XML:
                    formatted = formatMarkup(safeText, unit);
                    break;
                case CSS:
                    formatted = formatCss(safeText, unit);
                    break;
                case SQL:
                    formatted = formatSql(safeText, unit);
                    break;
                case PYTHON:
                    formatted = formatPython(safeText, indentSize);
                    break;
                case RUBY:
                    formatted = formatRuby(safeText, unit);
                    break;
                case SHELL:
                    formatted = formatShell(safeText, unit);
                    break;
                case YAML:
                case TOML:
                case INI:
                    formatted = formatConfig(safeText, safeKind);
                    break;
                case CSV:
                    formatted = formatCsv(safeText);
                    break;
                case MARKDOWN:
                    formatted = formatMarkdown(safeText);
                    break;
                case TEXT:
                case LOG:
                case DIFF:
                    formatted = normalizePlain(safeText);
                    break;
                default:
                    formatted = formatBraceCode(safeText, safeKind, unit);
                    break;
            }
            formatted = ensureFinalNewline(formatted);
            return new Result(formatted, !formatted.equals(safeText), message, null);
        } catch (FormatException e) {
            return new Result(safeText, false, null, e.getMessage());
        }
    }

    private static String indentUnit(int indentSize, boolean useTabs) {
        if (useTabs) {
            return "\t";
        }
        int size = Math.max(1, Math.min(8, indentSize));
        StringBuilder unit = new StringBuilder();
        for (int i = 0; i < size; i++) {
            unit.append(' ');
        }
        return unit.toString();
    }

    private static String repeat(String unit, int count) {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < Math.max(0, count); i++) {
            out.append(unit);
        }
        return out.toString();
    }

    private static Set<String> wordSet(String words) {
        return new HashSet<String>(Arrays.asList(words.split(" ")));
    }

    private static List<String> splitLines(String text) {
        String normalized = text.replace("\r\n", "\n").replace('\r', '\n');
        return new ArrayList<String>(Arrays.asList(normalized.split("\n", -1)));
    }

    private static String joinLines(List<String> lines) {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < lines.size(); i++) {
            if (i > 0) {
                out.append('\n');
            }
            out.append(lines.get(i));
        }
        return out.toString();
    }

    private static String rtrim(String line) {
        int end = line.length();
        while (end > 0 && (line.charAt(end - 1) == ' '
                || line.charAt(end - 1) == '\t')) {
            end--;
        }
        return line.substring(0, end);
    }

    private static String ensureFinalNewline(String text) {
        if (text.isEmpty()) {
            return text;
        }
        return text.endsWith("\n") ? text : text + "\n";
    }

    private static List<String> collapseBlankLines(List<String> lines, int maxBlank) {
        List<String> out = new ArrayList<String>();
        int blank = 0;
        for (String line : lines) {
            if (line.trim().isEmpty()) {
                blank++;
                if (blank <= maxBlank && !out.isEmpty()) {
                    out.add("");
                }
            } else {
                blank = 0;
                out.add(line);
            }
        }
        while (!out.isEmpty() && out.get(out.size() - 1).isEmpty()) {
            out.remove(out.size() - 1);
        }
        return out;
    }

    private static String normalizePlain(String text) {
        List<String> lines = new ArrayList<String>();
        for (String line : splitLines(text)) {
            lines.add(rtrim(line));
        }
        return joinLines(collapseBlankLines(lines, 2));
    }

    private static String formatMarkdown(String text) {
        List<String> out = new ArrayList<String>();
        boolean inFence = false;
        for (String rawLine : splitLines(text)) {
            String line = rtrim(rawLine);
            String trimmed = line.trim();
            if (trimmed.startsWith("```") || trimmed.startsWith("~~~")) {
                if (!inFence && !out.isEmpty()
                        && !out.get(out.size() - 1).isEmpty()) {
                    out.add("");
                }
                out.add(line);
                inFence = !inFence;
                continue;
            }
            if (!inFence && isMarkdownHeading(trimmed)) {
                if (!out.isEmpty() && !out.get(out.size() - 1).isEmpty()) {
                    out.add("");
                }
                out.add(trimmed);
                out.add("");
                continue;
            }
            out.add(line);
        }
        return joinLines(collapseBlankLines(out, 2));
    }

    private static boolean isMarkdownHeading(String trimmed) {
        int hashes = 0;
        while (hashes < trimmed.length() && trimmed.charAt(hashes) == '#') {
            hashes++;
        }
        return hashes >= 1 && hashes <= 6 && hashes < trimmed.length()
                && trimmed.charAt(hashes) == ' ';
    }

    private static String formatPython(String text, int indentSize) {
        int size = Math.max(1, Math.min(8, indentSize));
        String spaces = repeat(" ", size);
        List<String> out = new ArrayList<String>();
        boolean inTriple = false;
        String tripleMarker = null;
        for (String rawLine : splitLines(text)) {
            String line = rtrim(rawLine);
            if (!inTriple) {
                int indentEnd = 0;
                StringBuilder indent = new StringBuilder();
                while (indentEnd < line.length()
                        && (line.charAt(indentEnd) == ' '
                        || line.charAt(indentEnd) == '\t')) {
                    indent.append(line.charAt(indentEnd) == '\t' ? spaces : " ");
                    indentEnd++;
                }
                line = indent.toString() + line.substring(indentEnd);
            }
            out.add(line);
            if (line.contains("\"\"\"") || line.contains("'''")) {
                String marker = line.contains("\"\"\"") ? "\"\"\"" : "'''";
                int count = countOccurrences(line, marker);
                if (!inTriple && count % 2 == 1) {
                    inTriple = true;
                    tripleMarker = marker;
                } else if (inTriple && marker.equals(tripleMarker)
                        && count % 2 == 1) {
                    inTriple = false;
                    tripleMarker = null;
                }
            }
        }
        return joinLines(collapseBlankLines(out, 2));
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

    private static String formatRuby(String text, String unit) {
        List<String> out = new ArrayList<String>();
        int depth = 0;
        for (String rawLine : splitLines(text)) {
            String trimmed = rtrim(rawLine).trim();
            if (trimmed.isEmpty()) {
                out.add("");
                continue;
            }
            String first = firstWord(trimmed);
            boolean dedent = first.equals("end") || first.equals("else")
                    || first.equals("elsif") || first.equals("rescue")
                    || first.equals("ensure") || first.equals("when");
            int lineDepth = dedent ? Math.max(0, depth - 1) : depth;
            out.add(repeat(unit, lineDepth) + trimmed);
            if (first.equals("def") || first.equals("class")
                    || first.equals("module") || first.equals("begin")
                    || first.equals("case") || trimmed.endsWith(" do")
                    || trimmed.endsWith(" do |") || containsDoBlock(trimmed)) {
                depth++;
            } else if ((first.equals("if") || first.equals("unless")
                    || first.equals("while") || first.equals("until")
                    || first.equals("for")) && !trimmed.contains(" then ")) {
                depth++;
            } else if (first.equals("end")) {
                depth = Math.max(0, depth - 1);
            }
        }
        return joinLines(collapseBlankLines(out, 2));
    }

    private static boolean containsDoBlock(String trimmed) {
        return trimmed.contains(" do |") && trimmed.endsWith("|");
    }

    private static String formatShell(String text, String unit) {
        List<String> out = new ArrayList<String>();
        int depth = 0;
        for (String rawLine : splitLines(text)) {
            String trimmed = rtrim(rawLine).trim();
            if (trimmed.isEmpty()) {
                out.add("");
                continue;
            }
            String first = firstWord(trimmed);
            boolean dedent = first.equals("fi") || first.equals("done")
                    || first.equals("esac") || first.equals("else")
                    || first.equals("elif") || trimmed.startsWith("}");
            int lineDepth = dedent ? Math.max(0, depth - 1) : depth;
            out.add(repeat(unit, lineDepth) + trimmed);
            if ((first.equals("if") || first.equals("for")
                    || first.equals("while") || first.equals("until")
                    || first.equals("case")) && !trimmed.contains("; fi")
                    && !trimmed.contains("; done") && !trimmed.contains("; esac")) {
                depth++;
            } else if (trimmed.endsWith("{") && !trimmed.startsWith("}")) {
                depth++;
            } else if (first.equals("fi") || first.equals("done")
                    || first.equals("esac") || trimmed.startsWith("}")) {
                depth = Math.max(0, depth - 1);
            }
        }
        return joinLines(collapseBlankLines(out, 2));
    }

    private static String firstWord(String trimmed) {
        int end = 0;
        while (end < trimmed.length()
                && (Character.isLetterOrDigit(trimmed.charAt(end))
                || trimmed.charAt(end) == '_')) {
            end++;
        }
        return trimmed.substring(0, end);
    }

    private static String formatConfig(String text, DocKind kind) {
        List<String> out = new ArrayList<String>();
        for (String rawLine : splitLines(text)) {
            String line = rtrim(rawLine);
            String trimmed = line.trim();
            if (trimmed.isEmpty() || trimmed.startsWith("#")
                    || trimmed.startsWith(";")) {
                out.add(trimmed.isEmpty() ? "" : line);
                continue;
            }
            if (trimmed.startsWith("[") && trimmed.contains("]")) {
                if (!out.isEmpty() && !out.get(out.size() - 1).isEmpty()) {
                    out.add("");
                }
                out.add(trimmed);
                continue;
            }
            int separator = configSeparator(trimmed);
            if (separator > 0) {
                String indent = line.substring(0, line.length() - trimmed.length());
                String key = trimmed.substring(0, separator).trim();
                String value = trimmed.substring(separator + 1).trim();
                char sep = trimmed.charAt(separator);
                if (kind == DocKind.YAML && sep == ':') {
                    out.add(indent + key + ":" + (value.isEmpty() ? "" : " " + value));
                } else {
                    out.add(indent + key + " " + sep + " " + value);
                }
            } else {
                out.add(line);
            }
        }
        return joinLines(collapseBlankLines(out, 2));
    }

    private static int configSeparator(String trimmed) {
        boolean inString = false;
        char quote = 0;
        for (int i = 0; i < trimmed.length(); i++) {
            char c = trimmed.charAt(i);
            if (inString) {
                if (c == quote && trimmed.charAt(i - 1) != '\\') {
                    inString = false;
                }
            } else if (c == '"' || c == '\'') {
                inString = true;
                quote = c;
            } else if (c == '=' || c == ':') {
                return i;
            }
        }
        return -1;
    }

    private static String formatCsv(String text) {
        char delimiter = detectDelimiter(text);
        List<List<String>> records = parseCsvRecords(text, delimiter);
        List<String> out = new ArrayList<String>();
        for (List<String> record : records) {
            StringBuilder line = new StringBuilder();
            for (int i = 0; i < record.size(); i++) {
                if (i > 0) {
                    line.append(delimiter);
                }
                line.append(csvCell(record.get(i).trim(), delimiter));
            }
            out.add(line.toString());
        }
        while (!out.isEmpty() && out.get(out.size() - 1).isEmpty()) {
            out.remove(out.size() - 1);
        }
        return joinLines(out);
    }

    private static char detectDelimiter(String text) {
        String firstLine = text;
        int newline = text.indexOf('\n');
        if (newline >= 0) {
            firstLine = text.substring(0, newline);
        }
        int commas = countOccurrences(firstLine, ",");
        int semis = countOccurrences(firstLine, ";");
        int tabs = countOccurrences(firstLine, "\t");
        if (tabs > commas && tabs > semis) {
            return '\t';
        }
        return semis > commas ? ';' : ',';
    }

    static List<List<String>> parseCsvRecords(String text, char delimiter) {
        List<List<String>> records = new ArrayList<List<String>>();
        List<String> record = new ArrayList<String>();
        StringBuilder cell = new StringBuilder();
        boolean inQuotes = false;
        String normalized = text.replace("\r\n", "\n").replace('\r', '\n');
        for (int i = 0; i < normalized.length(); i++) {
            char c = normalized.charAt(i);
            if (inQuotes) {
                if (c == '"') {
                    if (i + 1 < normalized.length()
                            && normalized.charAt(i + 1) == '"') {
                        cell.append('"');
                        i++;
                    } else {
                        inQuotes = false;
                    }
                } else {
                    cell.append(c);
                }
            } else if (c == '"' && cell.length() == 0) {
                inQuotes = true;
            } else if (c == delimiter) {
                record.add(cell.toString());
                cell.setLength(0);
            } else if (c == '\n') {
                record.add(cell.toString());
                cell.setLength(0);
                records.add(record);
                record = new ArrayList<String>();
            } else {
                cell.append(c);
            }
        }
        if (cell.length() > 0 || !record.isEmpty()) {
            record.add(cell.toString());
            records.add(record);
        }
        return records;
    }

    private static String csvCell(String value, char delimiter) {
        boolean needsQuotes = value.indexOf(delimiter) >= 0
                || value.indexOf('"') >= 0 || value.indexOf('\n') >= 0;
        if (!needsQuotes) {
            return value;
        }
        return "\"" + value.replace("\"", "\"\"") + "\"";
    }

    private static String formatSql(String text, String unit) {
        String split = splitSqlClauses(text);
        List<String> out = new ArrayList<String>();
        for (String rawLine : splitLines(split)) {
            String trimmed = rtrim(rawLine).trim();
            if (trimmed.isEmpty()) {
                out.add("");
                continue;
            }
            String upperFirst = firstWord(trimmed).toUpperCase(Locale.US);
            int depth = 1;
            if (SQL_CLAUSES.contains(upperFirst)
                    && !upperFirst.equals("AND") && !upperFirst.equals("OR")
                    && !upperFirst.equals("ON")) {
                depth = 0;
            }
            if (upperFirst.equals("JOIN") || upperFirst.equals("LEFT")
                    || upperFirst.equals("RIGHT") || upperFirst.equals("INNER")
                    || upperFirst.equals("OUTER") || upperFirst.equals("FULL")
                    || upperFirst.equals("CROSS")) {
                depth = 1;
            }
            out.add(repeat(unit, depth) + uppercaseSqlKeywords(trimmed));
        }
        return joinLines(collapseBlankLines(out, 1));
    }

    private static String splitSqlClauses(String text) {
        StringBuilder out = new StringBuilder();
        String lastWord = "";
        int i = 0;
        while (i < text.length()) {
            char c = text.charAt(i);
            if (c == '\'' || c == '"' || c == '`') {
                int end = scanQuoted(text, i);
                out.append(text, i, end);
                i = end;
            } else if (text.startsWith("--", i)) {
                int end = text.indexOf('\n', i);
                if (end < 0) {
                    end = text.length();
                }
                out.append(text, i, end);
                i = end;
            } else if (Character.isLetter(c)) {
                int end = i;
                while (end < text.length()
                        && (Character.isLetterOrDigit(text.charAt(end))
                        || text.charAt(end) == '_')) {
                    end++;
                }
                String word = text.substring(i, end);
                String upper = word.toUpperCase(Locale.US);
                boolean joinContinuation = upper.equals("JOIN")
                        && (lastWord.equals("LEFT") || lastWord.equals("RIGHT")
                        || lastWord.equals("INNER") || lastWord.equals("OUTER")
                        || lastWord.equals("FULL") || lastWord.equals("CROSS"));
                boolean outerContinuation = upper.equals("OUTER")
                        && (lastWord.equals("LEFT") || lastWord.equals("RIGHT")
                        || lastWord.equals("FULL"));
                if (SQL_CLAUSES.contains(upper) && out.length() > 0
                        && !joinContinuation && !outerContinuation) {
                    int last = out.length() - 1;
                    while (last >= 0 && (out.charAt(last) == ' '
                            || out.charAt(last) == '\t')) {
                        last--;
                    }
                    if (last >= 0 && out.charAt(last) != '\n'
                            && out.charAt(last) != '(') {
                        out.append('\n');
                    }
                }
                out.append(word);
                lastWord = upper;
                i = end;
            } else if (c == ';') {
                out.append(";\n\n");
                lastWord = "";
                i++;
                while (i < text.length() && (text.charAt(i) == ' '
                        || text.charAt(i) == '\t' || text.charAt(i) == '\n')) {
                    i++;
                }
            } else {
                out.append(c);
                i++;
            }
        }
        return out.toString();
    }

    private static String uppercaseSqlKeywords(String line) {
        StringBuilder out = new StringBuilder();
        int i = 0;
        while (i < line.length()) {
            char c = line.charAt(i);
            if (c == '\'' || c == '"' || c == '`') {
                int end = Math.min(scanQuoted(line, i), line.length());
                out.append(line, i, end);
                i = end;
            } else if (Character.isLetter(c)) {
                int end = i;
                while (end < line.length()
                        && (Character.isLetterOrDigit(line.charAt(end))
                        || line.charAt(end) == '_')) {
                    end++;
                }
                String word = line.substring(i, end);
                String upper = word.toUpperCase(Locale.US);
                out.append(SQL_KEYWORDS.contains(upper) ? upper : word);
                i = end;
            } else {
                out.append(c);
                i++;
            }
        }
        return out.toString();
    }

    private static int scanQuoted(String text, int start) {
        char quote = text.charAt(start);
        int i = start + 1;
        while (i < text.length()) {
            char c = text.charAt(i);
            if (c == '\\') {
                i += 2;
                continue;
            }
            if (c == quote) {
                if (quote == '\'' && i + 1 < text.length()
                        && text.charAt(i + 1) == '\'') {
                    i += 2;
                    continue;
                }
                return i + 1;
            }
            i++;
        }
        return text.length();
    }

    private static String formatCss(String text, String unit) {
        List<String> out = new ArrayList<String>();
        StringBuilder current = new StringBuilder();
        int depth = 0;
        int parenDepth = 0;
        int i = 0;
        while (i < text.length()) {
            char c = text.charAt(i);
            if (text.startsWith("/*", i)) {
                int close = text.indexOf("*/", i + 2);
                int end = close < 0 ? text.length() : close + 2;
                flushCssLine(out, current, depth, unit);
                out.add(repeat(unit, depth) + text.substring(i, end).trim());
                i = end;
            } else if (c == '"' || c == '\'') {
                int end = scanQuoted(text, i);
                current.append(text, i, end);
                i = end;
            } else if (c == '(') {
                parenDepth++;
                current.append(c);
                i++;
            } else if (c == ')') {
                parenDepth = Math.max(0, parenDepth - 1);
                current.append(c);
                i++;
            } else if (c == '{' && parenDepth == 0) {
                String selector = current.toString().trim();
                current.setLength(0);
                out.add(repeat(unit, depth) + selector + " {");
                depth++;
                i++;
            } else if (c == '}' && parenDepth == 0) {
                flushCssLine(out, current, depth, unit);
                depth = Math.max(0, depth - 1);
                out.add(repeat(unit, depth) + "}");
                i++;
            } else if (c == ';' && parenDepth == 0) {
                current.append(';');
                flushCssLine(out, current, depth, unit);
                i++;
            } else if (Character.isWhitespace(c)) {
                if (current.length() > 0
                        && current.charAt(current.length() - 1) != ' ') {
                    current.append(' ');
                }
                i++;
            } else {
                current.append(c);
                i++;
            }
        }
        flushCssLine(out, current, depth, unit);
        return joinLines(collapseBlankLines(out, 1));
    }

    private static void flushCssLine(List<String> out, StringBuilder current,
                                     int depth, String unit) {
        String line = current.toString().trim();
        current.setLength(0);
        if (!line.isEmpty()) {
            out.add(repeat(unit, depth) + line);
        }
    }

    private static String formatMarkup(String text, String unit) {
        List<String> fragments = splitMarkupFragments(text);
        List<String> out = new ArrayList<String>();
        int depth = 0;
        String rawTag = null;
        for (String fragment : fragments) {
            String trimmed = fragment.trim();
            if (trimmed.isEmpty()) {
                continue;
            }
            if (rawTag != null) {
                out.add(fragment);
                if (trimmed.toLowerCase(Locale.US).startsWith("</" + rawTag)) {
                    rawTag = null;
                    depth = Math.max(0, depth - 1);
                }
                continue;
            }
            String tagName = markupTagName(trimmed);
            boolean closing = trimmed.startsWith("</");
            boolean selfClosing = trimmed.endsWith("/>")
                    || VOID_TAGS.contains(tagName);
            boolean isTag = trimmed.startsWith("<");
            int lineDepth = closing ? Math.max(0, depth - 1) : depth;
            out.add(repeat(unit, lineDepth) + trimmed);
            if (isTag && !closing && !selfClosing && tagName != null
                    && !trimmed.startsWith("<!") && !trimmed.startsWith("<?")) {
                depth++;
                if (RAW_TAGS.contains(tagName)) {
                    rawTag = tagName;
                }
            } else if (closing) {
                depth = Math.max(0, depth - 1);
            }
        }
        return joinLines(out);
    }

    private static List<String> splitMarkupFragments(String text) {
        List<String> fragments = new ArrayList<String>();
        int i = 0;
        while (i < text.length()) {
            if (text.startsWith("<!--", i)) {
                int close = text.indexOf("-->", i + 4);
                int end = close < 0 ? text.length() : close + 3;
                fragments.add(text.substring(i, end));
                i = end;
            } else if (text.charAt(i) == '<') {
                int end = i + 1;
                char quote = 0;
                while (end < text.length()) {
                    char c = text.charAt(end);
                    if (quote != 0) {
                        if (c == quote) {
                            quote = 0;
                        }
                    } else if (c == '"' || c == '\'') {
                        quote = c;
                    } else if (c == '>') {
                        end++;
                        break;
                    }
                    end++;
                }
                String tag = text.substring(i, Math.min(end, text.length()));
                String name = markupTagName(tag.trim());
                if (BLOCK_TAGS.contains(name) || tag.trim().startsWith("<!")
                        || tag.trim().startsWith("<?")) {
                    fragments.add(tag);
                } else {
                    appendInlineFragment(fragments, tag);
                }
                i = end;
            } else {
                int end = text.indexOf('<', i);
                if (end < 0) {
                    end = text.length();
                }
                String chunk = text.substring(i, end);
                if (!chunk.trim().isEmpty()) {
                    appendInlineFragment(fragments, chunk.trim());
                }
                i = end;
            }
        }
        return fragments;
    }

    private static void appendInlineFragment(List<String> fragments, String piece) {
        if (fragments.isEmpty()) {
            fragments.add(piece);
            return;
        }
        String last = fragments.get(fragments.size() - 1).trim();
        String lastTag = markupTagName(last);
        if (BLOCK_TAGS.contains(lastTag) && last.startsWith("</")) {
            fragments.add(piece);
        } else {
            fragments.set(fragments.size() - 1,
                    fragments.get(fragments.size() - 1) + piece);
        }
    }

    private static String markupTagName(String trimmed) {
        if (!trimmed.startsWith("<")) {
            return null;
        }
        int i = 1;
        if (i < trimmed.length() && (trimmed.charAt(i) == '/'
                || trimmed.charAt(i) == '!' || trimmed.charAt(i) == '?')) {
            i++;
        }
        int start = i;
        while (i < trimmed.length()
                && (Character.isLetterOrDigit(trimmed.charAt(i))
                || trimmed.charAt(i) == '-' || trimmed.charAt(i) == '_'
                || trimmed.charAt(i) == ':')) {
            i++;
        }
        if (i == start) {
            return null;
        }
        return trimmed.substring(start, i).toLowerCase(Locale.US);
    }

    private static String formatBraceCode(String text, DocKind kind, String unit) {
        List<String> out = new ArrayList<String>();
        CodeState state = new CodeState();
        int braceDepth = 0;
        int parenDepth = 0;
        int bracketDepth = 0;
        for (String rawLine : splitLines(text)) {
            String line = rtrim(rawLine);
            String trimmed = line.trim();
            if (trimmed.isEmpty()) {
                out.add(state.inBlockComment || state.inTemplate ? line : "");
                continue;
            }
            if (state.inBlockComment || state.inTemplate || state.inTriple) {
                out.add(line);
                CodeDelta delta = scanCodeLine(line, kind, state);
                braceDepth = Math.max(0, braceDepth + delta.braces);
                parenDepth = Math.max(0, parenDepth + delta.parens);
                bracketDepth = Math.max(0, bracketDepth + delta.brackets);
                continue;
            }
            if ((kind == DocKind.C || kind == DocKind.CPP)
                    && trimmed.startsWith("#")) {
                out.add(trimmed);
                continue;
            }
            int depth = braceDepth;
            if (parenDepth > 0 || bracketDepth > 0) {
                depth++;
            }
            if (trimmed.startsWith("}") || trimmed.startsWith("]")
                    || trimmed.startsWith(")")) {
                depth = Math.max(0, depth - 1);
            }
            String first = firstWord(trimmed);
            if ((first.equals("case") || first.equals("default"))
                    && trimmed.contains(":")) {
                depth = Math.max(0, braceDepth - 1);
            }
            if ((trimmed.equals("public:") || trimmed.equals("private:")
                    || trimmed.equals("protected:"))
                    && (kind == DocKind.CPP || kind == DocKind.C)) {
                depth = Math.max(0, braceDepth - 1);
            }
            if (trimmed.startsWith(".") && braceDepth > 0) {
                depth = braceDepth + 1;
            }
            out.add(repeat(unit, depth) + trimmed);
            CodeDelta delta = scanCodeLine(trimmed, kind, state);
            braceDepth = Math.max(0, braceDepth + delta.braces);
            parenDepth = Math.max(0, parenDepth + delta.parens);
            bracketDepth = Math.max(0, bracketDepth + delta.brackets);
        }
        return joinLines(collapseBlankLines(out, 2));
    }

    private static final class CodeState {
        boolean inBlockComment;
        boolean inTemplate;
        boolean inTriple;
        String tripleMarker;
    }

    private static final class CodeDelta {
        int braces;
        int parens;
        int brackets;
    }

    private static CodeDelta scanCodeLine(String line, DocKind kind, CodeState state) {
        CodeDelta delta = new CodeDelta();
        int i = 0;
        while (i < line.length()) {
            if (state.inBlockComment) {
                int close = line.indexOf("*/", i);
                if (close < 0) {
                    return delta;
                }
                state.inBlockComment = false;
                i = close + 2;
                continue;
            }
            if (state.inTemplate) {
                int close = line.indexOf('`', i);
                if (close < 0) {
                    return delta;
                }
                state.inTemplate = false;
                i = close + 1;
                continue;
            }
            if (state.inTriple) {
                int close = line.indexOf(state.tripleMarker, i);
                if (close < 0) {
                    return delta;
                }
                state.inTriple = false;
                state.tripleMarker = null;
                i = close + 3;
                continue;
            }
            if (line.startsWith("//", i)) {
                return delta;
            }
            if (line.startsWith("/*", i)) {
                state.inBlockComment = true;
                i += 2;
                continue;
            }
            if (kind == DocKind.PHP && line.charAt(i) == '#') {
                return delta;
            }
            if (line.startsWith("\"\"\"", i) || line.startsWith("'''", i)) {
                String marker = line.substring(i, i + 3);
                int close = line.indexOf(marker, i + 3);
                if (close < 0) {
                    state.inTriple = true;
                    state.tripleMarker = marker;
                    return delta;
                }
                i = close + 3;
                continue;
            }
            char c = line.charAt(i);
            if (c == '"' || c == '\'') {
                i = Math.min(scanQuoted(line, i), line.length());
                continue;
            }
            if (c == '`') {
                int close = line.indexOf('`', i + 1);
                if (close < 0) {
                    state.inTemplate = true;
                    return delta;
                }
                i = close + 1;
                continue;
            }
            if (c == '{') {
                delta.braces++;
            } else if (c == '}') {
                delta.braces--;
            } else if (c == '(') {
                delta.parens++;
            } else if (c == ')') {
                delta.parens--;
            } else if (c == '[') {
                delta.brackets++;
            } else if (c == ']') {
                delta.brackets--;
            }
            i++;
        }
        return delta;
    }

    private static final class FormatException extends Exception {
        private static final long serialVersionUID = 1L;

        FormatException(String message) {
            super(message);
        }
    }

    private static final class JsonParser {
        private final String text;
        private final String unit;
        private int pos;
        boolean commentsRemoved;

        JsonParser(String text, String unit) {
            this.text = text;
            this.unit = unit;
        }

        String format() throws FormatException {
            skipWhitespace();
            if (pos >= text.length()) {
                return "";
            }
            String value = parseValue(0);
            skipWhitespace();
            if (pos < text.length()) {
                throw error("Unexpected content after JSON value");
            }
            return value;
        }

        private FormatException error(String message) {
            int line = 1;
            int column = 1;
            for (int i = 0; i < Math.min(pos, text.length()); i++) {
                if (text.charAt(i) == '\n') {
                    line++;
                    column = 1;
                } else {
                    column++;
                }
            }
            return new FormatException(message + " at line " + line
                    + ", column " + column);
        }

        private void skipWhitespace() {
            while (pos < text.length()) {
                char c = text.charAt(pos);
                if (Character.isWhitespace(c)) {
                    pos++;
                } else if (text.startsWith("//", pos)) {
                    commentsRemoved = true;
                    int end = text.indexOf('\n', pos);
                    pos = end < 0 ? text.length() : end;
                } else if (text.startsWith("/*", pos)) {
                    commentsRemoved = true;
                    int close = text.indexOf("*/", pos + 2);
                    pos = close < 0 ? text.length() : close + 2;
                } else {
                    break;
                }
            }
        }

        private char peek() throws FormatException {
            skipWhitespace();
            if (pos >= text.length()) {
                throw error("Unexpected end of JSON");
            }
            return text.charAt(pos);
        }

        private String parseValue(int depth) throws FormatException {
            char c = peek();
            if (c == '{') {
                return parseObject(depth);
            }
            if (c == '[') {
                return parseArray(depth);
            }
            if (c == '"' || c == '\'') {
                return encodeString(parseString());
            }
            if (c == '-' || Character.isDigit(c) || c == '+' || c == '.') {
                return parseNumber();
            }
            String word = parseWord();
            if (word.equals("true") || word.equals("false")
                    || word.equals("null")) {
                return word;
            }
            if (word.equals("undefined")) {
                return "null";
            }
            throw error("Unexpected token: " + word);
        }

        private String parseObject(int depth) throws FormatException {
            pos++;
            skipWhitespace();
            if (pos < text.length() && text.charAt(pos) == '}') {
                pos++;
                return "{}";
            }
            StringBuilder out = new StringBuilder();
            out.append("{\n");
            boolean first = true;
            while (true) {
                skipWhitespace();
                if (pos >= text.length()) {
                    throw error("Unclosed object");
                }
                if (text.charAt(pos) == '}') {
                    pos++;
                    break;
                }
                String key;
                char c = text.charAt(pos);
                if (c == '"' || c == '\'') {
                    key = parseString();
                } else {
                    key = parseWord();
                    if (key.isEmpty()) {
                        throw error("Expected object key");
                    }
                }
                skipWhitespace();
                if (pos >= text.length() || text.charAt(pos) != ':') {
                    throw error("Expected colon after object key");
                }
                pos++;
                String value = parseValue(depth + 1);
                if (!first) {
                    out.append(",\n");
                }
                first = false;
                out.append(repeat(unit, depth + 1));
                out.append(encodeString(key)).append(": ").append(value);
                skipWhitespace();
                if (pos < text.length() && text.charAt(pos) == ',') {
                    pos++;
                    continue;
                }
                if (pos < text.length() && text.charAt(pos) == '}') {
                    pos++;
                    break;
                }
                throw error("Expected comma or closing brace");
            }
            out.append('\n').append(repeat(unit, depth)).append('}');
            return out.toString();
        }

        private String parseArray(int depth) throws FormatException {
            pos++;
            skipWhitespace();
            if (pos < text.length() && text.charAt(pos) == ']') {
                pos++;
                return "[]";
            }
            StringBuilder out = new StringBuilder();
            out.append("[\n");
            boolean first = true;
            while (true) {
                skipWhitespace();
                if (pos >= text.length()) {
                    throw error("Unclosed array");
                }
                if (text.charAt(pos) == ']') {
                    pos++;
                    break;
                }
                String value = parseValue(depth + 1);
                if (!first) {
                    out.append(",\n");
                }
                first = false;
                out.append(repeat(unit, depth + 1)).append(value);
                skipWhitespace();
                if (pos < text.length() && text.charAt(pos) == ',') {
                    pos++;
                    continue;
                }
                if (pos < text.length() && text.charAt(pos) == ']') {
                    pos++;
                    break;
                }
                throw error("Expected comma or closing bracket");
            }
            out.append('\n').append(repeat(unit, depth)).append(']');
            return out.toString();
        }

        private String parseString() throws FormatException {
            char quote = text.charAt(pos);
            pos++;
            StringBuilder out = new StringBuilder();
            while (pos < text.length()) {
                char c = text.charAt(pos++);
                if (c == quote) {
                    return out.toString();
                }
                if (c == '\n') {
                    throw error("Unterminated string");
                }
                if (c == '\\') {
                    if (pos >= text.length()) {
                        throw error("Unterminated escape");
                    }
                    char esc = text.charAt(pos++);
                    switch (esc) {
                        case 'n':
                            out.append('\n');
                            break;
                        case 't':
                            out.append('\t');
                            break;
                        case 'r':
                            out.append('\r');
                            break;
                        case 'b':
                            out.append('\b');
                            break;
                        case 'f':
                            out.append('\f');
                            break;
                        case 'u':
                            if (pos + 4 > text.length()) {
                                throw error("Invalid unicode escape");
                            }
                            try {
                                out.append((char) Integer.parseInt(
                                        text.substring(pos, pos + 4), 16));
                            } catch (NumberFormatException e) {
                                throw error("Invalid unicode escape");
                            }
                            pos += 4;
                            break;
                        default:
                            out.append(esc);
                            break;
                    }
                } else {
                    out.append(c);
                }
            }
            throw error("Unterminated string");
        }

        private String parseWord() {
            skipWhitespace();
            int start = pos;
            while (pos < text.length()
                    && (Character.isLetterOrDigit(text.charAt(pos))
                    || text.charAt(pos) == '_' || text.charAt(pos) == '$')) {
                pos++;
            }
            return text.substring(start, pos);
        }

        private String parseNumber() throws FormatException {
            int start = pos;
            if (text.startsWith("0x", pos) || text.startsWith("0X", pos)) {
                pos += 2;
                while (pos < text.length()
                        && Character.digit(text.charAt(pos), 16) >= 0) {
                    pos++;
                }
                return text.substring(start, pos);
            }
            while (pos < text.length()) {
                char c = text.charAt(pos);
                if (Character.isDigit(c) || c == '.' || c == 'e' || c == 'E'
                        || c == '+' || c == '-') {
                    pos++;
                } else {
                    break;
                }
            }
            String number = text.substring(start, pos);
            try {
                Double.parseDouble(number);
            } catch (NumberFormatException e) {
                throw error("Invalid number: " + number);
            }
            return number;
        }

        private String encodeString(String value) {
            StringBuilder out = new StringBuilder();
            out.append('"');
            for (int i = 0; i < value.length(); i++) {
                char c = value.charAt(i);
                switch (c) {
                    case '"':
                        out.append("\\\"");
                        break;
                    case '\\':
                        out.append("\\\\");
                        break;
                    case '\n':
                        out.append("\\n");
                        break;
                    case '\t':
                        out.append("\\t");
                        break;
                    case '\r':
                        out.append("\\r");
                        break;
                    case '\b':
                        out.append("\\b");
                        break;
                    case '\f':
                        out.append("\\f");
                        break;
                    default:
                        if (c < 0x20) {
                            out.append(String.format(Locale.US, "\\u%04x", (int) c));
                        } else {
                            out.append(c);
                        }
                        break;
                }
            }
            out.append('"');
            return out.toString();
        }
    }
}
