import \u0061ndroid.text.Editable;
import \u0061ndroid.text.Spannable;
import \u0061ndroid.text.style.ForegroundColorSpan;
import \u0061ndroid.text.style.StyleSpan;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public final class SyntaxHighlighter {

    public enum TokenType {
        KEYWORD,
        TYPE,
        STRING,
        COMMENT,
        NUMBER,
        ANNOTATION,
        PROPERTY,
        TAG,
        ATTRIBUTE,
        FUNCTION,
        HEADING,
        LINK,
        CODE,
        STRONG,
        EMPHASIS,
        VARIABLE
    }

    public static final class Token {
        public final int start;
        public final int end;
        public final TokenType type;

        public Token(int start, int end, TokenType type) {
            this.start = start;
            this.end = end;
            this.type = type;
        }
    }

    public static final class SyntaxSpan extends ForegroundColorSpan {
        public final TokenType type;

        public SyntaxSpan(int color, TokenType type) {
            super(color);
            this.type = type;
        }
    }

    public static final class SyntaxStyleSpan extends StyleSpan {
        public final TokenType type;

        public SyntaxStyleSpan(int style, TokenType type) {
            super(style);
            this.type = type;
        }
    }

    private static final int MAX_SPAN_CHUNK = 1500;
    private static final int MAX_SPANS = 12000;

    private SyntaxHighlighter() {
    }

    public static List<Token> tokenize(String text, DocKind kind) {
        String safeText = text == null ? "" : text;
        return new Scanner(safeText, kind, 0, safeText.length()).scan();
    }

    public static List<Token> tokenizeRange(String text, DocKind kind,
                                            int rangeStart, int rangeEnd) {
        String safeText = text == null ? "" : text;
        int start = clamp(rangeStart, 0, safeText.length());
        int end = clamp(rangeEnd, start, safeText.length());
        return new Scanner(safeText, kind, start, end).scan();
    }

    public static void apply(Editable editable, DocKind kind, SyntaxTheme theme) {
        if (editable == null) {
            return;
        }
        applyRange(editable, kind, theme, 0, editable.length());
    }

    public static void applyRange(Editable editable, DocKind kind, SyntaxTheme theme,
                                  int rangeStart, int rangeEnd) {
        if (editable == null || theme == null) {
            return;
        }
        String text = editable.toString();
        int start = lineStart(text, clamp(rangeStart, 0, text.length()));
        int end = lineEnd(text, clamp(rangeEnd, start, text.length()));
        removeSyntaxSpans(editable, start, end);
        List<Token> tokens = tokenizeRange(text, kind, start, end);
        int applied = 0;
        for (Token token : tokens) {
            int chunkStart = token.start;
            while (chunkStart < token.end && applied < MAX_SPANS) {
                int chunkEnd = Math.min(token.end, chunkStart + MAX_SPAN_CHUNK);
                editable.setSpan(new SyntaxSpan(theme.colorFor(token.type), token.type),
                        chunkStart, chunkEnd, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
                int style = theme.styleFor(token.type);
                if (style != 0 && applied < MAX_SPANS) {
                    editable.setSpan(new SyntaxStyleSpan(style, token.type),
                            chunkStart, chunkEnd, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
                    applied++;
                }
                applied++;
                chunkStart = chunkEnd;
            }
            if (applied >= MAX_SPANS) {
                break;
            }
        }
    }

    public static void clear(Editable editable) {
        if (editable != null) {
            removeSyntaxSpans(editable, 0, editable.length());
        }
    }

    private static void removeSyntaxSpans(Editable editable, int start, int end) {
        SyntaxSpan[] colorSpans = editable.getSpans(start, end, SyntaxSpan.class);
        for (SyntaxSpan span : colorSpans) {
            editable.removeSpan(span);
        }
        SyntaxStyleSpan[] styleSpans = editable.getSpans(start, end, SyntaxStyleSpan.class);
        for (SyntaxStyleSpan span : styleSpans) {
            editable.removeSpan(span);
        }
    }

    private static int lineStart(String text, int offset) {
        int index = text.lastIndexOf('\n', Math.max(0, offset - 1));
        return index < 0 ? 0 : index + 1;
    }

    private static int lineEnd(String text, int offset) {
        int index = text.indexOf('\n', offset);
        return index < 0 ? text.length() : index;
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    private static Set<String> wordSet(String words) {
        return new HashSet<String>(Arrays.asList(words.split(" ")));
    }

    private static final Set<String> JVM_KEYWORDS = wordSet(
            "abstract assert boolean break byte case catch char class const continue "
                    + "default do double else enum extends final finally float for goto if "
                    + "implements import instanceof int interface long native new package "
                    + "private protected public return short static strictfp super switch "
                    + "synchronized this throw throws transient try void volatile while var "
                    + "record sealed permits yield true false null fun val when object "
                    + "companion init constructor by lazy lateinit internal open override "
                    + "suspend inline reified out infix operator data inner tailrec");
    private static final Set<String> WEB_KEYWORDS = wordSet(
            "break case catch class const continue debugger default delete do else "
                    + "export extends false finally for function if import in instanceof "
                    + "new null return super switch this throw true try typeof var void "
                    + "while with yield let static await async of get set from as "
                    + "interface type enum namespace declare readonly abstract implements "
                    + "private protected public keyof infer is satisfies undefined NaN");
    private static final Set<String> C_KEYWORDS = wordSet(
            "auto break case char const continue default do double else enum extern "
                    + "float for goto if inline int long register restrict return short "
                    + "signed sizeof static struct switch typedef union unsigned void "
                    + "volatile while bool true false nullptr class template typename "
                    + "namespace using virtual friend operator new delete this throw try "
                    + "catch public private protected constexpr noexcept override final "
                    + "var string object dynamic async await foreach lock out ref params "
                    + "sealed internal partial readonly unsafe fixed checked unchecked");
    private static final Set<String> SYSTEMS_KEYWORDS = wordSet(
            "break case chan const continue default defer else fallthrough for func go "
                    + "goto if import interface map package range return select struct "
                    + "switch type var true false nil iota fn let mut pub impl trait "
                    + "match enum move ref self Self super where async await dyn loop "
                    + "in unsafe extern crate mod use as while");
    private static final Set<String> SCRIPT_KEYWORDS = wordSet(
            "and as assert async await break class continue def del elif else except "
                    + "False finally for from global if import in is lambda None nonlocal "
                    + "not or pass raise return True try while with yield print self cls "
                    + "function echo require include namespace use public private protected "
                    + "static final abstract interface extends implements new clone instanceof "
                    + "try catch throw finally switch case default foreach endif endwhile "
                    + "endfor endforeach declare global var const fn match enum");
    private static final Set<String> RUBY_KEYWORDS = wordSet(
            "alias and begin BEGIN break case class def defined do else elsif end END "
                    + "ensure false for if in module next nil not or redo rescue retry "
                    + "return self super then true undef unless until when while yield "
                    + "require require_relative attr_accessor attr_reader attr_writer "
                    + "include extend private protected public lambda proc raise puts");
    private static final Set<String> SQL_KEYWORDS = wordSet(
            "select from where insert into values update set delete create table view "
                    + "index drop alter add column primary key foreign references not null "
                    + "unique check default as on join left right inner outer full cross "
                    + "group by order having limit offset union all distinct and or in is "
                    + "like between exists case when then else end begin commit rollback "
                    + "transaction grant revoke truncate replace if exists cascade restrict");
    private static final Set<String> SHELL_KEYWORDS = wordSet(
            "if then else elif fi case esac for while until do done in function select "
                    + "time coproc echo printf read local export readonly declare typeset "
                    + "return break continue exit shift set unset source alias unalias test "
                    + "true false");
    private static final Set<String> CSS_VALUES = wordSet(
            "auto none inherit initial unset revert block inline flex grid hidden "
                    + "visible absolute relative fixed sticky static center left right "
                    + "bold normal italic underline pointer solid dashed dotted transparent "
                    + "currentColor wrap nowrap column row space-between space-around "
                    + "flex-start flex-end stretch baseline cover contain repeat no-repeat "
                    + "serif sans-serif monospace");
    private static final Set<String> DOCKER_KEYWORDS = wordSet(
            "FROM RUN CMD LABEL MAINTAINER EXPOSE ENV ADD COPY ENTRYPOINT VOLUME USER "
                    + "WORKDIR ARG ONBUILD STOPSIGNAL HEALTHCHECK SHELL");
    private static final Set<String> LOG_LEVELS = wordSet(
            "ERROR WARN WARNING INFO DEBUG TRACE FATAL SEVERE");

    private static final class Scanner {
        private final String text;
        private final DocKind kind;
        private final int length;
        private final int emitStart;
        private final int emitEnd;
        private final List<Token> tokens = new ArrayList<Token>();
        private int pos = 0;

        Scanner(String text, DocKind kind, int emitStart, int emitEnd) {
            this.text = text;
            this.kind = kind == null ? DocKind.TEXT : kind;
            this.length = text.length();
            this.emitStart = emitStart;
            this.emitEnd = emitEnd;
        }

        List<Token> scan() {
            switch (kind) {
                case MARKDOWN:
                    scanMarkdown();
                    break;
                case HTML:
                case XML:
                    scanMarkup();
                    break;
                case CSS:
                    scanCss();
                    break;
                case JSON:
                    scanJson();
                    break;
                case YAML:
                case TOML:
                case INI:
                    scanConfig();
                    break;
                case SQL:
                    scanSql();
                    break;
                case SHELL:
                    scanShell();
                    break;
                case CSV:
                    scanCsv();
                    break;
                case DOCKER:
                    scanDocker();
                    break;
                case MAKE:
                    scanMake();
                    break;
                case LOG:
                    scanLog();
                    break;
                case DIFF:
                    scanDiff();
                    break;
                case TEXT:
                    scanText();
                    break;
                default:
                    scanCode();
                    break;
            }
            return tokens;
        }

        private void add(TokenType type, int start, int end) {
            int safeStart = Math.max(start, emitStart);
            int safeEnd = Math.min(end, emitEnd);
            if (safeEnd > safeStart) {
                tokens.add(new Token(safeStart, safeEnd, type));
            }
        }

        private boolean startsWith(String prefix, int offset) {
            return text.startsWith(prefix, offset);
        }

        private char charAt(int offset) {
            return offset >= 0 && offset < length ? text.charAt(offset) : 0;
        }

        private boolean isIdentifierStart(char c) {
            return Character.isLetter(c) || c == '_' || c == '$';
        }

        private boolean isIdentifierPart(char c) {
            return Character.isLetterOrDigit(c) || c == '_' || c == '$';
        }

        private int scanIdentifier(int start) {
            int end = start;
            while (end < length && isIdentifierPart(text.charAt(end))) {
                end++;
            }
            return end;
        }

        private int skipWhitespace(int start) {
            int end = start;
            while (end < length && Character.isWhitespace(text.charAt(end))) {
                end++;
            }
            return end;
        }

        private int lineEndFrom(int start) {
            int index = text.indexOf('\n', start);
            return index < 0 ? length : index;
        }

        private int scanString(int start, boolean triple, boolean multiline) {
            char quote = text.charAt(start);
            if (triple && (startsWith("\"\"\"", start) || startsWith("'''", start))) {
                String marker = text.substring(start, start + 3);
                int close = text.indexOf(marker, start + 3);
                return close < 0 ? length : close + 3;
            }
            int i = start + 1;
            while (i < length) {
                char c = text.charAt(i);
                if (c == '\\') {
                    i += 2;
                    continue;
                }
                if (c == quote) {
                    return i + 1;
                }
                if (c == '\n' && !multiline) {
                    return i;
                }
                i++;
            }
            return length;
        }

        private int scanNumber(int start) {
            int i = start;
            if (startsWith("0x", i) || startsWith("0X", i)
                    || startsWith("0b", i) || startsWith("0B", i)
                    || startsWith("0o", i) || startsWith("0O", i)) {
                i += 2;
                while (i < length && (Character.isLetterOrDigit(text.charAt(i))
                        || text.charAt(i) == '_')) {
                    i++;
                }
                return i;
            }
            while (i < length) {
                char c = text.charAt(i);
                if (Character.isDigit(c) || c == '_' || c == '.') {
                    i++;
                } else if ((c == 'e' || c == 'E')
                        && i + 1 < length
                        && (Character.isDigit(text.charAt(i + 1))
                        || text.charAt(i + 1) == '+' || text.charAt(i + 1) == '-')) {
                    i += 2;
                } else if (Character.isLetter(c)) {
                    i++;
                } else {
                    break;
                }
            }
            return i;
        }

        private Set<String> keywordsForKind() {
            switch (kind) {
                case JAVA:
                case KOTLIN:
                case GRADLE:
                    return JVM_KEYWORDS;
                case JAVASCRIPT:
                case TYPESCRIPT:
                    return WEB_KEYWORDS;
                case C:
                case CPP:
                case CSHARP:
                    return C_KEYWORDS;
                case GO:
                case RUST:
                    return SYSTEMS_KEYWORDS;
                case RUBY:
                    return RUBY_KEYWORDS;
                default:
                    return SCRIPT_KEYWORDS;
            }
        }

        private void scanCode() {
            boolean hashComment = kind == DocKind.PYTHON || kind == DocKind.RUBY
                    || kind == DocKind.PHP;
            boolean slashComment = kind != DocKind.PYTHON && kind != DocKind.RUBY;
            boolean triple = kind == DocKind.PYTHON;
            boolean multilineString = kind == DocKind.JAVASCRIPT
                    || kind == DocKind.TYPESCRIPT || kind == DocKind.GO
                    || kind == DocKind.KOTLIN;
            boolean preprocessor = kind == DocKind.C || kind == DocKind.CPP;
            Set<String> keywords = keywordsForKind();
            while (pos < length) {
                char c = text.charAt(pos);
                int start = pos;
                if (kind == DocKind.PHP && (startsWith("<?php", pos) || startsWith("?>", pos))) {
                    pos += startsWith("<?php", pos) ? 5 : 2;
                    add(TokenType.TAG, start, pos);
                } else if (slashComment && startsWith("//", pos)) {
                    pos = lineEndFrom(pos);
                    add(TokenType.COMMENT, start, pos);
                } else if (slashComment && startsWith("/*", pos)) {
                    int close = text.indexOf("*/", pos + 2);
                    pos = close < 0 ? length : close + 2;
                    add(TokenType.COMMENT, start, pos);
                } else if (kind == DocKind.RUBY && startsWith("=begin", pos)
                        && (pos == 0 || text.charAt(pos - 1) == '\n')) {
                    int close = text.indexOf("\n=end", pos);
                    pos = close < 0 ? length : lineEndFrom(close + 1);
                    add(TokenType.COMMENT, start, pos);
                } else if (preprocessor && c == '#'
                        && (pos == 0 || text.charAt(pos - 1) == '\n'
                        || isOnlyWhitespaceBeforeOnLine(pos))) {
                    pos++;
                    pos = skipWhitespace(pos);
                    int wordEnd = scanIdentifier(pos);
                    add(TokenType.ANNOTATION, start, wordEnd);
                    pos = wordEnd;
                    int afterSpace = skipWhitespace(pos);
                    if (charAt(afterSpace) == '<') {
                        int close = text.indexOf('>', afterSpace);
                        int end = close < 0 ? lineEndFrom(afterSpace) : close + 1;
                        add(TokenType.STRING, afterSpace, end);
                        pos = end;
                    }
                } else if (hashComment && c == '#') {
                    pos = lineEndFrom(pos);
                    add(TokenType.COMMENT, start, pos);
                } else if (c == '"' || c == '\'' || c == '`') {
                    if (kind == DocKind.RUST && c == '\''
                            && isIdentifierStart(charAt(pos + 1))) {
                        int wordEnd = scanIdentifier(pos + 1);
                        if (charAt(wordEnd) != '\'') {
                            pos++;
                            continue;
                        }
                    }
                    pos = scanString(pos, triple, multilineString && c == '`');
                    add(TokenType.STRING, start, pos);
                } else if (Character.isDigit(c)
                        || (c == '.' && Character.isDigit(charAt(pos + 1)))) {
                    pos = scanNumber(pos);
                    add(TokenType.NUMBER, start, pos);
                } else if (c == '@' && isIdentifierStart(charAt(pos + 1))) {
                    pos = scanIdentifier(pos + 1);
                    add(TokenType.ANNOTATION, start, pos);
                } else if (c == '$' && (kind == DocKind.PHP || kind == DocKind.SHELL)
                        && isIdentifierStart(charAt(pos + 1))) {
                    pos = scanIdentifier(pos + 1);
                    add(TokenType.VARIABLE, start, pos);
                } else if (kind == DocKind.RUBY && c == ':'
                        && isIdentifierStart(charAt(pos + 1))
                        && charAt(pos - 1) != ':') {
                    pos = scanIdentifier(pos + 1);
                    add(TokenType.PROPERTY, start, pos);
                } else if (isIdentifierStart(c)) {
                    int wordEnd = scanIdentifier(pos);
                    String word = text.substring(pos, wordEnd);
                    if (kind == DocKind.PYTHON && wordEnd < length
                            && (text.charAt(wordEnd) == '"' || text.charAt(wordEnd) == '\'')
                            && isPythonStringPrefix(word)) {
                        pos = scanString(wordEnd, triple, false);
                        add(TokenType.STRING, start, pos);
                        continue;
                    }
                    pos = wordEnd;
                    int afterSpace = skipWhitespace(pos);
                    if (keywords.contains(word)) {
                        add(TokenType.KEYWORD, start, pos);
                    } else if ((kind == DocKind.JAVASCRIPT || kind == DocKind.TYPESCRIPT)
                            && charAt(afterSpace) == ':'
                            && charAt(afterSpace + 1) != ':') {
                        add(TokenType.PROPERTY, start, pos);
                    } else if (charAt(afterSpace) == '(') {
                        add(TokenType.FUNCTION, start, pos);
                    } else if (Character.isUpperCase(word.charAt(0))) {
                        add(TokenType.TYPE, start, pos);
                    }
                } else {
                    pos++;
                }
            }
        }

        private boolean isPythonStringPrefix(String word) {
            String lower = word.toLowerCase(Locale.US);
            return lower.equals("f") || lower.equals("r") || lower.equals("b")
                    || lower.equals("fr") || lower.equals("rf")
                    || lower.equals("br") || lower.equals("rb");
        }

        private boolean isOnlyWhitespaceBeforeOnLine(int offset) {
            for (int i = offset - 1; i >= 0 && text.charAt(i) != '\n'; i--) {
                if (!Character.isWhitespace(text.charAt(i))) {
                    return false;
                }
            }
            return true;
        }

        private void scanMarkup() {
            while (pos < length) {
                int start = pos;
                if (startsWith("<!--", pos)) {
                    int close = text.indexOf("-->", pos + 4);
                    pos = close < 0 ? length : close + 3;
                    add(TokenType.COMMENT, start, pos);
                } else if (startsWith("<![CDATA[", pos)) {
                    int close = text.indexOf("]]>", pos + 9);
                    pos = close < 0 ? length : close + 3;
                    add(TokenType.STRING, start, pos);
                } else if (text.charAt(pos) == '<') {
                    pos++;
                    if (charAt(pos) == '/' || charAt(pos) == '!' || charAt(pos) == '?') {
                        pos++;
                    }
                    int nameStart = pos;
                    while (pos < length && (Character.isLetterOrDigit(text.charAt(pos))
                            || text.charAt(pos) == '-' || text.charAt(pos) == '_'
                            || text.charAt(pos) == ':' || text.charAt(pos) == '.')) {
                        pos++;
                    }
                    add(TokenType.TAG, start, Math.max(pos, nameStart));
                    scanTagAttributes();
                } else if (text.charAt(pos) == '&') {
                    int semi = text.indexOf(';', pos);
                    int end = semi > pos && semi - pos <= 12 ? semi + 1 : pos + 1;
                    add(TokenType.ANNOTATION, start, end);
                    pos = end;
                } else {
                    pos++;
                }
            }
        }

        private void scanTagAttributes() {
            while (pos < length) {
                char c = text.charAt(pos);
                int start = pos;
                if (c == '>') {
                    pos++;
                    add(TokenType.TAG, start, pos);
                    return;
                }
                if (c == '/' && charAt(pos + 1) == '>') {
                    pos += 2;
                    add(TokenType.TAG, start, pos);
                    return;
                }
                if (c == '"' || c == '\'') {
                    pos = scanString(pos, false, false);
                    add(TokenType.STRING, start, pos);
                } else if (isIdentifierStart(c) || c == ':' || c == '@') {
                    pos++;
                    while (pos < length && (Character.isLetterOrDigit(text.charAt(pos))
                            || text.charAt(pos) == '-' || text.charAt(pos) == '_'
                            || text.charAt(pos) == ':' || text.charAt(pos) == '.'
                            || text.charAt(pos) == '@')) {
                        pos++;
                    }
                    add(TokenType.ATTRIBUTE, start, pos);
                } else {
                    pos++;
                }
            }
        }

        private void scanCss() {
            int depth = 0;
            while (pos < length) {
                char c = text.charAt(pos);
                int start = pos;
                if (startsWith("/*", pos)) {
                    int close = text.indexOf("*/", pos + 2);
                    pos = close < 0 ? length : close + 2;
                    add(TokenType.COMMENT, start, pos);
                } else if (startsWith("//", pos)) {
                    pos = lineEndFrom(pos);
                    add(TokenType.COMMENT, start, pos);
                } else if (c == '"' || c == '\'') {
                    pos = scanString(pos, false, false);
                    add(TokenType.STRING, start, pos);
                } else if (c == '{') {
                    depth++;
                    pos++;
                } else if (c == '}') {
                    depth = Math.max(0, depth - 1);
                    pos++;
                } else if (c == '@' && isIdentifierStart(charAt(pos + 1))) {
                    pos = scanIdentifier(pos + 1);
                    while (pos < length && text.charAt(pos) == '-') {
                        pos = scanIdentifier(pos + 1);
                    }
                    add(TokenType.ANNOTATION, start, pos);
                } else if ((c == '.' || c == '#') && isIdentifierStart(charAt(pos + 1))) {
                    if (c == '#' && isHexColor(pos)) {
                        pos++;
                        while (pos < length && isHexDigit(text.charAt(pos))) {
                            pos++;
                        }
                        add(TokenType.NUMBER, start, pos);
                    } else {
                        pos = scanCssName(pos + 1);
                        add(TokenType.TYPE, start, pos);
                    }
                } else if (Character.isDigit(c)
                        || (c == '.' && Character.isDigit(charAt(pos + 1)))
                        || (c == '-' && Character.isDigit(charAt(pos + 1)))) {
                    pos = scanNumber(c == '-' ? pos + 1 : pos);
                    pos = scanCssName(pos);
                    if (charAt(pos) == '%') {
                        pos++;
                    }
                    add(TokenType.NUMBER, start, pos);
                } else if (isIdentifierStart(c) || c == '-') {
                    pos = scanCssName(c == '-' ? pos + 1 : pos);
                    String word = text.substring(start, pos);
                    int afterSpace = skipWhitespace(pos);
                    if (depth > 0 && charAt(afterSpace) == ':') {
                        add(TokenType.PROPERTY, start, pos);
                    } else if (charAt(afterSpace) == '(') {
                        add(TokenType.FUNCTION, start, pos);
                    } else if (CSS_VALUES.contains(word)) {
                        add(TokenType.KEYWORD, start, pos);
                    } else if (depth == 0) {
                        add(TokenType.TAG, start, pos);
                    }
                } else {
                    pos++;
                }
            }
        }

        private int scanCssName(int start) {
            int end = start;
            while (end < length && (Character.isLetterOrDigit(text.charAt(end))
                    || text.charAt(end) == '-' || text.charAt(end) == '_')) {
                end++;
            }
            return end;
        }

        private boolean isHexColor(int start) {
            int count = 0;
            int i = start + 1;
            while (i < length && isHexDigit(text.charAt(i))) {
                count++;
                i++;
            }
            return count == 3 || count == 4 || count == 6 || count == 8;
        }

        private boolean isHexDigit(char c) {
            return Character.isDigit(c) || (c >= 'a' && c <= 'f')
                    || (c >= 'A' && c <= 'F');
        }

        private void scanJson() {
            while (pos < length) {
                char c = text.charAt(pos);
                int start = pos;
                if (startsWith("//", pos)) {
                    pos = lineEndFrom(pos);
                    add(TokenType.COMMENT, start, pos);
                } else if (startsWith("/*", pos)) {
                    int close = text.indexOf("*/", pos + 2);
                    pos = close < 0 ? length : close + 2;
                    add(TokenType.COMMENT, start, pos);
                } else if (c == '"' || c == '\'') {
                    pos = scanString(pos, false, false);
                    int afterSpace = skipWhitespace(pos);
                    add(charAt(afterSpace) == ':' ? TokenType.PROPERTY : TokenType.STRING,
                            start, pos);
                } else if (Character.isDigit(c)
                        || (c == '-' && Character.isDigit(charAt(pos + 1)))) {
                    pos = scanNumber(c == '-' ? pos + 1 : pos);
                    add(TokenType.NUMBER, start, pos);
                } else if (isIdentifierStart(c)) {
                    pos = scanIdentifier(pos);
                    String word = text.substring(start, pos);
                    if (word.equals("true") || word.equals("false") || word.equals("null")) {
                        add(TokenType.KEYWORD, start, pos);
                    } else {
                        add(TokenType.PROPERTY, start, pos);
                    }
                } else {
                    pos++;
                }
            }
        }

        private void scanConfig() {
            int lineStart = 0;
            while (lineStart <= length) {
                int lineEnd = lineEndFrom(lineStart);
                scanConfigLine(lineStart, lineEnd);
                if (lineEnd >= length) {
                    break;
                }
                lineStart = lineEnd + 1;
            }
            pos = length;
        }

        private void scanConfigLine(int lineStart, int lineEnd) {
            int i = lineStart;
            while (i < lineEnd && Character.isWhitespace(text.charAt(i))) {
                i++;
            }
            if (i >= lineEnd) {
                return;
            }
            char first = text.charAt(i);
            if (first == '#' || first == ';') {
                add(TokenType.COMMENT, i, lineEnd);
                return;
            }
            if (first == '[') {
                int close = text.indexOf(']', i);
                if (close > i && close < lineEnd) {
                    add(TokenType.HEADING, i, close + 1);
                    i = close + 1;
                }
            }
            int separator = -1;
            boolean inString = false;
            char quote = 0;
            for (int j = i; j < lineEnd; j++) {
                char c = text.charAt(j);
                if (inString) {
                    if (c == quote && text.charAt(j - 1) != '\\') {
                        inString = false;
                    }
                } else if (c == '"' || c == '\'') {
                    inString = true;
                    quote = c;
                } else if (c == '#' && kind == DocKind.YAML
                        && j > i && Character.isWhitespace(text.charAt(j - 1))) {
                    break;
                } else if (c == ':' || c == '=') {
                    separator = j;
                    break;
                }
            }
            int valueStart = i;
            if (separator > i) {
                int keyEnd = separator;
                while (keyEnd > i && Character.isWhitespace(text.charAt(keyEnd - 1))) {
                    keyEnd--;
                }
                add(TokenType.PROPERTY, i, keyEnd);
                valueStart = separator + 1;
            }
            scanConfigValue(valueStart, lineEnd);
        }

        private void scanConfigValue(int start, int lineEnd) {
            int i = start;
            while (i < lineEnd) {
                char c = text.charAt(i);
                int tokenStart = i;
                if ((c == '#' || c == ';')
                        && (i == start || Character.isWhitespace(text.charAt(i - 1)))) {
                    add(TokenType.COMMENT, i, lineEnd);
                    return;
                }
                if (c == '"' || c == '\'') {
                    i = Math.min(scanString(i, false, false), lineEnd);
                    add(TokenType.STRING, tokenStart, i);
                } else if (Character.isDigit(c)
                        || (c == '-' && Character.isDigit(charAt(i + 1)))) {
                    i = Math.min(scanNumber(c == '-' ? i + 1 : i), lineEnd);
                    add(TokenType.NUMBER, tokenStart, i);
                } else if (isIdentifierStart(c)) {
                    i = Math.min(scanIdentifier(i), lineEnd);
                    String word = text.substring(tokenStart, i);
                    String lower = word.toLowerCase(Locale.US);
                    if (lower.equals("true") || lower.equals("false")
                            || lower.equals("null") || lower.equals("yes")
                            || lower.equals("no") || lower.equals("on")
                            || lower.equals("off")) {
                        add(TokenType.KEYWORD, tokenStart, i);
                    }
                } else if ((c == '&' || c == '*') && isIdentifierStart(charAt(i + 1))) {
                    i = Math.min(scanIdentifier(i + 1), lineEnd);
                    add(TokenType.ANNOTATION, tokenStart, i);
                } else {
                    i++;
                }
            }
        }

        private void scanSql() {
            while (pos < length) {
                char c = text.charAt(pos);
                int start = pos;
                if (startsWith("--", pos)) {
                    pos = lineEndFrom(pos);
                    add(TokenType.COMMENT, start, pos);
                } else if (startsWith("/*", pos)) {
                    int close = text.indexOf("*/", pos + 2);
                    pos = close < 0 ? length : close + 2;
                    add(TokenType.COMMENT, start, pos);
                } else if (c == '\'' || c == '"' || c == '`') {
                    pos = scanString(pos, false, false);
                    add(c == '\'' ? TokenType.STRING : TokenType.PROPERTY, start, pos);
                } else if (Character.isDigit(c)) {
                    pos = scanNumber(pos);
                    add(TokenType.NUMBER, start, pos);
                } else if (isIdentifierStart(c)) {
                    pos = scanIdentifier(pos);
                    String word = text.substring(start, pos).toLowerCase(Locale.US);
                    int afterSpace = skipWhitespace(pos);
                    if (SQL_KEYWORDS.contains(word)) {
                        add(TokenType.KEYWORD, start, pos);
                    } else if (charAt(afterSpace) == '(') {
                        add(TokenType.FUNCTION, start, pos);
                    }
                } else {
                    pos++;
                }
            }
        }

        private void scanShell() {
            boolean commandPosition = true;
            while (pos < length) {
                char c = text.charAt(pos);
                int start = pos;
                if (c == '\n' || c == ';' || c == '|' || c == '&') {
                    commandPosition = true;
                    pos++;
                } else if (c == '#') {
                    pos = lineEndFrom(pos);
                    add(TokenType.COMMENT, start, pos);
                } else if (c == '"' || c == '\'') {
                    pos = scanString(pos, false, false);
                    add(TokenType.STRING, start, pos);
                    commandPosition = false;
                } else if (c == '$') {
                    if (charAt(pos + 1) == '{') {
                        int close = text.indexOf('}', pos + 2);
                        pos = close < 0 ? lineEndFrom(pos) : close + 1;
                    } else if (isIdentifierStart(charAt(pos + 1))) {
                        pos = scanIdentifier(pos + 1);
                    } else {
                        pos = Math.min(length, pos + 2);
                    }
                    add(TokenType.VARIABLE, start, pos);
                    commandPosition = false;
                } else if (Character.isDigit(c)) {
                    pos = scanNumber(pos);
                    add(TokenType.NUMBER, start, pos);
                    commandPosition = false;
                } else if (isIdentifierStart(c) || c == '-' || c == '/' || c == '.') {
                    pos++;
                    while (pos < length && (Character.isLetterOrDigit(text.charAt(pos))
                            || text.charAt(pos) == '-' || text.charAt(pos) == '_'
                            || text.charAt(pos) == '/' || text.charAt(pos) == '.')) {
                        pos++;
                    }
                    String word = text.substring(start, pos);
                    if (SHELL_KEYWORDS.contains(word)) {
                        add(TokenType.KEYWORD, start, pos);
                    } else if (commandPosition) {
                        add(TokenType.FUNCTION, start, pos);
                    } else if (charAt(pos) == '=') {
                        add(TokenType.PROPERTY, start, pos);
                    }
                    commandPosition = false;
                } else {
                    if (!Character.isWhitespace(c)) {
                        commandPosition = false;
                    }
                    pos++;
                }
            }
        }

        private void scanCsv() {
            boolean firstLine = true;
            int lineStart = 0;
            while (lineStart <= length) {
                int lineEnd = lineEndFrom(lineStart);
                int i = lineStart;
                while (i < lineEnd) {
                    char c = text.charAt(i);
                    int start = i;
                    if (c == '"') {
                        i = Math.min(scanString(i, false, false), lineEnd);
                        add(firstLine ? TokenType.PROPERTY : TokenType.STRING, start, i);
                    } else if (c == ',' || c == ';' || c == '\t' || c == '|') {
                        i++;
                        add(TokenType.ANNOTATION, start, i);
                    } else if (Character.isDigit(c)
                            || (c == '-' && Character.isDigit(charAt(i + 1)))) {
                        i = Math.min(scanNumber(c == '-' ? i + 1 : i), lineEnd);
                        add(TokenType.NUMBER, start, i);
                    } else if (firstLine && !Character.isWhitespace(c)) {
                        while (i < lineEnd && text.charAt(i) != ','
                                && text.charAt(i) != ';' && text.charAt(i) != '\t') {
                            i++;
                        }
                        add(TokenType.PROPERTY, start, i);
                    } else {
                        i++;
                    }
                }
                firstLine = false;
                if (lineEnd >= length) {
                    break;
                }
                lineStart = lineEnd + 1;
            }
            pos = length;
        }

        private void scanDocker() {
            int lineStart = 0;
            while (lineStart <= length) {
                int lineEnd = lineEndFrom(lineStart);
                int i = lineStart;
                while (i < lineEnd && Character.isWhitespace(text.charAt(i))) {
                    i++;
                }
                if (i < lineEnd && text.charAt(i) == '#') {
                    add(TokenType.COMMENT, i, lineEnd);
                } else if (i < lineEnd && Character.isLetter(text.charAt(i))) {
                    int wordEnd = scanIdentifier(i);
                    String word = text.substring(i, wordEnd).toUpperCase(Locale.US);
                    if (DOCKER_KEYWORDS.contains(word)) {
                        add(TokenType.KEYWORD, i, wordEnd);
                    }
                    scanConfigValue(wordEnd, lineEnd);
                } else {
                    scanConfigValue(i, lineEnd);
                }
                if (lineEnd >= length) {
                    break;
                }
                lineStart = lineEnd + 1;
            }
            pos = length;
        }

        private void scanMake() {
            int lineStart = 0;
            while (lineStart <= length) {
                int lineEnd = lineEndFrom(lineStart);
                int i = lineStart;
                if (i < lineEnd && text.charAt(i) != '\t') {
                    int hash = text.indexOf('#', i);
                    int scanEnd = hash >= i && hash < lineEnd ? hash : lineEnd;
                    int colon = text.indexOf(':', i);
                    int equals = text.indexOf('=', i);
                    if (colon > i && colon < scanEnd
                            && (equals < 0 || colon < equals)) {
                        add(TokenType.PROPERTY, i, colon);
                    } else if (equals > i && equals < scanEnd) {
                        int keyEnd = equals;
                        while (keyEnd > i && Character.isWhitespace(text.charAt(keyEnd - 1))) {
                            keyEnd--;
                        }
                        add(TokenType.PROPERTY, i, keyEnd);
                    }
                    scanMakeVariables(i, scanEnd);
                    if (hash >= i && hash < lineEnd) {
                        add(TokenType.COMMENT, hash, lineEnd);
                    }
                } else {
                    scanMakeVariables(i, lineEnd);
                }
                if (lineEnd >= length) {
                    break;
                }
                lineStart = lineEnd + 1;
            }
            pos = length;
        }

        private void scanMakeVariables(int start, int lineEnd) {
            int i = start;
            while (i < lineEnd) {
                if (text.charAt(i) == '$' && i + 1 < lineEnd
                        && (text.charAt(i + 1) == '(' || text.charAt(i + 1) == '{')) {
                    char closeChar = text.charAt(i + 1) == '(' ? ')' : '}';
                    int close = text.indexOf(closeChar, i + 2);
                    int end = close > i && close < lineEnd ? close + 1 : lineEnd;
                    add(TokenType.VARIABLE, i, end);
                    i = end;
                } else {
                    i++;
                }
            }
        }

        private void scanLog() {
            while (pos < length) {
                char c = text.charAt(pos);
                int start = pos;
                if (c == '"' || c == '\'') {
                    pos = scanString(pos, false, false);
                    add(TokenType.STRING, start, pos);
                } else if (Character.isDigit(c)) {
                    pos = scanNumber(pos);
                    add(TokenType.NUMBER, start, pos);
                } else if (Character.isLetter(c)) {
                    pos = scanIdentifier(pos);
                    String word = text.substring(start, pos).toUpperCase(Locale.US);
                    if (LOG_LEVELS.contains(word)) {
                        add(TokenType.KEYWORD, start, pos);
                    }
                } else {
                    pos++;
                }
            }
        }

        private void scanDiff() {
            int lineStart = 0;
            while (lineStart <= length) {
                int lineEnd = lineEndFrom(lineStart);
                if (lineStart < lineEnd) {
                    if (startsWith("@@", lineStart)) {
                        add(TokenType.HEADING, lineStart, lineEnd);
                    } else if (startsWith("diff ", lineStart)
                            || startsWith("index ", lineStart)
                            || startsWith("---", lineStart)
                            || startsWith("+++", lineStart)) {
                        add(TokenType.ANNOTATION, lineStart, lineEnd);
                    } else if (text.charAt(lineStart) == '+') {
                        add(TokenType.STRING, lineStart, lineEnd);
                    } else if (text.charAt(lineStart) == '-') {
                        add(TokenType.KEYWORD, lineStart, lineEnd);
                    }
                }
                if (lineEnd >= length) {
                    break;
                }
                lineStart = lineEnd + 1;
            }
            pos = length;
        }

        private void scanText() {
            while (pos < length) {
                if (startsWith("http://", pos) || startsWith("https://", pos)) {
                    int start = pos;
                    while (pos < length && !Character.isWhitespace(text.charAt(pos))) {
                        pos++;
                    }
                    add(TokenType.LINK, start, pos);
                } else {
                    pos++;
                }
            }
        }

        private void scanMarkdown() {
            boolean inFence = false;
            int lineStart = 0;
            while (lineStart <= length) {
                int lineEnd = lineEndFrom(lineStart);
                int i = lineStart;
                while (i < lineEnd && i - lineStart < 3 && text.charAt(i) == ' ') {
                    i++;
                }
                if (startsWith("```", i) || startsWith("~~~", i)) {
                    add(TokenType.CODE, lineStart, lineEnd);
                    inFence = !inFence;
                } else if (inFence) {
                    add(TokenType.CODE, lineStart, lineEnd);
                } else if (i < lineEnd && text.charAt(i) == '#') {
                    add(TokenType.HEADING, lineStart, lineEnd);
                } else if (i < lineEnd && text.charAt(i) == '>') {
                    add(TokenType.COMMENT, lineStart, lineEnd);
                } else {
                    scanMarkdownInline(lineStart, lineEnd);
                }
                if (lineEnd >= length) {
                    break;
                }
                lineStart = lineEnd + 1;
            }
            pos = length;
        }

        private void scanMarkdownInline(int lineStart, int lineEnd) {
            int i = lineStart;
            while (i < lineEnd && Character.isWhitespace(text.charAt(i))) {
                i++;
            }
            if (i < lineEnd && (text.charAt(i) == '-' || text.charAt(i) == '*'
                    || text.charAt(i) == '+')
                    && i + 1 < lineEnd && text.charAt(i + 1) == ' ') {
                add(TokenType.ANNOTATION, i, i + 1);
                i++;
            } else if (i < lineEnd && Character.isDigit(text.charAt(i))) {
                int j = i;
                while (j < lineEnd && Character.isDigit(text.charAt(j))) {
                    j++;
                }
                if (j < lineEnd && (text.charAt(j) == '.' || text.charAt(j) == ')')) {
                    add(TokenType.ANNOTATION, i, j + 1);
                    i = j + 1;
                }
            }
            while (i < lineEnd) {
                int start = i;
                if (text.charAt(i) == '`') {
                    int close = text.indexOf('`', i + 1);
                    int end = close > i && close < lineEnd ? close + 1 : lineEnd;
                    add(TokenType.CODE, start, end);
                    i = end;
                } else if (startsWith("**", i) || startsWith("__", i)) {
                    String marker = text.substring(i, i + 2);
                    int close = text.indexOf(marker, i + 2);
                    if (close > i && close + 2 <= lineEnd) {
                        add(TokenType.STRONG, start, close + 2);
                        i = close + 2;
                    } else {
                        i += 2;
                    }
                } else if (text.charAt(i) == '*' || text.charAt(i) == '_') {
                    char marker = text.charAt(i);
                    int close = text.indexOf(marker, i + 1);
                    if (close > i + 1 && close < lineEnd) {
                        add(TokenType.EMPHASIS, start, close + 1);
                        i = close + 1;
                    } else {
                        i++;
                    }
                } else if (text.charAt(i) == '['
                        || (text.charAt(i) == '!' && charAt(i + 1) == '[')) {
                    int bracket = text.charAt(i) == '!' ? i + 1 : i;
                    int closeBracket = text.indexOf(']', bracket);
                    if (closeBracket > bracket && closeBracket < lineEnd
                            && charAt(closeBracket + 1) == '(') {
                        int closeParen = text.indexOf(')', closeBracket + 2);
                        if (closeParen > closeBracket && closeParen < lineEnd) {
                            add(TokenType.LINK, start, closeParen + 1);
                            i = closeParen + 1;
                            continue;
                        }
                    }
                    i++;
                } else if (startsWith("http://", i) || startsWith("https://", i)) {
                    while (i < lineEnd && !Character.isWhitespace(text.charAt(i))) {
                        i++;
                    }
                    add(TokenType.LINK, start, i);
                } else {
                    i++;
                }
            }
        }
    }
}
