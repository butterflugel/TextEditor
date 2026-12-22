package com.butterflugel.pocketpad;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.WebView;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.Toast;

import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;

public class MainActivity extends Activity {

    private static final int REQ_OPEN = 1;
    private static final int REQ_SAVE = 2;

    private EditText editor;
    private WebView preview;
    private Button themeBtn;
    private boolean dark = false;
    private boolean previewOpen = false;
    private Uri currentUri = null;
    private String docName = "untitled.txt";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xFFFFFFFF);

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setPadding(8, 8, 8, 8);
        bar.setBackgroundColor(0xFFECEFF4);

        Button openBtn = makeBtn("Open");
        Button saveBtn = makeBtn("Save");
        Button prevBtn = makeBtn("Preview");
        themeBtn = makeBtn("Night");

        bar.addView(openBtn, weight());
        bar.addView(saveBtn, weight());
        bar.addView(prevBtn, weight());
        bar.addView(themeBtn, weight());
        root.addView(bar);

        editor = new EditText(this);
        editor.setInputType(InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        editor.setTypeface(android.graphics.Typeface.MONOSPACE);
        editor.setTextSize(14);
        editor.setGravity(Gravity.TOP | Gravity.START);
        editor.setPadding(16, 16, 16, 16);
        editor.setBackgroundColor(0xFFFFFFFF);
        editor.setTextColor(0xFF171A21);
        editor.setHorizontallyScrolling(false);

        preview = new WebView(this);
        preview.setVisibility(View.GONE);

        FrameLayout content = new FrameLayout(this);
        content.addView(editor, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        content.addView(preview, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        root.addView(content, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        setContentView(root);

        openBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                pickOpen();
            }
        });
        saveBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                pickSave();
            }
        });
        prevBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                togglePreview();
            }
        });
        themeBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                toggleTheme();
            }
        });

        setTheme(false);
        editor.requestFocus();
    }

    private Button makeBtn(String text) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextSize(13);
        return b;
    }

    private LinearLayout.LayoutParams weight() {
        return new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
    }

    private void setTheme(boolean night) {
        dark = night;
        int bg = night ? 0xFF0F1116 : 0xFFFFFFFF;
        int text = night ? 0xFFE7E9F0 : 0xFF171A21;
        int barBg = night ? 0xFF161922 : 0xFFECEFF4;
        editor.setBackgroundColor(bg);
        editor.setTextColor(text);
        themeBtn.setText(night ? "Day" : "Night");
        View root = (View) editor.getParent().getParent();
        root.setBackgroundColor(bg);
    }

    private void toggleTheme() {
        setTheme(!dark);
    }

    private void togglePreview() {
        if (!previewOpen) {
            preview.loadDataWithBaseURL(null, editor.getText().toString(),
                    "text/html", "UTF-8", null);
            preview.setVisibility(View.VISIBLE);
            editor.setVisibility(View.GONE);
            previewOpen = true;
        } else {
            preview.setVisibility(View.GONE);
            editor.setVisibility(View.VISIBLE);
            previewOpen = false;
            editor.requestFocus();
        }
    }

    private void pickOpen() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("*/*");
        startActivityForResult(i, REQ_OPEN);
    }

    private void pickSave() {
        Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("text/plain");
        i.putExtra(Intent.EXTRA_TITLE, docName);
        startActivityForResult(i, REQ_SAVE);
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (res != RESULT_OK || data == null || data.getData() == null) return;
        Uri uri = data.getData();

        if (req == REQ_OPEN) {
            try {
                getContentResolver().takePersistableUriPermission(uri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION);
            } catch (Exception ignored) {}
            try {
                InputStream in = getContentResolver().openInputStream(uri);
                byte[] buf = new byte[1024];
                StringBuilder sb = new StringBuilder();
                int n;
                while ((n = in.read(buf)) > 0) {
                    sb.append(new String(buf, 0, n, StandardCharsets.UTF_8));
                }
                in.close();
                editor.setText(sb.toString());
                currentUri = uri;
                docName = uri.getLastPathSegment();
                if (docName == null) docName = "untitled.txt";
                toast("Opened " + docName);
            } catch (Exception e) {
                toast("Could not open file");
            }
        } else if (req == REQ_SAVE) {
            try {
                OutputStream out = getContentResolver().openOutputStream(uri);
                out.write(editor.getText().toString().getBytes(StandardCharsets.UTF_8));
                out.close();
                currentUri = uri;
                docName = uri.getLastPathSegment();
                if (docName == null) docName = "untitled.txt";
                toast("Saved " + docName);
            } catch (Exception e) {
                toast("Save failed");
            }
        }
    }

    private void toast(String msg) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
    }
}
