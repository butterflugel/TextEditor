import java.util.Locale;

public final class PreviewTheme {

    public boolean dark;
    public int background;
    public int surface;
    public int text;
    public int muted;
    public int accent;
    public int border;
    public int codeBackground;
    public int codeText;
    public int quoteBorder;
    public int tableHeaderBackground;
    public int error;
    public int warning;

    public PreviewTheme copy() {
        PreviewTheme other = new PreviewTheme();
        other.dark = dark;
        other.background = background;
        other.surface = surface;
        other.text = text;
        other.muted = muted;
        other.accent = accent;
        other.border = border;
        other.codeBackground = codeBackground;
        other.codeText = codeText;
        other.quoteBorder = quoteBorder;
        other.tableHeaderBackground = tableHeaderBackground;
        other.error = error;
        other.warning = warning;
        return other;
    }

    public String cssColor(int color) {
        return String.format(Locale.US, "#%06X", color & 0xFFFFFF);
    }

    public static PreviewTheme dark() {
        PreviewTheme theme = new PreviewTheme();
        theme.dark = true;
        theme.background = 0xFF121212;
        theme.surface = 0xFF1C1C1E;
        theme.text = 0xFFE8E8E8;
        theme.muted = 0xFF9A9AA3;
        theme.accent = 0xFF82AAFF;
        theme.border = 0xFF333338;
        theme.codeBackground = 0xFF1E1E24;
        theme.codeText = 0xFFC3E88D;
        theme.quoteBorder = 0xFF82AAFF;
        theme.tableHeaderBackground = 0xFF24242A;
        theme.error = 0xFFF07178;
        theme.warning = 0xFFFFCB6B;
        return theme;
    }

    public static PreviewTheme light() {
        PreviewTheme theme = new PreviewTheme();
        theme.dark = false;
        theme.background = 0xFFFFFFFF;
        theme.surface = 0xFFF6F6F8;
        theme.text = 0xFF1B1B1F;
        theme.muted = 0xFF666670;
        theme.accent = 0xFF1D4ED8;
        theme.border = 0xFFDDDDDD;
        theme.codeBackground = 0xFFF1F1F4;
        theme.codeText = 0xFF15803D;
        theme.quoteBorder = 0xFF1D4ED8;
        theme.tableHeaderBackground = 0xFFF1F1F4;
        theme.error = 0xFFBE123C;
        theme.warning = 0xFFB45309;
        return theme;
    }
}
