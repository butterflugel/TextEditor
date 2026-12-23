import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class OutlineParser {

    public enum ItemKind {
        HEADING,
        CLASS,
        FUNCTION,
        SECTION,
        KEY,
        SELECTOR,
        TARGET,
        TAG,
        COLUMN,
        FILE,
        HUNK,
        ERROR
    }

    public static final class Item {
        public final String title;
        public final int level;
        public final int offset;
        public final int line;
        public final ItemKind kind;

        public Item(String title, int level, int offset, int line, ItemKind kind) {
            this.title = title;
            this.level = level;
            this.offset = offset;
            this.line = line;
            this.kind = kind;
        }
    }

    private static final int MAX_ITEMS = 1000;
    private static final int MAX_LINE_SCAN = 600;

    private static final Pattern HTML_HEADING = Pattern.compile(
            "<h([1-6])[^>]*>(.*?)</h\\1>", Pattern.CASE_INSENSITIVE);
    private static final Pattern HTML_TITLE = Pattern.compile(
            "<title[^>]*>(.*?)</title>", Pattern.CASE_INSENSITIVE);
    private static final Pattern CLASS_LIKE = Pattern.compile(
            "\\b(class|interface|enum|record|trait|struct|module|namespace|object|"
                    + "protocol|extension|impl)\\s+([A-Za-z_$][A-Za-z0-9_$]*)");
    private static final Pattern FUNCTION_WORD = Pattern.compile(
            "\\b(function|func|fn|def|sub)\\s+([A-Za-z_$][A-Za-z0-9_$]*)");
    private static final Pattern JS_ARROW = Pattern.compile(
            "\\b(const|let|var)\\s+([A-Za-z_$][A-Za-z0-9_$]*)\\s*=\\s*"
                    + "(async\\s*)?(\\([^)]*\\)|[A-Za-z_$][A-Za-z0-9_$]*)\\s*=>");
    private static final Pattern METHOD_LIKE = Pattern.compile(
            "^([A-Za-z_$][A-Za-z0-9_$<>\\[\\].,? ]*?)\\s+"
                    + "([A-Za-z_$][A-Za-z0-9_$]*)\\s*\\([^)]*\\)\\s*"
                    + "(throws\\s+[A-Za-z0-9_$, ]+)?\\{?\\s*$");
    private static final Pattern SQL_CREATE = Pattern.compile(
            "(?i)\\bcreate\\s+(or\\s+replace\\s+)?"
                    + "(table|view|index|function|procedure|trigger|schema|database)"
                    + "\\s+(if\\s+not\\s+exists\\s+)?([A-Za-z0-9_$.\"`]+)");
    private static final Pattern SHELL_FUNCTION = Pattern.compile(
            "^([A-Za-z_][A-Za-z0-9_]*)\\s*\\(\\s*\\)\\s*\\{");
    private static final Pattern TAG_NAME = Pattern.compile(
            "^<([A-Za-z][A-Za-z0-9_.:-]*)");

    private OutlineParser() {
    }

    public static List<Item> parse(String text, DocKind kind) {
        String safeText = text == null ? "" : text;
        DocKind safeKind = kind == null ? DocKind.TEXT : kind;
        List<Item> items = new ArrayList<Item>();
        List<String> lines = splitLines(safeText);
        List<Integer> offsets = lineOffsets(safeText);
        switch (safeKind) {
            case MARKDOWN:
                parseMarkdown(lines, offsets, items);
                break;
            case HTML:
                parseHtml(lines, offsets, items);
                break;
            case XML:
                parseXml(lines, offsets, items);
                break;
            case CSS:
                parseCss(lines, offsets, items);
                break;
            case JSON:
                parseJson(lines, offsets, items);
                break;
            case YAML:
                parseYaml(lines, offsets, items);
                break;
            case TOML:
            case INI:
                parseConfig(lines, offsets, items);
                break;
            case CSV:
                parseCsv(lines, offsets, items);
                break;
            case DOCKER:
                parseDocker(lines, offsets, items);
                break;
            case MAKE:
                parseMake(lines, offsets, items);
                break;
            case DIFF:
                parseDiff(lines, offsets, items);
                break;
            case LOG:
                parseLog(lines, offsets, items);
                break;
            case TEXT:
                break;
            default:
                parseCode(lines, offsets, items, safeKind);
                break;
        }
        return items;
    }

    private static void add(List<Item> items, String title, int level,
                            int offset, int line, ItemKind kind) {
        if (items.size() >= MAX_ITEMS) {
            return;
        }
        String cleanTitle = title == null ? "" : title.trim();
        if (cleanTitle.isEmpty()) {
            return;
        }
        if (cleanTitle.length() > 120) {
            cleanTitle = cleanTitle.substring(0, 120).trim();
        }
        items.add(new Item(cleanTitle, Math.max(0, Math.min(8, level)),
                Math.max(0, offset), Math.max(1, line), kind));
    }

    private static List<String> splitLines(String text) {
        List<String> lines = new ArrayList<String>();
        int start = 0;
        for (int i = 0; i < text.length(); i++) {
            if (text.charAt(i) == '\n') {
                lines.add(text.substring(start, i));
                start = i + 1;
            }
        }
        lines.add(text.substring(start));
        return lines;
    }

    private static List<Integer> lineOffsets(String text) {
        List<Integer> offsets = new ArrayList<Integer>();
        offsets.add(0);
        for (int i = 0; i < text.length(); i++) {
            if (text.charAt(i) == '\n' && i + 1 <= text.length()) {
                offsets.add(i + 1);
            }
        }
        return offsets;
    }

    private static String scanLine(String line) {
        return line.length() > MAX_LINE_SCAN ? line.substring(0, MAX_LINE_SCAN) : line;
    }

    private static int indentOf(String line) {
        int indent = 0;
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (c == ' ') {
                indent++;
            } else if (c == '\t') {
                indent += 4;
            } else {
                break;
            }
        }
        return indent;
    }

    private static void parseMarkdown(List<String> lines, List<Integer> offsets,
                                      List<Item> items) {
        boolean inFence = false;
        for (int i = 0; i < lines.size(); i++) {
            String line = lines.get(i);
            String trimmed = line.trim();
            if (trimmed.startsWith("```") || trimmed.startsWith("~~~")) {
                inFence = !inFence;
                continue;
            }
            if (inFence) {
                continue;
            }
            int hashes = 0;
            while (hashes < trimmed.length() && trimmed.charAt(hashes) == '#') {
                hashes++;
            }
            if (hashes >= 1 && hashes <= 6 && hashes < trimmed.length()
                    && trimmed.charAt(hashes) == ' ') {
                String title = stripMarkdown(trimmed.substring(hashes + 1));
                add(items, title, hashes - 1, offsets.get(i), i + 1, ItemKind.HEADING);
                continue;
            }
            if (i > 0 && (isSetext(trimmed, '=') || isSetext(trimmed, '-'))) {
                String previous = lines.get(i - 1).trim();
                if (!previous.isEmpty() && !previous.startsWith("#")
                        && !previous.startsWith("- ") && !previous.startsWith("* ")) {
                    add(items, stripMarkdown(previous), trimmed.charAt(0) == '=' ? 0 : 1,
                            offsets.get(i - 1), i, ItemKind.HEADING);
                }
            }
        }
    }

    private static boolean isSetext(String trimmed, char marker) {
        if (trimmed.length() < 2) {
            return false;
        }
        for (int i = 0; i < trimmed.length(); i++) {
            if (trimmed.charAt(i) != marker) {
                return false;
            }
        }
        return true;
    }

    private static String stripMarkdown(String value) {
        String title = value.trim();
        while (title.endsWith("#")) {
            title = title.substring(0, title.length() - 1).trim();
        }
        title = title.replace("**", "").replace("__", "")
                .replace("`", "").replace("*", "");
        return title.trim();
    }

    private static void parseHtml(List<String> lines, List<Integer> offsets,
                                  List<Item> items) {
        for (int i = 0; i < lines.size(); i++) {
            String line = scanLine(lines.get(i));
            Matcher titleMatcher = HTML_TITLE.matcher(line);
            if (titleMatcher.find()) {
                add(items, stripTags(titleMatcher.group(1)), 0,
                        offsets.get(i) + titleMatcher.start(), i + 1, ItemKind.HEADING);
            }
            Matcher matcher = HTML_HEADING.matcher(line);
            while (matcher.find()) {
                int level = Integer.parseInt(matcher.group(1)) - 1;
                add(items, stripTags(matcher.group(2)), level,
                        offsets.get(i) + matcher.start(), i + 1, ItemKind.HEADING);
            }
        }
    }

    private static String stripTags(String value) {
        StringBuilder out = new StringBuilder();
        boolean inTag = false;
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c == '<') {
                inTag = true;
            } else if (c == '>') {
                inTag = false;
            } else if (!inTag) {
                out.append(c);
            }
        }
        return out.toString().replace("&amp;", "&").replace("&lt;", "<")
                .replace("&gt;", ">").replace("&quot;", "\"")
                .replace("&#39;", "'").trim();
    }

    private static void parseXml(List<String> lines, List<Integer> offsets,
                                 List<Item> items) {
        int depth = 0;
        for (int i = 0; i < lines.size(); i++) {
            String trimmed = scanLine(lines.get(i)).trim();
            if (trimmed.startsWith("</")) {
                depth = Math.max(0, depth - 1);
                continue;
            }
            if (trimmed.startsWith("<?") || trimmed.startsWith("<!")
                    || !trimmed.startsWith("<")) {
                continue;
            }
            Matcher matcher = TAG_NAME.matcher(trimmed);
            if (matcher.find()) {
                String title = matcher.group(1);
                String id = attributeValue(trimmed, "id");
                String name = attributeValue(trimmed, "name");
                if (id != null) {
                    title = title + " #" + id;
                } else if (name != null) {
                    title = title + " " + name;
                }
                if (depth <= 3) {
                    add(items, title, depth, offsets.get(i), i + 1, ItemKind.TAG);
                }
                if (!trimmed.endsWith("/>") && !trimmed.contains("</" + matcher.group(1) + ">")) {
                    depth++;
                }
            }
        }
    }

    private static String attributeValue(String line, String attribute) {
        String needle = attribute + "=\"";
        int start = line.indexOf(needle);
        if (start < 0) {
            needle = attribute + "='";
            start = line.indexOf(needle);
        }
        if (start < 0) {
            return null;
        }
        int valueStart = start + needle.length();
        char quote = needle.charAt(needle.length() - 1);
        int end = line.indexOf(quote, valueStart);
        return end > valueStart ? line.substring(valueStart, end) : null;
    }

    private static void parseCss(List<String> lines, List<Integer> offsets,
                                 List<Item> items) {
        int depth = 0;
        StringBuilder pending = new StringBuilder();
        int pendingLine = 0;
        int pendingOffset = 0;
        for (int i = 0; i < lines.size(); i++) {
            String line = scanLine(lines.get(i));
            String trimmed = line.trim();
            if (depth == 0 && !trimmed.isEmpty() && !trimmed.startsWith("/*")) {
                if (pending.length() == 0) {
                    pendingLine = i;
                    pendingOffset = offsets.get(i);
                }
                if (pending.length() > 0) {
                    pending.append(' ');
                }
                pending.append(trimmed);
            }
            for (int j = 0; j < line.length(); j++) {
                char c = line.charAt(j);
                if (c == '{') {
                    if (depth == 0 && pending.length() > 0) {
                        String selector = pending.toString();
                        int brace = selector.indexOf('{');
                        if (brace >= 0) {
                            selector = selector.substring(0, brace).trim();
                        }
                        add(items, selector, selector.startsWith("@") ? 0 : 1,
                                pendingOffset, pendingLine + 1, ItemKind.SELECTOR);
                        pending.setLength(0);
                    }
                    depth++;
                } else if (c == '}') {
                    depth = Math.max(0, depth - 1);
                    if (depth == 0) {
                        pending.setLength(0);
                    }
                }
            }
            if (depth == 0 && trimmed.endsWith(";")) {
                pending.setLength(0);
            }
        }
    }

    private static void parseJson(List<String> lines, List<Integer> offsets,
                                  List<Item> items) {
        int depth = 0;
        for (int i = 0; i < lines.size(); i++) {
            String line = scanLine(lines.get(i));
            String trimmed = line.trim();
            if (depth <= 3 && trimmed.startsWith("\"")) {
                int close = findClosingQuote(trimmed, 0);
                if (close > 1) {
                    int colon = trimmed.indexOf(':', close);
                    if (colon > close) {
                        add(items, trimmed.substring(1, close), Math.max(0, depth - 1),
                                offsets.get(i), i + 1, ItemKind.KEY);
                    }
                }
            }
            depth += braceDelta(line);
            if (depth < 0) {
                depth = 0;
            }
        }
    }

    private static int findClosingQuote(String value, int start) {
        for (int i = start + 1; i < value.length(); i++) {
            if (value.charAt(i) == '"' && value.charAt(i - 1) != '\\') {
                return i;
            }
        }
        return -1;
    }

    private static int braceDelta(String line) {
        int delta = 0;
        boolean inString = false;
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (c == '"' && (i == 0 || line.charAt(i - 1) != '\\')) {
                inString = !inString;
            } else if (!inString && (c == '{' || c == '[')) {
                delta++;
            } else if (!inString && (c == '}' || c == ']')) {
                delta--;
            }
        }
        return delta;
    }

    private static void parseYaml(List<String> lines, List<Integer> offsets,
                                  List<Item> items) {
        for (int i = 0; i < lines.size(); i++) {
            String line = scanLine(lines.get(i));
            String trimmed = line.trim();
            if (trimmed.isEmpty() || trimmed.startsWith("#")
                    || trimmed.startsWith("- ")) {
                continue;
            }
            int colon = trimmed.indexOf(':');
            if (colon > 0 && (colon + 1 == trimmed.length()
                    || trimmed.charAt(colon + 1) == ' ')) {
                String key = trimmed.substring(0, colon).trim();
                if (key.length() <= 80 && !key.contains(" ")) {
                    int level = Math.min(4, indentOf(line) / 2);
                    add(items, key, level, offsets.get(i), i + 1, ItemKind.KEY);
                }
            }
        }
    }

    private static void parseConfig(List<String> lines, List<Integer> offsets,
                                    List<Item> items) {
        boolean inSection = false;
        for (int i = 0; i < lines.size(); i++) {
            String trimmed = scanLine(lines.get(i)).trim();
            if (trimmed.isEmpty() || trimmed.startsWith("#")
                    || trimmed.startsWith(";")) {
                continue;
            }
            if (trimmed.startsWith("[") && trimmed.contains("]")) {
                String section = trimmed.substring(1, trimmed.indexOf(']')).trim();
                add(items, section, 0, offsets.get(i), i + 1, ItemKind.SECTION);
                inSection = true;
                continue;
            }
            int equals = trimmed.indexOf('=');
            int colon = trimmed.indexOf(':');
            int separator = equals > 0 ? equals : colon;
            if (separator > 0) {
                String key = trimmed.substring(0, separator).trim();
                if (key.length() <= 80) {
                    add(items, key, inSection ? 1 : 0,
                            offsets.get(i), i + 1, ItemKind.KEY);
                }
            }
        }
    }

    private static void parseCsv(List<String> lines, List<Integer> offsets,
                                 List<Item> items) {
        if (lines.isEmpty()) {
            return;
        }
        String header = lines.get(0);
        char delimiter = ',';
        if (header.indexOf('\t') >= 0) {
            delimiter = '\t';
        } else if (header.indexOf(';') > header.indexOf(',')) {
            delimiter = ';';
        }
        int start = 0;
        boolean inQuotes = false;
        for (int i = 0; i <= header.length(); i++) {
            if (i < header.length() && header.charAt(i) == '"') {
                inQuotes = !inQuotes;
            }
            if (i == header.length() || (!inQuotes && header.charAt(i) == delimiter)) {
                String title = header.substring(start, i).trim()
                        .replace("\"", "");
                add(items, title, 0, offsets.get(0) + start, 1, ItemKind.COLUMN);
                start = i + 1;
            }
        }
    }

    private static void parseDocker(List<String> lines, List<Integer> offsets,
                                    List<Item> items) {
        for (int i = 0; i < lines.size(); i++) {
            String trimmed = scanLine(lines.get(i)).trim();
            String upper = trimmed.toUpperCase(Locale.US);
            if (upper.startsWith("FROM ")) {
                String title = trimmed;
                int asIndex = upper.indexOf(" AS ");
                if (asIndex > 0) {
                    title = trimmed.substring(asIndex + 4).trim()
                            + " (" + trimmed.substring(5, asIndex).trim() + ")";
                }
                add(items, title, 0, offsets.get(i), i + 1, ItemKind.SECTION);
            }
        }
    }

    private static void parseMake(List<String> lines, List<Integer> offsets,
                                  List<Item> items) {
        for (int i = 0; i < lines.size(); i++) {
            String line = scanLine(lines.get(i));
            if (line.startsWith("\t") || line.trim().isEmpty()
                    || line.trim().startsWith("#")) {
                continue;
            }
            int colon = line.indexOf(':');
            int equals = line.indexOf('=');
            if (colon > 0 && (equals < 0 || colon < equals)
                    && !line.substring(0, colon).contains(" ")) {
                String target = line.substring(0, colon).trim();
                if (!target.startsWith(".")) {
                    add(items, target, 0, offsets.get(i), i + 1, ItemKind.TARGET);
                }
            }
        }
    }

    private static void parseDiff(List<String> lines, List<Integer> offsets,
                                  List<Item> items) {
        for (int i = 0; i < lines.size(); i++) {
            String line = scanLine(lines.get(i));
            if (line.startsWith("diff --git ")) {
                add(items, line.substring(11).trim(), 0,
                        offsets.get(i), i + 1, ItemKind.FILE);
            } else if (line.startsWith("+++ ")) {
                add(items, line.substring(4).trim(), 0,
                        offsets.get(i), i + 1, ItemKind.FILE);
            } else if (line.startsWith("@@")) {
                add(items, line.trim(), 1, offsets.get(i), i + 1, ItemKind.HUNK);
            }
        }
    }

    private static void parseLog(List<String> lines, List<Integer> offsets,
                                 List<Item> items) {
        for (int i = 0; i < lines.size(); i++) {
            String line = scanLine(lines.get(i));
            String upper = line.toUpperCase(Locale.US);
            if (upper.contains("ERROR") || upper.contains("FATAL")
                    || upper.contains("EXCEPTION")) {
                add(items, line.trim(), 0, offsets.get(i), i + 1, ItemKind.ERROR);
            }
        }
    }

    private static void parseCode(List<String> lines, List<Integer> offsets,
                                  List<Item> items, DocKind kind) {
        for (int i = 0; i < lines.size(); i++) {
            String line = scanLine(lines.get(i));
            String trimmed = line.trim();
            if (trimmed.isEmpty() || trimmed.startsWith("//")
                    || trimmed.startsWith("*") || trimmed.startsWith("#")) {
                if (!(kind == DocKind.PYTHON && trimmed.startsWith("@"))) {
                    continue;
                }
            }
            int level = Math.min(4, indentOf(line) / 4);
            if (kind == DocKind.SQL) {
                Matcher sqlMatcher = SQL_CREATE.matcher(line);
                if (sqlMatcher.find()) {
                    add(items, sqlMatcher.group(2) + " " + sqlMatcher.group(4),
                            0, offsets.get(i), i + 1, ItemKind.SECTION);
                    continue;
                }
            }
            if (kind == DocKind.SHELL) {
                Matcher shellMatcher = SHELL_FUNCTION.matcher(trimmed);
                if (shellMatcher.find()) {
                    add(items, shellMatcher.group(1), 0,
                            offsets.get(i), i + 1, ItemKind.FUNCTION);
                    continue;
                }
                if (trimmed.startsWith("function ")) {
                    String name = firstIdentifier(trimmed.substring(9).trim());
                    add(items, name, 0, offsets.get(i), i + 1, ItemKind.FUNCTION);
                    continue;
                }
            }
            Matcher classMatcher = CLASS_LIKE.matcher(line);
            if (classMatcher.find() && !isCommentedBefore(line, classMatcher.start())) {
                add(items, classMatcher.group(1) + " " + classMatcher.group(2),
                        level, offsets.get(i), i + 1, ItemKind.CLASS);
                continue;
            }
            Matcher functionMatcher = FUNCTION_WORD.matcher(line);
            if (functionMatcher.find()
                    && !isCommentedBefore(line, functionMatcher.start())) {
                add(items, functionMatcher.group(2), level,
                        offsets.get(i), i + 1, ItemKind.FUNCTION);
                continue;
            }
            if (kind == DocKind.JAVASCRIPT || kind == DocKind.TYPESCRIPT) {
                Matcher arrowMatcher = JS_ARROW.matcher(line);
                if (arrowMatcher.find()) {
                    add(items, arrowMatcher.group(2), level,
                            offsets.get(i), i + 1, ItemKind.FUNCTION);
                    continue;
                }
            }
            if (kind == DocKind.GO && trimmed.startsWith("func ")) {
                String rest = trimmed.substring(5).trim();
                if (rest.startsWith("(")) {
                    int close = rest.indexOf(')');
                    if (close > 0) {
                        rest = rest.substring(close + 1).trim();
                    }
                }
                add(items, firstIdentifier(rest), 0,
                        offsets.get(i), i + 1, ItemKind.FUNCTION);
                continue;
            }
            if (kind == DocKind.GRADLE && trimmed.startsWith("task ")) {
                String name = firstIdentifier(trimmed.substring(5).trim());
                add(items, "task " + name, 0, offsets.get(i), i + 1, ItemKind.TARGET);
                continue;
            }
            if (isMethodKind(kind)) {
                Matcher methodMatcher = METHOD_LIKE.matcher(trimmed);
                if (methodMatcher.matches()) {
                    String prefix = methodMatcher.group(1).trim();
                    String name = methodMatcher.group(2);
                    if (!isControlWord(name) && !prefix.isEmpty()
                            && !prefix.contains("=") && !prefix.contains("return")) {
                        add(items, name, Math.max(1, level),
                                offsets.get(i), i + 1, ItemKind.FUNCTION);
                    }
                }
            }
        }
    }

    private static boolean isMethodKind(DocKind kind) {
        return kind == DocKind.JAVA || kind == DocKind.KOTLIN
                || kind == DocKind.CSHARP || kind == DocKind.CPP
                || kind == DocKind.C || kind == DocKind.JAVASCRIPT
                || kind == DocKind.TYPESCRIPT || kind == DocKind.PHP
                || kind == DocKind.GRADLE;
    }

    private static boolean isControlWord(String word) {
        return word.equals("if") || word.equals("for") || word.equals("while")
                || word.equals("switch") || word.equals("catch")
                || word.equals("return") || word.equals("new");
    }

    private static boolean isCommentedBefore(String line, int offset) {
        int slash = line.indexOf("//");
        int hash = line.indexOf('#');
        return (slash >= 0 && slash < offset) || (hash >= 0 && hash < offset);
    }

    private static String firstIdentifier(String value) {
        int end = 0;
        while (end < value.length()
                && (Character.isLetterOrDigit(value.charAt(end))
                || value.charAt(end) == '_' || value.charAt(end) == '$')) {
            end++;
        }
        return value.substring(0, end);
    }
}
