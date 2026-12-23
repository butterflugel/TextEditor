import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class MarkdownRenderer {

    public static final class Heading {
        public final int level;
        public final String text;
        public final String id;
        public final int line;

        Heading(int level, String text, String id, int line) {
            this.level = level;
            this.text = text;
            this.id = id;
            this.line = line;
        }
    }

    public static final class Result {
        public final String html;
        public final String title;
        public final List<Heading> headings;
        public final List<String> referencedAssets;

        Result(String html, String title, List<Heading> headings,
               List<String> referencedAssets) {
            this.html = html;
            this.title = title;
            this.headings = headings;
            this.referencedAssets = referencedAssets;
        }
    }

    private static final class Reference {
        final String url;
        final String title;

        Reference(String url, String title) {
            this.url = url;
            this.title = title;
        }
    }

    private static final class Context {
        final Map<String, Reference> references = new HashMap<String, Reference>();
        final List<Heading> headings = new ArrayList<Heading>();
        final List<String> assets = new ArrayList<String>();
        final Set<String> usedIds = new HashSet<String>();
        String title = "";
    }

    private static final Pattern REFERENCE_DEF = Pattern.compile(
            "^ {0,3}\\[([^\\]]+)\\]:\\s*(<[^>]+>|\\S+)"
                    + "(?:\\s+[\"'(](.*)[\"')])?\\s*$");
    private static final Pattern ATX_HEADING = Pattern.compile(
            "^ {0,3}(#{1,6})\\s+(.*?)\\s*#*\\s*$");
    private static final Pattern LIST_ITEM = Pattern.compile(
            "^(\\s*)([-*+]|\\d{1,9}[.)])\\s+(.*)$");
    private static final Pattern TABLE_SEPARATOR_CELL = Pattern.compile(
            "^:?-{1,}:?$");
    private static final Set<String> ALLOWED_TAGS = wordSet(
            "a abbr b blockquote br caption cite code dd del details div dl dt em "
                    + "figcaption figure h1 h2 h3 h4 h5 h6 hr i img ins kbd li mark "
                    + "ol p pre q s small span strong sub summary sup table tbody td "
                    + "tfoot th thead tr u ul");
    private static final Set<String> DROP_CONTENT_TAGS = wordSet(
            "script iframe object embed form select textarea button style title "
                    + "noscript template svg math");
    private static final Set<String> ALLOWED_ATTRIBUTES = wordSet(
            "href src alt title class id width height align colspan rowspan start "
                    + "type checked disabled open loading");

    private MarkdownRenderer() {
    }

    public static Result render(String markdown) {
        String safe = markdown == null ? "" : markdown;
        String normalized = safe.replace("\r\n", "\n").replace('\r', '\n');
        List<String> lines = new ArrayList<String>(
                Arrays.asList(normalized.split("\n", -1)));
        Context context = new Context();
        int start = consumeFrontMatter(lines, context);
        collectReferences(lines, start, context);
        List<String> bodyLines = lines.subList(start, lines.size());
        String html = parseBlocks(bodyLines, start + 1, context);
        if (context.title.isEmpty()) {
            for (Heading heading : context.headings) {
                if (heading.level == 1) {
                    context.title = heading.text;
                    break;
                }
            }
        }
        return new Result(html, context.title, context.headings, context.assets);
    }

    private static Set<String> wordSet(String words) {
        return new HashSet<String>(Arrays.asList(words.split(" ")));
    }

    private static int consumeFrontMatter(List<String> lines, Context context) {
        if (lines.isEmpty() || !lines.get(0).trim().equals("---")) {
            return 0;
        }
        int limit = Math.min(lines.size(), 60);
        for (int i = 1; i < limit; i++) {
            String trimmed = lines.get(i).trim();
            if (trimmed.equals("---") || trimmed.equals("...")) {
                for (int j = 1; j < i; j++) {
                    String line = lines.get(j).trim();
                    if (line.toLowerCase(Locale.US).startsWith("title:")) {
                        context.title = stripQuotes(line.substring(6).trim());
                    }
                }
                return i + 1;
            }
        }
        return 0;
    }

    private static void collectReferences(List<String> lines, int start,
                                          Context context) {
        boolean inFence = false;
        String fenceMarker = "";
        for (int i = start; i < lines.size(); i++) {
            String trimmed = lines.get(i).trim();
            if (trimmed.startsWith("```") || trimmed.startsWith("~~~")) {
                String marker = trimmed.substring(0, 3);
                if (!inFence) {
                    inFence = true;
                    fenceMarker = marker;
                } else if (marker.equals(fenceMarker)) {
                    inFence = false;
                }
                continue;
            }
            if (inFence) {
                continue;
            }
            Matcher matcher = REFERENCE_DEF.matcher(lines.get(i));
            if (matcher.matches()) {
                String url = stripAngle(matcher.group(2));
                context.references.put(normalizeRef(matcher.group(1)),
                        new Reference(url, matcher.group(3)));
            }
        }
    }

    private static String parseBlocks(List<String> lines, int startLine,
                                      Context context) {
        StringBuilder out = new StringBuilder();
        int i = 0;
        while (i < lines.size()) {
            String line = lines.get(i);
            String trimmed = line.trim();
            if (trimmed.isEmpty()) {
                i++;
                continue;
            }
            if (REFERENCE_DEF.matcher(line).matches()) {
                i++;
                continue;
            }
            if (trimmed.startsWith("```") || trimmed.startsWith("~~~")) {
                i = parseFence(lines, i, out);
                continue;
            }
            Matcher heading = ATX_HEADING.matcher(line);
            if (heading.matches()) {
                appendHeading(out, heading.group(1).length(), heading.group(2),
                        startLine + i, context);
                i++;
                continue;
            }
            if (isHorizontalRule(trimmed)) {
                out.append("<hr>\n");
                i++;
                continue;
            }
            if (i + 1 < lines.size() && trimmed.contains("|")
                    && isTableSeparator(lines.get(i + 1))) {
                i = parseTable(lines, i, out, context);
                continue;
            }
            if (trimmed.startsWith(">")) {
                i = parseBlockquote(lines, i, startLine, out, context);
                continue;
            }
            Matcher listItem = LIST_ITEM.matcher(line);
            if (listItem.matches()) {
                ListResult result = parseList(lines, i, startLine, context);
                out.append(result.html);
                i = result.nextIndex;
                continue;
            }
            if (isHtmlBlockStart(trimmed)) {
                StringBuilder block = new StringBuilder();
                while (i < lines.size() && !lines.get(i).trim().isEmpty()) {
                    if (block.length() > 0) {
                        block.append('\n');
                    }
                    block.append(lines.get(i));
                    i++;
                }
                out.append(sanitizeHtml(block.toString(), context)).append('\n');
                continue;
            }
            if (isIndentedCode(line)) {
                StringBuilder code = new StringBuilder();
                while (i < lines.size()
                        && (isIndentedCode(lines.get(i))
                        || lines.get(i).trim().isEmpty())) {
                    if (code.length() > 0) {
                        code.append('\n');
                    }
                    code.append(dedentCode(lines.get(i)));
                    i++;
                }
                out.append("<pre><code>")
                        .append(escapeHtml(trimTrailingNewlines(code.toString())))
                        .append("</code></pre>\n");
                continue;
            }
            i = parseParagraph(lines, i, startLine, out, context);
        }
        return out.toString();
    }

    private static int parseFence(List<String> lines, int start, StringBuilder out) {
        String opening = lines.get(start).trim();
        String marker = opening.substring(0, 3);
        String info = opening.substring(3).trim();
        String language = info.isEmpty() ? "" : info.split("\\s+")[0];
        language = language.replaceAll("[^A-Za-z0-9_+.#-]", "");
        StringBuilder code = new StringBuilder();
        int i = start + 1;
        while (i < lines.size()) {
            String trimmed = lines.get(i).trim();
            if (trimmed.startsWith(marker)
                    && trimmed.replace(marker.charAt(0), ' ').trim().isEmpty()) {
                i++;
                break;
            }
            if (code.length() > 0) {
                code.append('\n');
            }
            code.append(lines.get(i));
            i++;
        }
        out.append("<pre><code");
        if (!language.isEmpty()) {
            out.append(" class=\"language-").append(escapeAttr(language)).append('"');
            out.append(" data-language=\"").append(escapeAttr(language)).append('"');
        }
        out.append('>').append(escapeHtml(code.toString())).append("</code></pre>\n");
        return i;
    }

    private static void appendHeading(StringBuilder out, int level, String raw,
                                      int line, Context context) {
        String plain = plainText(raw);
        String id = uniqueSlug(plain, context);
        context.headings.add(new Heading(level, plain, id, line));
        out.append("<h").append(level).append(" id=\"").append(escapeAttr(id))
                .append("\">").append(renderInline(raw.trim(), context))
                .append("</h").append(level).append(">\n");
    }

    private static int parseParagraph(List<String> lines, int start, int startLine,
                                      StringBuilder out, Context context) {
        List<String> paragraph = new ArrayList<String>();
        int i = start;
        while (i < lines.size()) {
            String line = lines.get(i);
            String trimmed = line.trim();
            if (trimmed.isEmpty()) {
                break;
            }
            if (!paragraph.isEmpty()) {
                if (trimmed.matches("=+") || trimmed.matches("-+")) {
                    int level = trimmed.charAt(0) == '=' ? 1 : 2;
                    appendHeading(out, level, joinWithSpace(paragraph),
                            startLine + start, context);
                    return i + 1;
                }
                if (isBlockStart(lines, i)) {
                    break;
                }
            }
            paragraph.add(line);
            i++;
        }
        StringBuilder text = new StringBuilder();
        for (int j = 0; j < paragraph.size(); j++) {
            String line = paragraph.get(j);
            boolean hardBreak = line.endsWith("  ") || line.trim().endsWith("\\");
            String clean = line.trim();
            if (clean.endsWith("\\")) {
                clean = clean.substring(0, clean.length() - 1).trim();
            }
            if (text.length() > 0) {
                text.append(' ');
            }
            text.append(clean);
            if (hardBreak && j < paragraph.size() - 1) {
                text.append("\u0001");
            }
        }
        String rendered = renderInline(text.toString(), context)
                .replace("\u0001", "<br>\n");
        out.append("<p dir=\"auto\">").append(rendered).append("</p>\n");
        return i;
    }

    private static boolean isBlockStart(List<String> lines, int index) {
        String line = lines.get(index);
        String trimmed = line.trim();
        if (trimmed.startsWith("```") || trimmed.startsWith("~~~")
                || trimmed.startsWith(">") || ATX_HEADING.matcher(line).matches()
                || LIST_ITEM.matcher(line).matches()
                || REFERENCE_DEF.matcher(line).matches()
                || isHtmlBlockStart(trimmed)) {
            return true;
        }
        return index + 1 < lines.size() && trimmed.contains("|")
                && isTableSeparator(lines.get(index + 1));
    }

    private static int parseBlockquote(List<String> lines, int start, int startLine,
                                       StringBuilder out, Context context) {
        List<String> inner = new ArrayList<String>();
        int i = start;
        while (i < lines.size()) {
            String trimmed = lines.get(i).trim();
            if (trimmed.startsWith(">")) {
                String content = trimmed.substring(1);
                if (content.startsWith(" ")) {
                    content = content.substring(1);
                }
                inner.add(content);
                i++;
            } else if (!trimmed.isEmpty() && !inner.isEmpty()
                    && !isBlockStart(lines, i)) {
                inner.add(lines.get(i));
                i++;
            } else {
                break;
            }
        }
        out.append("<blockquote>\n")
                .append(parseBlocks(inner, startLine + start, context))
                .append("</blockquote>\n");
        return i;
    }

    private static final class ListResult {
        final String html;
        final int nextIndex;

        ListResult(String html, int nextIndex) {
            this.html = html;
            this.nextIndex = nextIndex;
        }
    }

    private static ListResult parseList(List<String> lines, int start, int startLine,
                                        Context context) {
        Matcher first = LIST_ITEM.matcher(lines.get(start));
        first.matches();
        int baseIndent = first.group(1).replace("\t", "    ").length();
        boolean ordered = Character.isDigit(first.group(2).charAt(0));
        int startNumber = 1;
        if (ordered) {
            try {
                startNumber = Integer.parseInt(
                        first.group(2).replaceAll("[.)]", ""));
            } catch (NumberFormatException ignored) {
                startNumber = 1;
            }
        }
        StringBuilder out = new StringBuilder();
        out.append(ordered ? "<ol" : "<ul");
        if (ordered && startNumber != 1) {
            out.append(" start=\"").append(startNumber).append('"');
        }
        out.append(">\n");
        int i = start;
        while (i < lines.size()) {
            Matcher item = LIST_ITEM.matcher(lines.get(i));
            if (!item.matches()) {
                break;
            }
            int indent = item.group(1).replace("\t", "    ").length();
            boolean itemOrdered = Character.isDigit(item.group(2).charAt(0));
            if (indent != baseIndent || itemOrdered != ordered) {
                break;
            }
            int itemLine = startLine + i;
            List<String> content = new ArrayList<String>();
            content.add(item.group(3));
            i++;
            while (i < lines.size()) {
                String line = lines.get(i);
                String trimmed = line.trim();
                Matcher next = LIST_ITEM.matcher(line);
                if (next.matches()) {
                    int nextIndent = next.group(1).replace("\t", "    ").length();
                    boolean nextOrdered = Character.isDigit(next.group(2).charAt(0));
                    if (nextIndent == baseIndent && nextOrdered == ordered) {
                        break;
                    }
                    if (nextIndent < baseIndent) {
                        break;
                    }
                }
                if (trimmed.isEmpty()) {
                    int lookahead = i + 1;
                    while (lookahead < lines.size()
                            && lines.get(lookahead).trim().isEmpty()) {
                        lookahead++;
                    }
                    if (lookahead >= lines.size()) {
                        i = lookahead;
                        break;
                    }
                    Matcher after = LIST_ITEM.matcher(lines.get(lookahead));
                    int afterIndent = indentOf(lines.get(lookahead));
                    if (after.matches()
                            && after.group(1).replace("\t", "    ").length()
                            == baseIndent) {
                        i = lookahead;
                        break;
                    }
                    if (afterIndent <= baseIndent
                            && !after.matches()) {
                        i = lookahead;
                        break;
                    }
                    content.add("");
                    i++;
                    continue;
                }
                if (indentOf(line) <= baseIndent
                        && !LIST_ITEM.matcher(line).matches()
                        && isBlockStart(lines, i)) {
                    break;
                }
                content.add(dedent(line, baseIndent + 2));
                i++;
            }
            out.append(renderListItem(content, itemLine, context));
        }
        out.append(ordered ? "</ol>\n" : "</ul>\n");
        return new ListResult(out.toString(), i);
    }

    private static String renderListItem(List<String> content, int line,
                                         Context context) {
        String first = content.isEmpty() ? "" : content.get(0).trim();
        boolean task = false;
        boolean checked = false;
        if (first.startsWith("[ ] ") || first.equals("[ ]")) {
            task = true;
            first = first.substring(3).trim();
        } else if (first.startsWith("[x] ") || first.startsWith("[X] ")
                || first.equals("[x]") || first.equals("[X]")) {
            task = true;
            checked = true;
            first = first.substring(3).trim();
        }
        StringBuilder out = new StringBuilder();
        out.append("<li");
        if (task) {
            out.append(" class=\"task-list-item\"");
        }
        out.append('>');
        if (task) {
            out.append("<input type=\"checkbox\" disabled");
            if (checked) {
                out.append(" checked");
            }
            out.append("> ");
        }
        List<String> rest = content.size() > 1
                ? content.subList(1, content.size()) : new ArrayList<String>();
        boolean restHasBlock = false;
        for (String restLine : rest) {
            String trimmed = restLine.trim();
            if (LIST_ITEM.matcher(restLine).matches()
                    || trimmed.startsWith("```") || trimmed.startsWith(">")
                    || ATX_HEADING.matcher(restLine).matches()) {
                restHasBlock = true;
                break;
            }
        }
        if (!restHasBlock) {
            StringBuilder joined = new StringBuilder(first);
            for (String restLine : rest) {
                if (!restLine.trim().isEmpty()) {
                    if (joined.length() > 0) {
                        joined.append(' ');
                    }
                    joined.append(restLine.trim());
                }
            }
            out.append(renderInline(joined.toString(), context));
        } else {
            if (!first.isEmpty()) {
                out.append(renderInline(first, context));
            }
            out.append('\n').append(parseBlocks(rest, line + 1, context));
        }
        out.append("</li>\n");
        return out.toString();
    }

    private static int parseTable(List<String> lines, int start, StringBuilder out,
                                  Context context) {
        List<String> headers = splitTableRow(lines.get(start));
        List<String> separators = splitTableRow(lines.get(start + 1));
        List<String> alignments = new ArrayList<String>();
        for (int i = 0; i < headers.size(); i++) {
            String separator = i < separators.size() ? separators.get(i).trim() : "---";
            if (separator.startsWith(":") && separator.endsWith(":")) {
                alignments.add("center");
            } else if (separator.endsWith(":")) {
                alignments.add("right");
            } else if (separator.startsWith(":")) {
                alignments.add("left");
            } else {
                alignments.add("");
            }
        }
        out.append("<div class=\"table-wrap\"><table>\n<thead><tr>");
        for (int i = 0; i < headers.size(); i++) {
            out.append("<th");
            appendAlign(out, alignments.get(i));
            out.append('>').append(renderInline(headers.get(i).trim(), context))
                    .append("</th>");
        }
        out.append("</tr></thead>\n<tbody>\n");
        int i = start + 2;
        while (i < lines.size() && !lines.get(i).trim().isEmpty()
                && lines.get(i).contains("|")) {
            List<String> cells = splitTableRow(lines.get(i));
            out.append("<tr>");
            for (int c = 0; c < headers.size(); c++) {
                String cell = c < cells.size() ? cells.get(c).trim() : "";
                out.append("<td");
                appendAlign(out, alignments.get(c));
                out.append('>').append(renderInline(cell, context)).append("</td>");
            }
            out.append("</tr>\n");
            i++;
        }
        out.append("</tbody></table></div>\n");
        return i;
    }

    private static void appendAlign(StringBuilder out, String align) {
        if (!align.isEmpty()) {
            out.append(" style=\"text-align:").append(align).append('"');
        }
    }

    private static boolean isTableSeparator(String line) {
        List<String> cells = splitTableRow(line);
        if (cells.isEmpty()) {
            return false;
        }
        for (String cell : cells) {
            if (!TABLE_SEPARATOR_CELL.matcher(cell.trim()).matches()) {
                return false;
            }
        }
        return true;
    }

    private static List<String> splitTableRow(String line) {
        String trimmed = line.trim();
        if (trimmed.startsWith("|")) {
            trimmed = trimmed.substring(1);
        }
        if (trimmed.endsWith("|") && !trimmed.endsWith("\\|")) {
            trimmed = trimmed.substring(0, trimmed.length() - 1);
        }
        List<String> cells = new ArrayList<String>();
        StringBuilder cell = new StringBuilder();
        boolean inCode = false;
        for (int i = 0; i < trimmed.length(); i++) {
            char c = trimmed.charAt(i);
            if (c == '\\' && i + 1 < trimmed.length()
                    && trimmed.charAt(i + 1) == '|') {
                cell.append('|');
                i++;
            } else if (c == '`') {
                inCode = !inCode;
                cell.append(c);
            } else if (c == '|' && !inCode) {
                cells.add(cell.toString());
                cell.setLength(0);
            } else {
                cell.append(c);
            }
        }
        cells.add(cell.toString());
        return cells;
    }

    private static String renderInline(String text, Context context) {
        StringBuilder out = new StringBuilder();
        int i = 0;
        while (i < text.length()) {
            char c = text.charAt(i);
            if (c == '\\' && i + 1 < text.length()
                    && isPunctuation(text.charAt(i + 1))) {
                out.append(escapeHtml(String.valueOf(text.charAt(i + 1))));
                i += 2;
                continue;
            }
            if (c == '`') {
                int run = countRun(text, i, '`');
                String marker = repeatChar('`', run);
                int close = text.indexOf(marker, i + run);
                if (close >= 0) {
                    String code = text.substring(i + run, close);
                    if (code.length() > 1 && code.startsWith(" ")
                            && code.endsWith(" ") && !code.trim().isEmpty()) {
                        code = code.substring(1, code.length() - 1);
                    }
                    out.append("<code>").append(escapeHtml(code)).append("</code>");
                    i = close + run;
                    continue;
                }
            }
            if (c == '!' && i + 1 < text.length() && text.charAt(i + 1) == '[') {
                LinkParse link = parseLink(text, i + 1, context);
                if (link != null) {
                    out.append(renderImage(link, context));
                    i = link.end;
                    continue;
                }
            }
            if (c == '[') {
                LinkParse link = parseLink(text, i, context);
                if (link != null) {
                    out.append(renderLink(link, context));
                    i = link.end;
                    continue;
                }
            }
            if (c == '<') {
                int close = text.indexOf('>', i + 1);
                if (close > i) {
                    String inside = text.substring(i + 1, close).trim();
                    if (inside.matches("[A-Za-z][A-Za-z0-9+.-]*:[^\\s]+")) {
                        out.append("<a href=\"").append(escapeAttr(safeUrl(inside, false)))
                                .append("\">").append(escapeHtml(inside)).append("</a>");
                        i = close + 1;
                        continue;
                    }
                    if (inside.matches("[^@\\s]+@[^@\\s]+\\.[^@\\s]+")) {
                        out.append("<a href=\"mailto:").append(escapeAttr(inside))
                                .append("\">").append(escapeHtml(inside)).append("</a>");
                        i = close + 1;
                        continue;
                    }
                    String tag = sanitizeTag(text.substring(i, close + 1), context);
                    if (tag != null) {
                        out.append(tag);
                        i = close + 1;
                        continue;
                    }
                }
            }
            if (text.startsWith("**", i) || text.startsWith("__", i)) {
                String marker = text.substring(i, i + 2);
                int close = findClosing(text, marker, i + 2);
                if (close > i + 2) {
                    out.append("<strong>")
                            .append(renderInline(text.substring(i + 2, close), context))
                            .append("</strong>");
                    i = close + 2;
                    continue;
                }
            }
            if (text.startsWith("~~", i)) {
                int close = findClosing(text, "~~", i + 2);
                if (close > i + 2) {
                    out.append("<del>")
                            .append(renderInline(text.substring(i + 2, close), context))
                            .append("</del>");
                    i = close + 2;
                    continue;
                }
            }
            if (text.startsWith("==", i)) {
                int close = findClosing(text, "==", i + 2);
                if (close > i + 2) {
                    out.append("<mark>")
                            .append(renderInline(text.substring(i + 2, close), context))
                            .append("</mark>");
                    i = close + 2;
                    continue;
                }
            }
            if (c == '*' || c == '_') {
                boolean intraword = c == '_' && i > 0
                        && Character.isLetterOrDigit(text.charAt(i - 1));
                if (!intraword) {
                    int close = findEmphasisClose(text, c, i + 1);
                    if (close > i + 1) {
                        out.append("<em>")
                                .append(renderInline(text.substring(i + 1, close), context))
                                .append("</em>");
                        i = close + 1;
                        continue;
                    }
                }
            }
            if (startsWithIgnoreCase(text, "http://", i)
                    || startsWithIgnoreCase(text, "https://", i)
                    || startsWithIgnoreCase(text, "www.", i)) {
                int end = i;
                while (end < text.length()
                        && !Character.isWhitespace(text.charAt(end))
                        && text.charAt(end) != '<') {
                    end++;
                }
                String url = trimUrlPunctuation(text.substring(i, end));
                String href = url.toLowerCase(Locale.US).startsWith("www.")
                        ? "https://" + url : url;
                out.append("<a href=\"").append(escapeAttr(href)).append("\">")
                        .append(escapeHtml(url)).append("</a>");
                i += url.length();
                continue;
            }
            if (c == '&') {
                int semi = text.indexOf(';', i + 1);
                if (semi > i && semi - i <= 10
                        && text.substring(i + 1, semi)
                        .matches("#?[A-Za-z0-9]+")) {
                    out.append(text, i, semi + 1);
                    i = semi + 1;
                    continue;
                }
            }
            out.append(escapeHtml(String.valueOf(c)));
            i++;
        }
        return out.toString();
    }

    private static final class LinkParse {
        String label;
        String url;
        String title;
        int end;
    }

    private static LinkParse parseLink(String text, int start, Context context) {
        int closeBracket = findMatchingBracket(text, start);
        if (closeBracket < 0) {
            return null;
        }
        String label = text.substring(start + 1, closeBracket);
        int after = closeBracket + 1;
        LinkParse link = new LinkParse();
        link.label = label;
        if (after < text.length() && text.charAt(after) == '(') {
            int closeParen = findMatchingParen(text, after);
            if (closeParen < 0) {
                return null;
            }
            String inside = text.substring(after + 1, closeParen).trim();
            parseDestination(inside, link);
            link.end = closeParen + 1;
            return link;
        }
        if (after < text.length() && text.charAt(after) == '[') {
            int refClose = text.indexOf(']', after + 1);
            if (refClose < 0) {
                return null;
            }
            String refId = text.substring(after + 1, refClose);
            if (refId.isEmpty()) {
                refId = label;
            }
            Reference reference = context.references.get(normalizeRef(refId));
            if (reference == null) {
                return null;
            }
            link.url = reference.url;
            link.title = reference.title;
            link.end = refClose + 1;
            return link;
        }
        Reference reference = context.references.get(normalizeRef(label));
        if (reference != null) {
            link.url = reference.url;
            link.title = reference.title;
            link.end = after;
            return link;
        }
        return null;
    }

    private static void parseDestination(String inside, LinkParse link) {
        if (inside.isEmpty()) {
            link.url = "";
            return;
        }
        if (inside.startsWith("<")) {
            int close = inside.indexOf('>');
            if (close > 0) {
                link.url = inside.substring(1, close);
                link.title = extractTitle(inside.substring(close + 1).trim());
                return;
            }
        }
        int split = -1;
        for (int i = 0; i < inside.length(); i++) {
            char c = inside.charAt(i);
            if (Character.isWhitespace(c)) {
                String rest = inside.substring(i).trim();
                if (rest.startsWith("\"") || rest.startsWith("'")
                        || rest.startsWith("(")) {
                    split = i;
                    break;
                }
            }
        }
        if (split < 0) {
            link.url = inside;
        } else {
            link.url = inside.substring(0, split).trim();
            link.title = extractTitle(inside.substring(split).trim());
        }
    }

    private static String extractTitle(String value) {
        if (value.length() >= 2) {
            char first = value.charAt(0);
            char last = value.charAt(value.length() - 1);
            if ((first == '"' && last == '"') || (first == '\'' && last == '\'')
                    || (first == '(' && last == ')')) {
                return value.substring(1, value.length() - 1);
            }
        }
        return value.isEmpty() ? null : value;
    }

    private static String renderLink(LinkParse link, Context context) {
        String url = safeUrl(link.url, false);
        rememberAsset(url, context);
        StringBuilder out = new StringBuilder();
        out.append("<a href=\"").append(escapeAttr(url)).append('"');
        if (link.title != null && !link.title.isEmpty()) {
            out.append(" title=\"").append(escapeAttr(link.title)).append('"');
        }
        if (isLocalUrl(url)) {
            out.append(" data-local-href=\"").append(escapeAttr(url)).append('"');
        }
        out.append('>').append(renderInline(link.label, context)).append("</a>");
        return out.toString();
    }

    private static String renderImage(LinkParse link, Context context) {
        String url = safeUrl(link.url, true);
        rememberAsset(url, context);
        StringBuilder out = new StringBuilder();
        out.append("<img src=\"").append(escapeAttr(url)).append('"');
        out.append(" alt=\"").append(escapeAttr(plainText(link.label))).append('"');
        if (link.title != null && !link.title.isEmpty()) {
            out.append(" title=\"").append(escapeAttr(link.title)).append('"');
        }
        if (isLocalUrl(url)) {
            out.append(" data-local-src=\"").append(escapeAttr(url)).append('"');
        }
        out.append(" loading=\"lazy\">");
        return out.toString();
    }

    private static void rememberAsset(String url, Context context) {
        if (isLocalUrl(url) && !context.assets.contains(url)) {
            context.assets.add(url);
        }
    }

    public static boolean isLocalUrl(String url) {
        if (url == null || url.isEmpty() || url.startsWith("#")
                || url.startsWith("//")) {
            return false;
        }
        return !url.matches("^[A-Za-z][A-Za-z0-9+.-]*:.*");
    }

    public static String safeUrl(String url, boolean image) {
        if (url == null) {
            return "";
        }
        String clean = url.trim().replaceAll("[\\u0000-\\u0020]", "");
        String lower = clean.toLowerCase(Locale.US);
        if (lower.startsWith("javascript:") || lower.startsWith("vbscript:")
                || lower.startsWith("file:")) {
            return "#";
        }
        if (lower.startsWith("data:")) {
            if (image && (lower.startsWith("data:image/")
                    || lower.startsWith("data:audio/")
                    || lower.startsWith("data:video/"))) {
                return clean;
            }
            return "#";
        }
        return clean;
    }

    private static String sanitizeHtml(String html, Context context) {
        StringBuilder out = new StringBuilder();
        int i = 0;
        String dropTag = null;
        while (i < html.length()) {
            if (html.startsWith("<!--", i)) {
                int close = html.indexOf("-->", i + 4);
                i = close < 0 ? html.length() : close + 3;
                continue;
            }
            if (html.charAt(i) == '<') {
                int close = findTagEnd(html, i);
                if (close < 0) {
                    out.append(escapeHtml(html.substring(i)));
                    break;
                }
                String rawTag = html.substring(i, close + 1);
                String name = tagName(rawTag);
                boolean closing = rawTag.startsWith("</");
                if (dropTag != null) {
                    if (closing && dropTag.equals(name)) {
                        dropTag = null;
                    }
                    i = close + 1;
                    continue;
                }
                if (name != null && DROP_CONTENT_TAGS.contains(name) && !closing) {
                    if (!rawTag.endsWith("/>")) {
                        dropTag = name;
                    }
                    i = close + 1;
                    continue;
                }
                String tag = sanitizeTag(rawTag, context);
                if (tag != null) {
                    out.append(tag);
                }
                i = close + 1;
            } else {
                int next = html.indexOf('<', i);
                if (next < 0) {
                    next = html.length();
                }
                if (dropTag == null) {
                    out.append(escapeHtml(html.substring(i, next)));
                }
                i = next;
            }
        }
        return out.toString();
    }

    private static String sanitizeTag(String rawTag, Context context) {
        String name = tagName(rawTag);
        if (name == null || !ALLOWED_TAGS.contains(name)) {
            return null;
        }
        boolean closing = rawTag.startsWith("</");
        if (closing) {
            return "</" + name + ">";
        }
        StringBuilder out = new StringBuilder();
        out.append('<').append(name);
        Map<String, String> attributes = parseAttributes(rawTag);
        for (Map.Entry<String, String> entry : attributes.entrySet()) {
            String attr = entry.getKey();
            String value = entry.getValue();
            if (!ALLOWED_ATTRIBUTES.contains(attr) || attr.startsWith("on")) {
                continue;
            }
            if (attr.equals("href")) {
                value = safeUrl(value, false);
                rememberAsset(value, context);
            }
            if (attr.equals("src")) {
                value = safeUrl(value, true);
                rememberAsset(value, context);
            }
            out.append(' ').append(attr);
            if (value != null) {
                out.append("=\"").append(escapeAttr(value)).append('"');
            }
        }
        out.append(rawTag.endsWith("/>") ? ">" : ">");
        return out.toString();
    }

    private static Map<String, String> parseAttributes(String rawTag) {
        Map<String, String> attributes = new HashMap<String, String>();
        int i = 1;
        if (i < rawTag.length() && rawTag.charAt(i) == '/') {
            i++;
        }
        while (i < rawTag.length()
                && (Character.isLetterOrDigit(rawTag.charAt(i))
                || rawTag.charAt(i) == '-')) {
            i++;
        }
        while (i < rawTag.length()) {
            while (i < rawTag.length()
                    && (Character.isWhitespace(rawTag.charAt(i))
                    || rawTag.charAt(i) == '/')) {
                i++;
            }
            if (i >= rawTag.length() || rawTag.charAt(i) == '>') {
                break;
            }
            int nameStart = i;
            while (i < rawTag.length()
                    && (Character.isLetterOrDigit(rawTag.charAt(i))
                    || rawTag.charAt(i) == '-' || rawTag.charAt(i) == '_'
                    || rawTag.charAt(i) == ':')) {
                i++;
            }
            if (i == nameStart) {
                i++;
                continue;
            }
            String name = rawTag.substring(nameStart, i).toLowerCase(Locale.US);
            while (i < rawTag.length() && Character.isWhitespace(rawTag.charAt(i))) {
                i++;
            }
            String value = null;
            if (i < rawTag.length() && rawTag.charAt(i) == '=') {
                i++;
                while (i < rawTag.length()
                        && Character.isWhitespace(rawTag.charAt(i))) {
                    i++;
                }
                if (i < rawTag.length()
                        && (rawTag.charAt(i) == '"' || rawTag.charAt(i) == '\'')) {
                    char quote = rawTag.charAt(i++);
                    int valueStart = i;
                    while (i < rawTag.length() && rawTag.charAt(i) != quote) {
                        i++;
                    }
                    value = rawTag.substring(valueStart, i);
                    if (i < rawTag.length()) {
                        i++;
                    }
                } else {
                    int valueStart = i;
                    while (i < rawTag.length()
                            && !Character.isWhitespace(rawTag.charAt(i))
                            && rawTag.charAt(i) != '>') {
                        i++;
                    }
                    value = rawTag.substring(valueStart, i);
                }
            }
            attributes.put(name, value);
        }
        return attributes;
    }

    private static String tagName(String rawTag) {
        int i = 1;
        if (i < rawTag.length() && rawTag.charAt(i) == '/') {
            i++;
        }
        int start = i;
        while (i < rawTag.length()
                && (Character.isLetterOrDigit(rawTag.charAt(i))
                || rawTag.charAt(i) == '-')) {
            i++;
        }
        if (i == start) {
            return null;
        }
        return rawTag.substring(start, i).toLowerCase(Locale.US);
    }

    private static int findTagEnd(String text, int start) {
        char quote = 0;
        for (int i = start + 1; i < text.length(); i++) {
            char c = text.charAt(i);
            if (quote != 0) {
                if (c == quote) {
                    quote = 0;
                }
            } else if (c == '"' || c == '\'') {
                quote = c;
            } else if (c == '>') {
                return i;
            }
        }
        return -1;
    }

    private static boolean isHtmlBlockStart(String trimmed) {
        if (!trimmed.startsWith("<") || trimmed.length() < 2) {
            return false;
        }
        char second = trimmed.charAt(1);
        return Character.isLetter(second) || second == '/' || second == '!';
    }

    private static boolean isHorizontalRule(String trimmed) {
        String compact = trimmed.replace(" ", "").replace("\t", "");
        if (compact.length() < 3) {
            return false;
        }
        char marker = compact.charAt(0);
        if (marker != '-' && marker != '*' && marker != '_') {
            return false;
        }
        for (int i = 1; i < compact.length(); i++) {
            if (compact.charAt(i) != marker) {
                return false;
            }
        }
        return true;
    }

    private static boolean isIndentedCode(String line) {
        return line.startsWith("    ") || line.startsWith("\t");
    }

    private static String dedentCode(String line) {
        if (line.startsWith("\t")) {
            return line.substring(1);
        }
        return line.length() >= 4 ? line.substring(4) : line.trim();
    }

    private static int indentOf(String line) {
        int indent = 0;
        while (indent < line.length()
                && (line.charAt(indent) == ' ' || line.charAt(indent) == '\t')) {
            indent += line.charAt(indent) == '\t' ? 4 : 1;
        }
        return indent;
    }

    private static String dedent(String line, int amount) {
        int remove = 0;
        int width = 0;
        while (remove < line.length() && width < amount
                && (line.charAt(remove) == ' ' || line.charAt(remove) == '\t')) {
            width += line.charAt(remove) == '\t' ? 4 : 1;
            remove++;
        }
        return line.substring(remove);
    }

    private static int findMatchingBracket(String text, int start) {
        int depth = 0;
        for (int i = start; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '\\') {
                i++;
            } else if (c == '`') {
                int close = text.indexOf('`', i + 1);
                if (close > i) {
                    i = close;
                }
            } else if (c == '[') {
                depth++;
            } else if (c == ']') {
                depth--;
                if (depth == 0) {
                    return i;
                }
            }
        }
        return -1;
    }

    private static int findMatchingParen(String text, int start) {
        int depth = 0;
        char quote = 0;
        for (int i = start; i < text.length(); i++) {
            char c = text.charAt(i);
            if (quote != 0) {
                if (c == quote && text.charAt(i - 1) != '\\') {
                    quote = 0;
                }
            } else if (c == '"' || c == '\'') {
                quote = c;
            } else if (c == '(') {
                depth++;
            } else if (c == ')') {
                depth--;
                if (depth == 0) {
                    return i;
                }
            }
        }
        return -1;
    }

    private static int findClosing(String text, String marker, int from) {
        int index = text.indexOf(marker, from);
        while (index >= 0) {
            if (index == 0 || text.charAt(index - 1) != '\\') {
                return index;
            }
            index = text.indexOf(marker, index + marker.length());
        }
        return -1;
    }

    private static int findEmphasisClose(String text, char marker, int from) {
        for (int i = from; i < text.length(); i++) {
            if (text.charAt(i) == marker && text.charAt(i - 1) != '\\'
                    && !Character.isWhitespace(text.charAt(i - 1))) {
                if (marker == '_' && i + 1 < text.length()
                        && Character.isLetterOrDigit(text.charAt(i + 1))) {
                    continue;
                }
                return i;
            }
        }
        return -1;
    }

    private static String plainText(String markdown) {
        String text = markdown == null ? "" : markdown;
        text = text.replaceAll("!\\[([^\\]]*)\\]\\([^)]*\\)", "$1");
        text = text.replaceAll("\\[([^\\]]+)\\]\\([^)]*\\)", "$1");
        text = text.replaceAll("\\[([^\\]]+)\\]\\[[^\\]]*\\]", "$1");
        text = text.replaceAll("<[^>]+>", "");
        text = text.replace("**", "").replace("__", "")
                .replace("~~", "").replace("==", "")
                .replace("`", "").replace("*", "").replace("_", "");
        return text.trim();
    }

    private static String uniqueSlug(String plain, Context context) {
        StringBuilder slug = new StringBuilder();
        String lower = plain.toLowerCase(Locale.US);
        for (int i = 0; i < lower.length(); i++) {
            char c = lower.charAt(i);
            if (Character.isLetterOrDigit(c)) {
                slug.append(c);
            } else if (c == ' ' || c == '-' || c == '_') {
                if (slug.length() > 0
                        && slug.charAt(slug.length() - 1) != '-') {
                    slug.append('-');
                }
            }
        }
        String base = slug.toString();
        while (base.endsWith("-")) {
            base = base.substring(0, base.length() - 1);
        }
        if (base.isEmpty()) {
            base = "section";
        }
        String id = base;
        int suffix = 2;
        while (!context.usedIds.add(id)) {
            id = base + "-" + suffix;
            suffix++;
        }
        return id;
    }

    private static String normalizeRef(String ref) {
        return ref == null ? "" : ref.trim().toLowerCase(Locale.US)
                .replaceAll("\\s+", " ");
    }

    private static String stripAngle(String value) {
        if (value != null && value.startsWith("<") && value.endsWith(">")) {
            return value.substring(1, value.length() - 1);
        }
        return value;
    }

    private static String stripQuotes(String value) {
        if (value.length() >= 2) {
            char first = value.charAt(0);
            char last = value.charAt(value.length() - 1);
            if ((first == '"' && last == '"') || (first == '\'' && last == '\'')) {
                return value.substring(1, value.length() - 1);
            }
        }
        return value;
    }

    private static String joinWithSpace(List<String> lines) {
        StringBuilder out = new StringBuilder();
        for (String line : lines) {
            if (out.length() > 0) {
                out.append(' ');
            }
            out.append(line.trim());
        }
        return out.toString();
    }

    private static String trimTrailingNewlines(String text) {
        int end = text.length();
        while (end > 0 && text.charAt(end - 1) == '\n') {
            end--;
        }
        return text.substring(0, end);
    }

    private static String trimUrlPunctuation(String url) {
        int end = url.length();
        while (end > 0) {
            char c = url.charAt(end - 1);
            if (c == '.' || c == ',' || c == ';' || c == ':' || c == '!'
                    || c == '?' || c == ')' || c == ']' || c == '}') {
                end--;
            } else {
                break;
            }
        }
        return url.substring(0, end);
    }

    private static boolean startsWithIgnoreCase(String text, String prefix, int offset) {
        return offset + prefix.length() <= text.length()
                && text.regionMatches(true, offset, prefix, 0, prefix.length());
    }

    private static int countRun(String text, int start, char target) {
        int count = 0;
        while (start + count < text.length()
                && text.charAt(start + count) == target) {
            count++;
        }
        return count;
    }

    private static String repeatChar(char c, int count) {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < count; i++) {
            out.append(c);
        }
        return out.toString();
    }

    private static boolean isPunctuation(char c) {
        return "!\"#$%&'()*+,-./:;<=>?@[\\]^_`{|}~".indexOf(c) >= 0;
    }

    public static String escapeHtml(String text) {
        if (text == null) {
            return "";
        }
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            switch (c) {
                case '&':
                    out.append("&amp;");
                    break;
                case '<':
                    out.append("&lt;");
                    break;
                case '>':
                    out.append("&gt;");
                    break;
                default:
                    out.append(c);
                    break;
            }
        }
        return out.toString();
    }

    public static String escapeAttr(String text) {
        if (text == null) {
            return "";
        }
        return escapeHtml(text).replace("\"", "&quot;");
    }
}
