import \u0061ndroid.graphics.Typeface;

public final class SyntaxTheme {

    public int keyword;
    public int type;
    public int string;
    public int comment;
    public int number;
    public int annotation;
    public int property;
    public int tag;
    public int attribute;
    public int function;
    public int heading;
    public int link;
    public int code;
    public int strong;
    public int emphasis;
    public int variable;

    public int colorFor(SyntaxHighlighter.TokenType tokenType) {
        switch (tokenType) {
            case KEYWORD:
                return keyword;
            case TYPE:
                return type;
            case STRING:
                return string;
            case COMMENT:
                return comment;
            case NUMBER:
                return number;
            case ANNOTATION:
                return annotation;
            case PROPERTY:
                return property;
            case TAG:
                return tag;
            case ATTRIBUTE:
                return attribute;
            case FUNCTION:
                return function;
            case HEADING:
                return heading;
            case LINK:
                return link;
            case CODE:
                return code;
            case STRONG:
                return strong;
            case EMPHASIS:
                return emphasis;
            case VARIABLE:
                return variable;
            default:
                return keyword;
        }
    }

    public int styleFor(SyntaxHighlighter.TokenType tokenType) {
        switch (tokenType) {
            case HEADING:
            case STRONG:
            case TAG:
                return Typeface.BOLD;
            case COMMENT:
            case EMPHASIS:
                return Typeface.ITALIC;
            default:
                return Typeface.NORMAL;
        }
    }

    public static SyntaxTheme dark() {
        SyntaxTheme theme = new SyntaxTheme();
        theme.keyword = 0xFFC792EA;
        theme.type = 0xFFFFCB6B;
        theme.string = 0xFFC3E88D;
        theme.comment = 0xFF7A8699;
        theme.number = 0xFFF78C6C;
        theme.annotation = 0xFF89DDFF;
        theme.property = 0xFF82AAFF;
        theme.tag = 0xFFF07178;
        theme.attribute = 0xFFFFCB6B;
        theme.function = 0xFF82AAFF;
        theme.heading = 0xFF82AAFF;
        theme.link = 0xFF89DDFF;
        theme.code = 0xFFC3E88D;
        theme.strong = 0xFFFFFFFF;
        theme.emphasis = 0xFFFFCB6B;
        theme.variable = 0xFFF78C6C;
        return theme;
    }

    public static SyntaxTheme light() {
        SyntaxTheme theme = new SyntaxTheme();
        theme.keyword = 0xFF7C3AED;
        theme.type = 0xFFB45309;
        theme.string = 0xFF15803D;
        theme.comment = 0xFF64748B;
        theme.number = 0xFFC2410C;
        theme.annotation = 0xFF0369A1;
        theme.property = 0xFF1D4ED8;
        theme.tag = 0xFFBE123C;
        theme.attribute = 0xFFB45309;
        theme.function = 0xFF1D4ED8;
        theme.heading = 0xFF1D4ED8;
        theme.link = 0xFF0369A1;
        theme.code = 0xFF15803D;
        theme.strong = 0xFF111827;
        theme.emphasis = 0xFFB45309;
        theme.variable = 0xFFC2410C;
        return theme;
    }
}
