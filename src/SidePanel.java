import android.content.Context;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.List;

public final class SidePanel extends ScrollView {

    public interface Listener {
        void onNew();
        void onOpen();
        void onRecent(String location);
        void onOutlineItem(OutlineParser.Item item);
        void onSettings();
        void onRename();
        void onInfo();
        void onFormat();
        void onValidate();
        void onSort();
        void onEncoding();
        void onLineEnding();
        void onPreviewFolder();
        void onSaveAs();
        void onCloseTab();
    }

    private final ThemeManager themes;
    private final Listener listener;
    private final LinearLayout content;

    public SidePanel(Context context, ThemeManager themes, Listener listener) {
        super(context);
        this.themes = themes;
        this.listener = listener;
        setFillViewport(true);
        content = new LinearLayout(context);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(14), dp(16), dp(14), dp(24));
        addView(content, new LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        setVisibility(GONE);
    }

    public void rebuildLeft(List<String> recents, List<OutlineParser.Item> outline) {
        begin("TextEditor");
        action("＋  New file", new Runnable() {
            public void run() { listener.onNew(); }
        });
        action("📂  Open file", new Runnable() {
            public void run() { listener.onOpen(); }
        });
        action("⚙  Settings", new Runnable() {
            public void run() { listener.onSettings(); }
        });
        section("Recent");
        if (recents == null || recents.isEmpty()) {
            muted("No recent files");
        } else {
            for (final String recent : recents) {
                action(recentLabel(recent), new Runnable() {
                    public void run() { listener.onRecent(recent); }
                });
            }
        }
        section("Outline");
        if (outline == null || outline.isEmpty()) {
            muted("Nothing to outline");
        } else {
            for (final OutlineParser.Item item : outline) {
                String indent = "";
                for (int i = 1; i < item.level && i < 6; i++) indent += "  ";
                action(indent + item.title + "   ·" + item.line, new Runnable() {
                    public void run() { listener.onOutlineItem(item); }
                });
            }
        }
    }

    public void rebuildRight(OpenDocument doc) {
        begin(doc == null ? "File" : doc.title);
        if (doc == null) {
            muted("No document open");
            return;
        }
        muted(doc.kind.label() + " · " + doc.encodingLabel() + " · "
                + doc.lineEndingLabel() + (doc.dirty ? " · unsaved" : ""));
        section("File");
        action("✎  Rename", new Runnable() {
            public void run() { listener.onRename(); }
        });
        action("💾  Save as", new Runnable() {
            public void run() { listener.onSaveAs(); }
        });
        action("ℹ  File info", new Runnable() {
            public void run() { listener.onInfo(); }
        });
        action("✕  Close tab", new Runnable() {
            public void run() { listener.onCloseTab(); }
        });
        section("Tools");
        if (doc.kind.supportsFormat()) {
            action("🧹  Format", new Runnable() {
                public void run() { listener.onFormat(); }
            });
        }
        if (doc.kind.supportsValidate()) {
            action("✓  Validate syntax", new Runnable() {
                public void run() { listener.onValidate(); }
            });
        }
        if (doc.kind.supportsSort()) {
            action("⇅  Sort lines", new Runnable() {
                public void run() { listener.onSort(); }
            });
        }
        section("Encoding");
        action("Encoding: " + doc.encodingLabel(), new Runnable() {
            public void run() { listener.onEncoding(); }
        });
        action("Line ending: " + doc.lineEndingLabel(), new Runnable() {
            public void run() { listener.onLineEnding(); }
        });
        if (doc.kind.supportsPreview()) {
            section("Preview");
            action("📁  Preview folder", new Runnable() {
                public void run() { listener.onPreviewFolder(); }
            });
        }
    }

    private void begin(String title) {
        content.removeAllViews();
        setBackgroundColor(themes.theme().surface);
        TextView view = text(title, 19, themes.theme().text, true);
        view.setSingleLine(true);
        view.setPadding(0, 0, 0, dp(12));
        content.addView(view);
    }

    private void section(String title) {
        TextView view = text(title.toUpperCase(), 11, themes.theme().muted, true);
        view.setPadding(0, dp(18), 0, dp(6));
        content.addView(view);
    }

    private void muted(String value) {
        TextView view = text(value, 13, themes.theme().muted, false);
        view.setPadding(0, dp(4), 0, dp(4));
        content.addView(view);
    }

    private void action(String label, final Runnable action) {
        TextView view = text(label, 15, themes.theme().text, false);
        view.setSingleLine(true);
        view.setGravity(Gravity.CENTER_VERTICAL);
        view.setPadding(dp(10), dp(11), dp(10), dp(11));
        view.setBackground(themes.roundedBackground(
                themes.theme().surfaceVariant, 0, 10f));
        view.setClickable(true);
        view.setOnClickListener(new OnClickListener() {
            public void onClick(View v) { action.run(); }
        });
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        params.bottomMargin = dp(6);
        content.addView(view, params);
    }

    private TextView text(String value, float size, int color, boolean bold) {
        TextView view = new TextView(getContext());
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(color);
        if (bold) view.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return view;
    }

    private static String recentLabel(String location) {
        String value = location == null ? "" : location;
        int slash = Math.max(value.lastIndexOf('/'), value.lastIndexOf("%2F"));
        String name = slash >= 0 ? value.substring(slash + 1) : value;
        try {
            name = java.net.URLDecoder.decode(name, "UTF-8");
        } catch (Exception ignored) {
        }
        return name.isEmpty() ? value : name;
    }

    private int dp(float value) {
        return themes.dp(value);
    }
}
