import android.app.Activity;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;

import java.util.ArrayList;
import java.util.List;

public final class ThemeManager {

    public interface Listener {
        void onThemeChanged(AppTheme theme, AppSettings settings);
    }

    private final Context context;
    private final SettingsStore store;
    private final List<Listener> listeners = new ArrayList<Listener>();
    private AppTheme currentTheme;

    public ThemeManager(Context context, SettingsStore store) {
        this.context = context.getApplicationContext();
        this.store = store;
        this.currentTheme = store.settings().resolvedTheme(isSystemDark());
    }

    public AppSettings settings() {
        return store.settings();
    }

    public SettingsStore store() {
        return store;
    }

    public AppTheme theme() {
        return currentTheme;
    }

    public SyntaxTheme syntaxTheme() {
        return currentTheme.syntaxTheme();
    }

    public PreviewTheme previewTheme() {
        if (settings().previewFollowEditorTheme) {
            return currentTheme.previewTheme();
        }
        return currentTheme.dark ? PreviewTheme.dark() : PreviewTheme.light();
    }

    public boolean isSystemDark() {
        int mode = context.getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK;
        return mode == Configuration.UI_MODE_NIGHT_YES;
    }

    public void addListener(Listener listener) {
        if (listener != null && !listeners.contains(listener)) {
            listeners.add(listener);
        }
    }

    public void removeListener(Listener listener) {
        listeners.remove(listener);
    }

    public void setThemeId(String themeId) {
        AppTheme theme = AppTheme.byId(themeId);
        settings().setTheme(theme);
        settings().followSystemTheme = false;
        refresh(true);
    }

    public void setFollowSystemTheme(boolean follow) {
        settings().followSystemTheme = follow;
        refresh(true);
    }

    public void updateSettings(AppSettings newSettings) {
        settings().copyFrom(newSettings);
        refresh(true);
    }

    public void settingsChanged() {
        refresh(true);
    }

    public void refreshFromSystem() {
        refresh(false);
    }

    private void refresh(boolean persist) {
        settings().normalize();
        currentTheme = settings().resolvedTheme(isSystemDark());
        if (persist) {
            store.scheduleSave();
        }
        for (Listener listener : new ArrayList<Listener>(listeners)) {
            listener.onThemeChanged(currentTheme, settings());
        }
    }

    public Typeface typeface() {
        switch (settings().fontFamily) {
            case SANS:
                return Typeface.SANS_SERIF;
            case SERIF:
                return Typeface.SERIF;
            case MONOSPACE:
            default:
                return Typeface.MONOSPACE;
        }
    }

    public void applyWindow(Activity activity) {
        if (activity == null) {
            return;
        }
        Window window = activity.getWindow();
        window.setStatusBarColor(currentTheme.toolbar);
        window.setNavigationBarColor(currentTheme.background);
        if (Build.VERSION.SDK_INT >= 23) {
            int flags = window.getDecorView().getSystemUiVisibility();
            if (currentTheme.dark) {
                flags &= ~View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
            } else {
                flags |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
            }
            if (Build.VERSION.SDK_INT >= 26) {
                if (currentTheme.dark) {
                    flags &= ~View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
                } else {
                    flags |= View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
                }
            }
            window.getDecorView().setSystemUiVisibility(flags);
        }
        if (settings().keepScreenOn) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        }
    }

    public void applyEditor(CodeEditText editor) {
        if (editor == null) {
            return;
        }
        editor.applySettings(settings().editor);
        editor.setEditorColors(currentTheme.editorBackground,
                currentTheme.editorText, currentTheme.gutterBackground,
                currentTheme.gutterText, currentTheme.currentLine,
                currentTheme.divider);
        editor.setTypeface(typeface());
        editor.setLineSpacing(0f, settings().lineHeightMultiplier);
        editor.setHighlightColor(currentTheme.selection);
    }

    public GradientDrawable roundedBackground(int fillColor, int strokeColor,
                                               float radiusDp) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setShape(GradientDrawable.RECTANGLE);
        drawable.setColor(fillColor);
        drawable.setCornerRadius(dp(radiusDp));
        if (strokeColor != 0) {
            drawable.setStroke(Math.max(1, dp(1)), strokeColor);
        }
        return drawable;
    }

    public GradientDrawable cardBackground(boolean selected) {
        return roundedBackground(currentTheme.surface,
                selected ? currentTheme.accent : currentTheme.border, 12f);
    }

    public GradientDrawable inputBackground() {
        return roundedBackground(currentTheme.surfaceVariant,
                currentTheme.border, 10f);
    }

    public int dp(float value) {
        float density = context.getResources().getDisplayMetrics().density;
        return Math.round(value * density);
    }
}
