public final class AppSettings {

    public enum FontFamily {
        MONOSPACE("monospace", "Monospace"),
        SANS("sans", "Sans"),
        SERIF("serif", "Serif");

        public final String id;
        public final String label;

        FontFamily(String id, String label) {
            this.id = id;
            this.label = label;
        }

        public static FontFamily fromId(String id) {
            if (id != null) {
                for (FontFamily family : values()) {
                    if (family.id.equalsIgnoreCase(id.trim())) {
                        return family;
                    }
                }
            }
            return MONOSPACE;
        }
    }

    // Appearance
    public String themeId = AppTheme.defaultDark().id;
    public boolean followSystemTheme = false;
    public String lightThemeId = AppTheme.defaultLight().id;
    public String darkThemeId = AppTheme.defaultDark().id;
    public FontFamily fontFamily = FontFamily.MONOSPACE;
    public float lineHeightMultiplier = 1.15f;

    // Editor
    public final EditorSettings editor = new EditorSettings();

    // Files and session
    public boolean restoreSession = true;
    public boolean confirmCloseDirty = true;
    public boolean autosaveSession = true;
    public int autosaveIntervalSeconds = 15;
    public String defaultKindId = DocKind.TEXT.id();
    public String defaultCharset = "UTF-8";
    public String defaultLineEnding = TextCodec.LineEnding.LF.name();
    public boolean defaultBom = false;

    // Preview
    public boolean previewDebugDefault = false;
    public boolean previewFollowEditorTheme = true;

    // Search defaults
    public boolean searchCaseSensitive = false;
    public boolean searchWholeWord = false;
    public boolean searchRegex = false;

    // Behaviour
    public boolean keepScreenOn = false;
    public boolean hapticFeedback = true;
    public boolean animations = true;

    public AppTheme resolvedTheme(boolean systemDark) {
        if (followSystemTheme) {
            return AppTheme.byId(systemDark ? darkThemeId : lightThemeId);
        }
        return AppTheme.byId(themeId);
    }

    public void setTheme(AppTheme theme) {
        if (theme == null) {
            return;
        }
        themeId = theme.id;
        if (theme.dark) {
            darkThemeId = theme.id;
        } else {
            lightThemeId = theme.id;
        }
    }

    public AppSettings copy() {
        AppSettings other = new AppSettings();
        other.copyFrom(this);
        return other;
    }

    public void copyFrom(AppSettings other) {
        if (other == null) {
            return;
        }
        themeId = other.themeId;
        followSystemTheme = other.followSystemTheme;
        lightThemeId = other.lightThemeId;
        darkThemeId = other.darkThemeId;
        fontFamily = other.fontFamily == null ? FontFamily.MONOSPACE : other.fontFamily;
        lineHeightMultiplier = other.lineHeightMultiplier;
        editor.copyFrom(other.editor);
        restoreSession = other.restoreSession;
        confirmCloseDirty = other.confirmCloseDirty;
        autosaveSession = other.autosaveSession;
        autosaveIntervalSeconds = other.autosaveIntervalSeconds;
        defaultKindId = other.defaultKindId;
        defaultCharset = other.defaultCharset;
        defaultLineEnding = other.defaultLineEnding;
        defaultBom = other.defaultBom;
        previewDebugDefault = other.previewDebugDefault;
        previewFollowEditorTheme = other.previewFollowEditorTheme;
        searchCaseSensitive = other.searchCaseSensitive;
        searchWholeWord = other.searchWholeWord;
        searchRegex = other.searchRegex;
        keepScreenOn = other.keepScreenOn;
        hapticFeedback = other.hapticFeedback;
        animations = other.animations;
        normalize();
    }

    public void normalize() {
        if (!AppTheme.isKnownId(themeId)) {
            themeId = AppTheme.defaultDark().id;
        }
        if (!AppTheme.isKnownId(lightThemeId)
                || AppTheme.byId(lightThemeId).dark) {
            lightThemeId = AppTheme.defaultLight().id;
        }
        if (!AppTheme.isKnownId(darkThemeId)
                || !AppTheme.byId(darkThemeId).dark) {
            darkThemeId = AppTheme.defaultDark().id;
        }
        if (fontFamily == null) {
            fontFamily = FontFamily.MONOSPACE;
        }
        lineHeightMultiplier = clamp(lineHeightMultiplier, 1.0f, 1.8f);
        editor.copyFrom(editor);
        autosaveIntervalSeconds = Math.max(5, Math.min(300, autosaveIntervalSeconds));
        defaultKindId = DocKind.fromId(defaultKindId).id();
        if (defaultCharset == null || defaultCharset.trim().isEmpty()) {
            defaultCharset = "UTF-8";
        }
        defaultLineEnding = TextCodec.LineEnding.fromName(defaultLineEnding).name();
    }

    private static float clamp(float value, float min, float max) {
        if (Float.isNaN(value)) {
            return min;
        }
        return Math.max(min, Math.min(max, value));
    }
}
