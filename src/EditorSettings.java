public final class EditorSettings {

    public boolean showLineNumbers = true;
    public boolean highlightCurrentLine = true;
    public boolean autoIndent = true;
    public boolean autoClosePairs = true;
    public boolean autoCloseAngleBrackets = false;
    public boolean indentAfterColon = false;
    public boolean useTabs = false;
    public boolean wrapText = true;
    public int tabWidth = 4;
    public float fontSizeSp = 14f;

    public EditorSettings copy() {
        EditorSettings other = new EditorSettings();
        other.copyFrom(this);
        return other;
    }

    public void copyFrom(EditorSettings other) {
        if (other == null) {
            return;
        }
        showLineNumbers = other.showLineNumbers;
        highlightCurrentLine = other.highlightCurrentLine;
        autoIndent = other.autoIndent;
        autoClosePairs = other.autoClosePairs;
        autoCloseAngleBrackets = other.autoCloseAngleBrackets;
        indentAfterColon = other.indentAfterColon;
        useTabs = other.useTabs;
        wrapText = other.wrapText;
        tabWidth = clampTabWidth(other.tabWidth);
        fontSizeSp = clampFontSize(other.fontSizeSp);
    }

    public String indentUnit() {
        if (useTabs) {
            return "\t";
        }
        StringBuilder builder = new StringBuilder();
        for (int i = 0; i < clampTabWidth(tabWidth); i++) {
            builder.append(' ');
        }
        return builder.toString();
    }

    public static int clampTabWidth(int value) {
        return Math.max(2, Math.min(8, value));
    }

    public static float clampFontSize(float value) {
        return Math.max(10f, Math.min(28f, value));
    }
}
