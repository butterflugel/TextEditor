import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public final class AppTheme {

    public final String id;
    public final String label;
    public final boolean dark;

    public int background;
    public int surface;
    public int surfaceVariant;
    public int toolbar;
    public int tabBar;
    public int tabActive;
    public int tabInactive;
    public int text;
    public int muted;
    public int accent;
    public int onAccent;
    public int border;
    public int divider;
    public int editorBackground;
    public int editorText;
    public int gutterBackground;
    public int gutterText;
    public int currentLine;
    public int selection;
    public int searchHighlight;
    public int error;
    public int warning;
    public int success;

    private int syntaxKeyword;
    private int syntaxString;
    private int syntaxComment;
    private int syntaxNumber;
    private int syntaxType;
    private int syntaxFunction;
    private int syntaxTag;

    private AppTheme(String id, String label, boolean dark) {
        this.id = id;
        this.label = label;
        this.dark = dark;
    }

    public SyntaxTheme syntaxTheme() {
        SyntaxTheme theme = dark ? SyntaxTheme.dark() : SyntaxTheme.light();
        if (syntaxKeyword != 0) {
            theme.keyword = syntaxKeyword;
        }
        if (syntaxString != 0) {
            theme.string = syntaxString;
            theme.code = syntaxString;
        }
        if (syntaxComment != 0) {
            theme.comment = syntaxComment;
        }
        if (syntaxNumber != 0) {
            theme.number = syntaxNumber;
            theme.variable = syntaxNumber;
        }
        if (syntaxType != 0) {
            theme.type = syntaxType;
            theme.attribute = syntaxType;
            theme.emphasis = syntaxType;
        }
        if (syntaxFunction != 0) {
            theme.function = syntaxFunction;
            theme.property = syntaxFunction;
            theme.heading = syntaxFunction;
            theme.link = syntaxFunction;
        }
        if (syntaxTag != 0) {
            theme.tag = syntaxTag;
        }
        theme.strong = editorText;
        return theme;
    }

    public PreviewTheme previewTheme() {
        PreviewTheme theme = dark ? PreviewTheme.dark() : PreviewTheme.light();
        theme.dark = dark;
        theme.background = background;
        theme.surface = surface;
        theme.text = text;
        theme.muted = muted;
        theme.accent = accent;
        theme.border = border;
        theme.codeBackground = editorBackground;
        theme.codeText = syntaxString != 0 ? syntaxString : theme.codeText;
        theme.quoteBorder = accent;
        theme.tableHeaderBackground = surfaceVariant;
        theme.error = error;
        theme.warning = warning;
        return theme;
    }

    public static List<AppTheme> all() {
        List<AppTheme> themes = new ArrayList<AppTheme>();
        themes.add(midnight());
        themes.add(amoled());
        themes.add(ocean());
        themes.add(forest());
        themes.add(paper());
        themes.add(rose());
        return Collections.unmodifiableList(themes);
    }

    public static AppTheme byId(String id) {
        if (id != null) {
            for (AppTheme theme : all()) {
                if (theme.id.equalsIgnoreCase(id.trim())) {
                    return theme;
                }
            }
        }
        return midnight();
    }

    public static boolean isKnownId(String id) {
        if (id == null) {
            return false;
        }
        for (AppTheme theme : all()) {
            if (theme.id.equalsIgnoreCase(id.trim())) {
                return true;
            }
        }
        return false;
    }

    public static AppTheme defaultDark() {
        return midnight();
    }

    public static AppTheme defaultLight() {
        return paper();
    }

    private static AppTheme midnight() {
        AppTheme theme = new AppTheme("midnight", "Midnight", true);
        theme.background = 0xFF121212;
        theme.surface = 0xFF1C1C1E;
        theme.surfaceVariant = 0xFF24242A;
        theme.toolbar = 0xFF1A1A1C;
        theme.tabBar = 0xFF161618;
        theme.tabActive = 0xFF24242A;
        theme.tabInactive = 0xFF161618;
        theme.text = 0xFFE8E8E8;
        theme.muted = 0xFF9A9AA3;
        theme.accent = 0xFF82AAFF;
        theme.onAccent = 0xFF0B1020;
        theme.border = 0xFF333338;
        theme.divider = 0xFF2A2A2E;
        theme.editorBackground = 0xFF121212;
        theme.editorText = 0xFFE8E8E8;
        theme.gutterBackground = 0xFF161618;
        theme.gutterText = 0xFF6E6E78;
        theme.currentLine = 0xFF1E1E24;
        theme.selection = 0xFF2D4A7A;
        theme.searchHighlight = 0xFF6B5B1E;
        theme.error = 0xFFF07178;
        theme.warning = 0xFFFFCB6B;
        theme.success = 0xFFC3E88D;
        return theme;
    }

    private static AppTheme amoled() {
        AppTheme theme = new AppTheme("amoled", "AMOLED", true);
        theme.background = 0xFF000000;
        theme.surface = 0xFF0A0A0A;
        theme.surfaceVariant = 0xFF141414;
        theme.toolbar = 0xFF050505;
        theme.tabBar = 0xFF000000;
        theme.tabActive = 0xFF171717;
        theme.tabInactive = 0xFF000000;
        theme.text = 0xFFF2F2F2;
        theme.muted = 0xFF8E8E93;
        theme.accent = 0xFF7DD3FC;
        theme.onAccent = 0xFF001018;
        theme.border = 0xFF262626;
        theme.divider = 0xFF1C1C1C;
        theme.editorBackground = 0xFF000000;
        theme.editorText = 0xFFF2F2F2;
        theme.gutterBackground = 0xFF000000;
        theme.gutterText = 0xFF5C5C63;
        theme.currentLine = 0xFF101014;
        theme.selection = 0xFF164E63;
        theme.searchHighlight = 0xFF713F12;
        theme.error = 0xFFFB7185;
        theme.warning = 0xFFFBBF24;
        theme.success = 0xFF86EFAC;
        theme.syntaxKeyword = 0xFFC4B5FD;
        theme.syntaxString = 0xFF86EFAC;
        theme.syntaxFunction = 0xFF7DD3FC;
        return theme;
    }

    private static AppTheme ocean() {
        AppTheme theme = new AppTheme("ocean", "Ocean", true);
        theme.background = 0xFF0B1622;
        theme.surface = 0xFF10202F;
        theme.surfaceVariant = 0xFF16293C;
        theme.toolbar = 0xFF0E1C2A;
        theme.tabBar = 0xFF0A141F;
        theme.tabActive = 0xFF183046;
        theme.tabInactive = 0xFF0A141F;
        theme.text = 0xFFDCE9F5;
        theme.muted = 0xFF8FA6BA;
        theme.accent = 0xFF38BDF8;
        theme.onAccent = 0xFF00141F;
        theme.border = 0xFF24425C;
        theme.divider = 0xFF1B3247;
        theme.editorBackground = 0xFF0B1622;
        theme.editorText = 0xFFDCE9F5;
        theme.gutterBackground = 0xFF0D1B29;
        theme.gutterText = 0xFF5E7A91;
        theme.currentLine = 0xFF12263A;
        theme.selection = 0xFF155E75;
        theme.searchHighlight = 0xFF854D0E;
        theme.error = 0xFFFB7185;
        theme.warning = 0xFFFACC15;
        theme.success = 0xFF4ADE80;
        theme.syntaxKeyword = 0xFF7DD3FC;
        theme.syntaxString = 0xFF6EE7B7;
        theme.syntaxComment = 0xFF64809A;
        theme.syntaxNumber = 0xFFFDBA74;
        theme.syntaxType = 0xFFFDE68A;
        theme.syntaxFunction = 0xFF93C5FD;
        theme.syntaxTag = 0xFFFCA5A5;
        return theme;
    }

    private static AppTheme forest() {
        AppTheme theme = new AppTheme("forest", "Forest", true);
        theme.background = 0xFF101613;
        theme.surface = 0xFF171F1A;
        theme.surfaceVariant = 0xFF1E2A21;
        theme.toolbar = 0xFF141C16;
        theme.tabBar = 0xFF0E130F;
        theme.tabActive = 0xFF223127;
        theme.tabInactive = 0xFF0E130F;
        theme.text = 0xFFE2EDE3;
        theme.muted = 0xFF96A89A;
        theme.accent = 0xFF86C98F;
        theme.onAccent = 0xFF07130A;
        theme.border = 0xFF2E4034;
        theme.divider = 0xFF243329;
        theme.editorBackground = 0xFF101613;
        theme.editorText = 0xFFE2EDE3;
        theme.gutterBackground = 0xFF121A14;
        theme.gutterText = 0xFF66796B;
        theme.currentLine = 0xFF182219;
        theme.selection = 0xFF2F5D3A;
        theme.searchHighlight = 0xFF6B5B1E;
        theme.error = 0xFFF08A80;
        theme.warning = 0xFFE8C468;
        theme.success = 0xFF9BD49B;
        theme.syntaxKeyword = 0xFFB5C99A;
        theme.syntaxString = 0xFFD9ED92;
        theme.syntaxComment = 0xFF71816F;
        theme.syntaxNumber = 0xFFF4A261;
        theme.syntaxType = 0xFFE9C46A;
        theme.syntaxFunction = 0xFF95D5B2;
        theme.syntaxTag = 0xFFE5989B;
        return theme;
    }

    private static AppTheme paper() {
        AppTheme theme = new AppTheme("paper", "Paper", false);
        theme.background = 0xFFFFFFFF;
        theme.surface = 0xFFF6F6F8;
        theme.surfaceVariant = 0xFFECECF0;
        theme.toolbar = 0xFFFAFAFC;
        theme.tabBar = 0xFFF1F1F4;
        theme.tabActive = 0xFFFFFFFF;
        theme.tabInactive = 0xFFF1F1F4;
        theme.text = 0xFF1B1B1F;
        theme.muted = 0xFF666670;
        theme.accent = 0xFF1D4ED8;
        theme.onAccent = 0xFFFFFFFF;
        theme.border = 0xFFDDDDDD;
        theme.divider = 0xFFE6E6EA;
        theme.editorBackground = 0xFFFFFFFF;
        theme.editorText = 0xFF1B1B1F;
        theme.gutterBackground = 0xFFF6F6F8;
        theme.gutterText = 0xFF9A9AA3;
        theme.currentLine = 0xFFF1F5FF;
        theme.selection = 0xFFBFDBFE;
        theme.searchHighlight = 0xFFFDE68A;
        theme.error = 0xFFBE123C;
        theme.warning = 0xFFB45309;
        theme.success = 0xFF15803D;
        return theme;
    }

    private static AppTheme rose() {
        AppTheme theme = new AppTheme("rose", "Rose", false);
        theme.background = 0xFFFFF7F8;
        theme.surface = 0xFFFDECEF;
        theme.surfaceVariant = 0xFFF9DCE2;
        theme.toolbar = 0xFFFFF1F3;
        theme.tabBar = 0xFFFCE4E9;
        theme.tabActive = 0xFFFFF7F8;
        theme.tabInactive = 0xFFFCE4E9;
        theme.text = 0xFF2B1A1E;
        theme.muted = 0xFF7A5A62;
        theme.accent = 0xFFBE3455;
        theme.onAccent = 0xFFFFFFFF;
        theme.border = 0xFFF0CBD3;
        theme.divider = 0xFFF5D8DE;
        theme.editorBackground = 0xFFFFF7F8;
        theme.editorText = 0xFF2B1A1E;
        theme.gutterBackground = 0xFFFDECEF;
        theme.gutterText = 0xFFB08A93;
        theme.currentLine = 0xFFFDE8EC;
        theme.selection = 0xFFFBCFE8;
        theme.searchHighlight = 0xFFFDE68A;
        theme.error = 0xFFBE123C;
        theme.warning = 0xFFB45309;
        theme.success = 0xFF15803D;
        theme.syntaxKeyword = 0xFF9D174D;
        theme.syntaxString = 0xFF166534;
        theme.syntaxComment = 0xFF9A7B83;
        theme.syntaxNumber = 0xFFC2410C;
        theme.syntaxType = 0xFF92400E;
        theme.syntaxFunction = 0xFFBE3455;
        theme.syntaxTag = 0xFFBE123C;
        return theme;
    }
}
