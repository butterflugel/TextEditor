import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public final class DocumentValidator {

    public enum Severity {
        ERROR,
        WARNING,
        INFO
    }

    public static final class Issue {
        public final Severity severity;
        public final String message;
        public final int offset;
        public final int line;
        public final int column;

        Issue(Severity severity, String message, int offset, int line, int column) {
            this.severity = severity;
            this.message = message;
            this.offset = offset;
            this.line = line;
            this.column = column;
        }
    }

    public static final class Result {
        public final List<Issue> issues;

        Result(List<Issue> issues) {
            this.issues = issues;
        }

        public boolean isValid() {
            for (Issue issue : issues) {
                if (issue.severity == Severity.ERROR) {
                    return false;
                }
            }
            return true;
        }

        public int errorCount() {
            int count = 0;
            for (Issue issue : issues) {
                if (issue.severity == Severity.ERROR) {
                    count++;
                }
            }
            return count;
        }

        public int warningCount() {
            int count = 0;
            for (Issue issue : issues) {
                if (issue.severity == Severity.WARNING) {
                    count++;
                }
            }
            return count;
        }
    }

    private static final int MAX_ISSUES = 100;
    private static final Set<String> VOID_TAGS = wordSet(
            "area base br col embed hr img input link meta param source track wbr");
    private static final Set<String> DOCKER_INSTRUCTIONS = wordSet(
            "FROM RUN CMD LABEL MAINTAINER EXPOSE ENV ADD COPY ENTRYPOINT VOLUME "
                    + "USER WORKDIR ARG ONBUILD STOPSIGNAL HEALTHCHECK SHELL");

    private DocumentValidator() {
    }

    public static Result validate(String text, DocKind kind) {
        String safeText = text == null ? "" : text;
        DocKind safeKind = kind == null ? DocKind.TEXT : kind;
        List<Issue> issues = new ArrayList<Issue>();
        switch (safeKind) {
            case JSON:
                validateJson(safeText, issues);
                break;
            case HTML:
            case XML:
                validateMarkup(safeText, safeKind, issues);
                break;
            case CSS:
                validateBrackets(safeText, safeKind, issues);
                validateCssDeclarations(safeText, issues);
                break;
            case CSV:
                validateCsv(safeText, issues);
                break;
            case YAML:
                validateYaml(safeText, issues);
                break;
            case TOML:
            case INI:
                validateConfig(safeText, issues);
                break;
            case MARKDOWN:
                validateMarkdown(safeText, issues);
                break;
            case DOCKER:
                validateDocker(safeText, issues);
                break;
            case MAKE:
                validateMake(safeText, issues);
                break;
            case SHELL:
                validateBrackets(safeText, safeKind, issues);
                validateShellBlocks(safeText, issues);
                break;
            case TEXT:
            case LOG:
            case DIFF:
                break;
            default:
                validateBrackets(safeText, safeKind, issues);
                break;
        }
        validateCommon(safeText, issues);
        return new Result(issues);
    }

    private static Set<String> wordSet(String words) {
        return new HashSet<String>(Arrays.asList(words.split(" ")));
    }

    private static void add(List<Issue> issues, Severity severity, String message,
                            String text, int offset) {
        if (issues.size() >= MAX_ISSUES) {
            return;
        }
        int safeOffset = Math.max(0, Math.min(offset, text.length()));
        int line = TextNavigation.lineForOffset(text, safeOffset);
        int column = TextNavigation.columnForOffset(text, safeOffset);
        issues.add(new Issue(severity, message, safeOffset, line, column));
    }

    private static void validateCommon(String text, List<Issue> issues) {
        if (!text.isEmpty() && !text.endsWith("\n")) {
            add(issues, Severity.INFO, "File does not end with a newline",
                    text, text.length());
        }
        String[] lines = text.split("\n", -1);
        int offset = 0;
        for (String line : lines) {
            if (line.endsWith(" ") || line.endsWith("\t")) {
                add(issues, Severity.WARNING, "Trailing whitespace",
                        text, offset + line.length() - 1);
                break;
            }
            offset += line.length() + 1;
        }
    }

    private static void validateJson(String text, List<Issue> issues) {
        if (text.trim().isEmpty()) {
            add(issues, Severity.ERROR, "Empty JSON document", text, 0);
            return;
        }
        DocumentFormatter.Result result = DocumentFormatter.format(
                text, DocKind.JSON, 2, false);
        if (result.hasError()) {
            add(issues, Severity.ERROR, result.error, text, 0);
        }
        if (text.contains("//") || text.contains("/*")) {
            add(issues, Severity.WARNING,
                    "Comments are not valid in strict JSON", text,
                    Math.max(text.indexOf("//"), text.indexOf("/*")));
        }
    }

    private static void validateMarkup(String text, DocKind kind,
                                       List<Issue> issues) {
        Deque<String> stack = new ArrayDeque<String>();
        Deque<Integer> offsets = new ArrayDeque<Integer>();
        int i = 0;
        while (i < text.length()) {
            if (text.startsWith("<!--", i)) {
                int close = text.indexOf("-->", i + 4);
                if (close < 0) {
                    add(issues, Severity.ERROR, "Unterminated comment", text, i);
                    return;
                }
                i = close + 3;
                continue;
            }
            if (text.startsWith("<![CDATA[", i)) {
                int close = text.indexOf("]]>", i + 9);
                if (close < 0) {
                    add(issues, Severity.ERROR, "Unterminated CDATA section", text, i);
                    return;
                }
                i = close + 3;
                continue;
            }
            if (text.charAt(i) != '<') {
                i++;
                continue;
            }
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
            if (end > text.length() || quote != 0
                    || (end == text.length() && text.charAt(end - 1) != '>')) {
                add(issues, Severity.ERROR, "Unterminated tag", text, i);
                return;
            }
            String tag = text.substring(i, end).trim();
            String name = tagName(tag);
            if (name != null && !tag.startsWith("<!") && !tag.startsWith("<?")) {
                boolean closing = tag.startsWith("</");
                boolean selfClosing = tag.endsWith("/>")
                        || (kind == DocKind.HTML && VOID_TAGS.contains(name));
                if (closing) {
                    if (stack.isEmpty()) {
                        add(issues, Severity.ERROR,
                                "Closing tag without opening tag: " + name, text, i);
                    } else if (!stack.peek().equals(name)) {
                        add(issues, Severity.ERROR,
                                "Mismatched closing tag: expected </"
                                        + stack.peek() + "> but found </" + name + ">",
                                text, i);
                        if (stack.contains(name)) {
                            while (!stack.isEmpty() && !stack.peek().equals(name)) {
                                stack.pop();
                                offsets.pop();
                            }
                            if (!stack.isEmpty()) {
                                stack.pop();
                                offsets.pop();
                            }
                        }
                    } else {
                        stack.pop();
                        offsets.pop();
                    }
                } else if (!selfClosing) {
                    stack.push(name);
                    offsets.push(i);
                }
            }
            i = end;
        }
        while (!stack.isEmpty()) {
            String name = stack.pop();
            int offset = offsets.pop();
            add(issues, Severity.ERROR, "Unclosed tag: <" + name + ">", text, offset);
        }
    }

    private static String tagName(String tag) {
        int i = 1;
        if (i < tag.length() && (tag.charAt(i) == '/'
                || tag.charAt(i) == '!' || tag.charAt(i) == '?')) {
            i++;
        }
        int start = i;
        while (i < tag.length()
                && (Character.isLetterOrDigit(tag.charAt(i))
                || tag.charAt(i) == '-' || tag.charAt(i) == '_'
                || tag.charAt(i) == ':')) {
            i++;
        }
        if (i == start) {
            return null;
        }
        return tag.substring(start, i).toLowerCase(Locale.US);
    }

    private static void validateBrackets(String text, DocKind kind,
                                         List<Issue> issues) {
        Deque<Character> stack = new ArrayDeque<Character>();
        Deque<Integer> offsets = new ArrayDeque<Integer>();
        boolean hashComment = kind == DocKind.PYTHON || kind == DocKind.RUBY
                || kind == DocKind.PHP || kind == DocKind.SHELL
                || kind == DocKind.YAML || kind == DocKind.GRADLE;
        int i = 0;
        while (i < text.length()) {
            if (text.startsWith("//", i) && kind != DocKind.PYTHON
                    && kind != DocKind.RUBY && kind != DocKind.SHELL) {
                int end = text.indexOf('\n', i);
                i = end < 0 ? text.length() : end;
                continue;
            }
            if (text.startsWith("/*", i) && kind != DocKind.PYTHON
                    && kind != DocKind.RUBY && kind != DocKind.SHELL) {
                int close = text.indexOf("*/", i + 2);
                if (close < 0) {
                    add(issues, Severity.ERROR, "Unterminated block comment", text, i);
                    return;
                }
                i = close + 2;
                continue;
            }
            if (hashComment && text.charAt(i) == '#'
                    && kind != DocKind.GRADLE) {
                int end = text.indexOf('\n', i);
                i = end < 0 ? text.length() : end;
                continue;
            }
            if (text.startsWith("\"\"\"", i) || text.startsWith("'''", i)) {
                String marker = text.substring(i, i + 3);
                int close = text.indexOf(marker, i + 3);
                if (close < 0) {
                    add(issues, Severity.ERROR, "Unterminated string", text, i);
                    return;
                }
                i = close + 3;
                continue;
            }
            char c = text.charAt(i);
            if (c == '"' || c == '\'' || c == '`') {
                int start = i;
                i++;
                boolean closed = false;
                while (i < text.length()) {
                    char current = text.charAt(i);
                    if (current == '\\') {
                        i += 2;
                        continue;
                    }
                    if (current == c) {
                        closed = true;
                        i++;
                        break;
                    }
                    if (current == '\n' && c != '`') {
                        break;
                    }
                    i++;
                }
                if (!closed) {
                    add(issues, Severity.ERROR, "Unterminated string", text, start);
                    return;
                }
                continue;
            }
            if (c == '{' || c == '(' || c == '[') {
                stack.push(c);
                offsets.push(i);
            } else if (c == '}' || c == ')' || c == ']') {
                char expected = c == '}' ? '{' : c == ')' ? '(' : '[';
                if (stack.isEmpty() || stack.peek() != expected) {
                    add(issues, Severity.ERROR,
                            "Unmatched closing bracket: " + c, text, i);
                } else {
                    stack.pop();
                    offsets.pop();
                }
            }
            i++;
        }
        while (!stack.isEmpty()) {
            char open = stack.pop();
            int offset = offsets.pop();
            add(issues, Severity.ERROR, "Unclosed bracket: " + open, text, offset);
        }
    }

    private static void validateCssDeclarations(String text, List<Issue> issues) {
        String[] lines = text.split("\n", -1);
        int offset = 0;
        int depth = 0;
        for (String line : lines) {
            String trimmed = line.trim();
            if (depth > 0 && trimmed.endsWith(";")
                    && !trimmed.contains(":")
                    && !trimmed.startsWith("@")) {
                add(issues, Severity.WARNING,
                        "Declaration may be missing a colon", text, offset);
            }
            for (int i = 0; i < line.length(); i++) {
                if (line.charAt(i) == '{') {
                    depth++;
                } else if (line.charAt(i) == '}') {
                    depth = Math.max(0, depth - 1);
                }
            }
            offset += line.length() + 1;
        }
    }

    private static void validateCsv(String text, List<Issue> issues) {
        char delimiter = ',';
        String firstLine = text;
        int newline = text.indexOf('\n');
        if (newline >= 0) {
            firstLine = text.substring(0, newline);
        }
        if (firstLine.indexOf('\t') >= 0) {
            delimiter = '\t';
        } else if (countChar(firstLine, ';') > countChar(firstLine, ',')) {
            delimiter = ';';
        }
        List<List<String>> records = DocumentFormatter.parseCsvRecords(text, delimiter);
        if (records.isEmpty()) {
            return;
        }
        int expected = records.get(0).size();
        int offset = 0;
        String[] lines = text.split("\n", -1);
        for (int i = 0; i < records.size(); i++) {
            int actual = records.get(i).size();
            boolean blankRecord = actual == 1 && records.get(i).get(0).trim().isEmpty();
            if (!blankRecord && actual != expected) {
                add(issues, Severity.WARNING,
                        "Row has " + actual + " columns, expected " + expected,
                        text, offset);
            }
            if (i < lines.length) {
                offset += lines[i].length() + 1;
            }
        }
    }

    private static int countChar(String text, char target) {
        int count = 0;
        for (int i = 0; i < text.length(); i++) {
            if (text.charAt(i) == target) {
                count++;
            }
        }
        return count;
    }

    private static void validateYaml(String text, List<Issue> issues) {
        String[] lines = text.split("\n", -1);
        int offset = 0;
        for (String line : lines) {
            int indentEnd = 0;
            while (indentEnd < line.length()
                    && (line.charAt(indentEnd) == ' '
                    || line.charAt(indentEnd) == '\t')) {
                if (line.charAt(indentEnd) == '\t') {
                    add(issues, Severity.ERROR,
                            "Tabs are not allowed for YAML indentation",
                            text, offset + indentEnd);
                    break;
                }
                indentEnd++;
            }
            String trimmed = line.trim();
            if (!trimmed.isEmpty() && !trimmed.startsWith("#")
                    && !trimmed.startsWith("- ")
                    && trimmed.contains(":")
                    && !trimmed.contains(": ")
                    && !trimmed.endsWith(":")) {
                add(issues, Severity.WARNING,
                        "YAML mapping values usually need a space after the colon",
                        text, offset);
            }
            offset += line.length() + 1;
        }
    }

    private static void validateConfig(String text, List<Issue> issues) {
        String[] lines = text.split("\n", -1);
        int offset = 0;
        Set<String> seenKeys = new HashSet<String>();
        String section = "";
        for (String line : lines) {
            String trimmed = line.trim();
            if (trimmed.startsWith("[") && trimmed.contains("]")) {
                section = trimmed.substring(1, trimmed.indexOf(']')).trim();
            } else if (!trimmed.isEmpty() && !trimmed.startsWith("#")
                    && !trimmed.startsWith(";")) {
                int equals = trimmed.indexOf('=');
                int colon = trimmed.indexOf(':');
                int separator = equals > 0 ? equals : colon;
                if (separator <= 0) {
                    add(issues, Severity.WARNING,
                            "Line is not a section, key, or comment", text, offset);
                } else {
                    String key = section + "." + trimmed.substring(0, separator).trim();
                    if (!seenKeys.add(key)) {
                        add(issues, Severity.WARNING,
                                "Duplicate key: " + key, text, offset);
                    }
                }
            }
            offset += line.length() + 1;
        }
    }

    private static void validateMarkdown(String text, List<Issue> issues) {
        String[] lines = text.split("\n", -1);
        int offset = 0;
        boolean inFence = false;
        int fenceOffset = 0;
        int lastHeadingLevel = 0;
        for (String line : lines) {
            String trimmed = line.trim();
            if (trimmed.startsWith("```") || trimmed.startsWith("~~~")) {
                if (!inFence) {
                    fenceOffset = offset;
                }
                inFence = !inFence;
            } else if (!inFence) {
                int hashes = 0;
                while (hashes < trimmed.length() && trimmed.charAt(hashes) == '#') {
                    hashes++;
                }
                if (hashes >= 1 && hashes <= 6 && hashes < trimmed.length()
                        && trimmed.charAt(hashes) == ' ') {
                    if (lastHeadingLevel > 0 && hashes > lastHeadingLevel + 1) {
                        add(issues, Severity.WARNING,
                                "Heading level jumps from " + lastHeadingLevel
                                        + " to " + hashes, text, offset);
                    }
                    lastHeadingLevel = hashes;
                }
                if (trimmed.contains("](") && !trimmed.contains(")")) {
                    add(issues, Severity.WARNING,
                            "Link may be missing a closing parenthesis",
                            text, offset);
                }
            }
            offset += line.length() + 1;
        }
        if (inFence) {
            add(issues, Severity.ERROR, "Unclosed code fence", text, fenceOffset);
        }
    }

    private static void validateDocker(String text, List<Issue> issues) {
        String[] lines = text.split("\n", -1);
        int offset = 0;
        boolean hasFrom = false;
        for (String line : lines) {
            String trimmed = line.trim();
            if (!trimmed.isEmpty() && !trimmed.startsWith("#")) {
                String first = trimmed.split("\\s+")[0].toUpperCase(Locale.US);
                if (!DOCKER_INSTRUCTIONS.contains(first)) {
                    add(issues, Severity.WARNING,
                            "Unknown Dockerfile instruction: " + first,
                            text, offset);
                }
                if (first.equals("FROM")) {
                    hasFrom = true;
                }
            }
            offset += line.length() + 1;
        }
        if (!hasFrom && !text.trim().isEmpty()) {
            add(issues, Severity.WARNING,
                    "Dockerfile has no FROM instruction", text, 0);
        }
    }

    private static void validateMake(String text, List<Issue> issues) {
        String[] lines = text.split("\n", -1);
        int offset = 0;
        boolean inRecipe = false;
        for (String line : lines) {
            String trimmed = line.trim();
            if (trimmed.isEmpty() || trimmed.startsWith("#")) {
                offset += line.length() + 1;
                continue;
            }
            if (line.startsWith("\t")) {
                inRecipe = true;
            } else if (line.startsWith(" ") && inRecipe) {
                add(issues, Severity.WARNING,
                        "Recipe lines should start with a tab", text, offset);
            } else {
                inRecipe = line.contains(":") && !line.contains("=");
            }
            offset += line.length() + 1;
        }
    }

    private static void validateShellBlocks(String text, List<Issue> issues) {
        int ifCount = countWord(text, "if");
        int fiCount = countWord(text, "fi");
        int caseCount = countWord(text, "case");
        int esacCount = countWord(text, "esac");
        int loopCount = countWord(text, "for") + countWord(text, "while")
                + countWord(text, "until");
        int doneCount = countWord(text, "done");
        if (ifCount != fiCount) {
            add(issues, Severity.WARNING,
                    "Shell if/fi count differs: " + ifCount + " if, "
                            + fiCount + " fi", text, 0);
        }
        if (caseCount != esacCount) {
            add(issues, Severity.WARNING,
                    "Shell case/esac count differs: " + caseCount + " case, "
                            + esacCount + " esac", text, 0);
        }
        if (loopCount != doneCount) {
            add(issues, Severity.WARNING,
                    "Shell loop/done count differs: " + loopCount + " loops, "
                            + doneCount + " done", text, 0);
        }
    }

    private static int countWord(String text, String word) {
        int count = 0;
        int i = 0;
        while (i < text.length()) {
            if (Character.isLetter(text.charAt(i))) {
                int end = i;
                while (end < text.length()
                        && (Character.isLetterOrDigit(text.charAt(end))
                        || text.charAt(end) == '_')) {
                    end++;
                }
                if (text.substring(i, end).equals(word)) {
                    count++;
                }
                i = end;
            } else {
                i++;
            }
        }
        return count;
    }
}
