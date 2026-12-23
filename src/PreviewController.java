import android.content.Context;
import android.graphics.Bitmap;
import android.net.Uri;
import android.net.http.SslError;
import android.os.Build;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.ConsoleMessage;
import android.webkit.DownloadListener;
import android.webkit.SslErrorHandler;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public final class PreviewController {

    public interface Listener {
        void onExternalLink(String url);

        void onLocalDocument(String relativePath, String path, String uri);

        void onNotice(String message);

        void onDebugChanged(String debugText);

        void onTitleChanged(String title);

        void onLoadingChanged(boolean loading);

        void onFindResult(int activeMatch, int totalMatches);
    }

    private static final String PREVIEW_HOST = "preview.texteditor.local";
    private static final String PREVIEW_PREFIX = "/__preview__/";
    private static final int MAX_CONSOLE_MESSAGES = 100;

    private final Context context;
    private final Listener listener;
    private final WebView webView;
    private final PreviewAssetResolver resolver;
    private final List<String> consoleMessages = new ArrayList<String>();
    private final List<String> errors = new ArrayList<String>();
    private final Set<String> noticesShown = new HashSet<String>();
    private final Map<String, Integer> scrollByDocument =
            new HashMap<String, Integer>();
    private final Map<String, Float> scrollFractionByDocument =
            new HashMap<String, Float>();

    private OpenDocument currentDocument;
    private PreviewTheme currentTheme = PreviewTheme.dark();
    private PreviewPageBuilder.Result currentPage;
    private String baseUrl = "";
    private String currentTitle = "";
    private boolean debugEnabled;
    private boolean loading;
    private boolean destroyed;
    private String pendingTreeUri = "";
    private int pendingScrollY;
    private float pendingScrollFraction;

    public PreviewController(Context context, Listener listener) {
        this.context = context;
        this.listener = listener;
        this.webView = new WebView(context);
        this.resolver = new PreviewAssetResolver(context, null);
        configureWebView();
    }

    public WebView getWebView() {
        return webView;
    }

    public void show(OpenDocument document, PreviewTheme theme) {
        render(document, theme, false);
    }

    public void reload(OpenDocument document, PreviewTheme theme) {
        render(document, theme, false);
    }

    public void restart(OpenDocument document, PreviewTheme theme) {
        saveScroll();
        webView.stopLoading();
        webView.clearCache(true);
        webView.clearHistory();
        render(document, theme, true);
    }

    private void render(OpenDocument document, PreviewTheme theme,
                        boolean restarted) {
        if (destroyed || document == null) {
            return;
        }
        saveScroll();
        boolean sameDocument = currentDocument != null
                && currentDocument.id.equals(document.id)
                && currentDocument.locationKey().equals(document.locationKey());
        currentDocument = document;
        currentTheme = theme == null ? PreviewTheme.dark() : theme;
        if (!sameDocument) {
            resolver.reset(document);
        } else {
            resolver.clearRequestLog();
        }
        if (!pendingTreeUri.isEmpty()) {
            resolver.setTreeUri(pendingTreeUri);
            pendingTreeUri = "";
        }
        consoleMessages.clear();
        errors.clear();
        noticesShown.clear();
        currentPage = PreviewPageBuilder.build(document.title, document.kind,
                document.text, currentTheme, debugEnabled);
        currentTitle = currentPage.title;
        baseUrl = buildBaseUrl(document);
        Integer savedScroll = scrollByDocument.get(document.id);
        Float savedFraction = scrollFractionByDocument.get(document.id);
        pendingScrollY = savedScroll == null ? 0 : savedScroll;
        pendingScrollFraction = savedFraction == null ? 0f : savedFraction;
        setLoading(true);
        notifyTitle();
        webView.setBackgroundColor(currentTheme.background);
        webView.loadDataWithBaseURL(baseUrl, currentPage.html, "text/html",
                "UTF-8", null);
        if (restarted) {
            addConsole("Preview restarted");
        }
        notifyDebug();
    }

    public void setAssetTreeUri(String treeUri) {
        if (currentDocument == null) {
            pendingTreeUri = treeUri == null ? "" : treeUri;
            return;
        }
        resolver.setTreeUri(treeUri);
        render(currentDocument, currentTheme, false);
    }

    public String assetTreeUri() {
        return resolver.treeUri();
    }

    public void setDebugEnabled(boolean enabled) {
        if (debugEnabled == enabled) {
            return;
        }
        debugEnabled = enabled;
        if (currentDocument != null) {
            render(currentDocument, currentTheme, false);
        } else {
            notifyDebug();
        }
    }

    public boolean isDebugEnabled() {
        return debugEnabled;
    }

    public boolean isLoading() {
        return loading;
    }

    public String currentTitle() {
        return currentTitle;
    }

    public List<MarkdownRenderer.Heading> headings() {
        if (currentPage == null) {
            return new ArrayList<MarkdownRenderer.Heading>();
        }
        return new ArrayList<MarkdownRenderer.Heading>(currentPage.headings);
    }

    public List<String> referencedAssets() {
        if (currentPage == null) {
            return new ArrayList<String>();
        }
        return new ArrayList<String>(currentPage.referencedAssets);
    }

    public void jumpToHeading(String headingId) {
        if (headingId == null || headingId.isEmpty()) {
            return;
        }
        String script = "(function(){var el=document.getElementById('"
                + jsString(headingId) + "');"
                + "if(el){el.scrollIntoView({behavior:'smooth',block:'start'});}})();";
        webView.evaluateJavascript(script, null);
    }

    public void find(String query) {
        if (query == null || query.trim().isEmpty()) {
            clearFind();
            return;
        }
        webView.findAllAsync(query);
    }

    public void findNext(boolean forward) {
        webView.findNext(forward);
    }

    public void clearFind() {
        webView.clearMatches();
        if (listener != null) {
            listener.onFindResult(0, 0);
        }
    }

    public boolean canGoBack() {
        return webView.canGoBack();
    }

    public void goBack() {
        if (webView.canGoBack()) {
            webView.goBack();
        }
    }

    public void saveScroll() {
        if (currentDocument == null || destroyed) {
            return;
        }
        int scrollY = Math.max(0, webView.getScrollY());
        scrollByDocument.put(currentDocument.id, scrollY);
        int contentHeight = (int) (webView.getContentHeight() * webView.getScale());
        int maxScroll = Math.max(0, contentHeight - webView.getHeight());
        float fraction = maxScroll == 0 ? 0f
                : Math.min(1f, (float) scrollY / (float) maxScroll);
        scrollFractionByDocument.put(currentDocument.id, fraction);
    }

    public void onResume() {
        if (!destroyed) {
            webView.onResume();
        }
    }

    public void onPause() {
        saveScroll();
        if (!destroyed) {
            webView.onPause();
        }
    }

    public void destroy() {
        if (destroyed) {
            return;
        }
        saveScroll();
        destroyed = true;
        webView.stopLoading();
        webView.setWebViewClient(null);
        webView.setWebChromeClient(null);
        webView.setDownloadListener(null);
        ViewGroup parent = (ViewGroup) webView.getParent();
        if (parent != null) {
            parent.removeView(webView);
        }
        webView.removeAllViews();
        webView.destroy();
    }

    public String debugText() {
        StringBuilder out = new StringBuilder();
        out.append("Document: ")
                .append(currentDocument == null ? "none" : currentDocument.title)
                .append('\n');
        out.append("Kind: ")
                .append(currentDocument == null ? "none"
                        : currentDocument.kind.label())
                .append('\n');
        out.append("Folder: ").append(resolver.rootDescription()).append('\n');
        out.append("Base URL: ").append(baseUrl.isEmpty() ? "none" : baseUrl)
                .append('\n');
        out.append("Title: ").append(currentTitle.isEmpty() ? "none" : currentTitle)
                .append('\n');
        out.append("Loading: ").append(loading ? "yes" : "no").append('\n');
        appendList(out, "Referenced assets", referencedAssets());
        appendList(out, "Served assets", resolver.servedAssets());
        appendList(out, "Missing assets", resolver.missingAssets());
        appendList(out, "Blocked assets", resolver.blockedAssets());
        appendList(out, "Errors", errors);
        out.append("\nConsole:\n");
        if (consoleMessages.isEmpty()) {
            out.append("  none\n");
        } else {
            int start = Math.max(0, consoleMessages.size() - 30);
            for (int i = start; i < consoleMessages.size(); i++) {
                out.append("  ").append(consoleMessages.get(i)).append('\n');
            }
        }
        return out.toString().trim();
    }

    private static void appendList(StringBuilder out, String label, List<String> items) {
        out.append(label).append(": ");
        if (items.isEmpty()) {
            out.append("none\n");
            return;
        }
        out.append('\n');
        for (String item : items) {
            out.append("  ").append(item).append('\n');
        }
    }

    private void configureWebView() {
        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);
        settings.setAllowFileAccessFromFileURLs(false);
        settings.setAllowUniversalAccessFromFileURLs(false);
        settings.setLoadsImagesAutomatically(true);
        settings.setMediaPlaybackRequiresUserGesture(true);
        settings.setSupportZoom(true);
        settings.setBuiltInZoomControls(true);
        settings.setDisplayZoomControls(false);
        settings.setUseWideViewPort(true);
        settings.setLoadWithOverviewMode(true);
        settings.setTextZoom(100);
        settings.setDefaultTextEncodingName("UTF-8");
        settings.setCacheMode(WebSettings.LOAD_DEFAULT);
        if (Build.VERSION.SDK_INT >= 21) {
            settings.setMixedContentMode(
                    WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE);
        }
        if (Build.VERSION.SDK_INT >= 26) {
            settings.setSafeBrowsingEnabled(true);
        }
        webView.setWebViewClient(new PreviewWebViewClient());
        webView.setWebChromeClient(new PreviewChromeClient());
        webView.setDownloadListener(new DownloadListener() {
            @Override
            public void onDownloadStart(String url, String userAgent,
                                        String contentDisposition, String mimeType,
                                        long contentLength) {
                if (listener != null && url != null) {
                    listener.onExternalLink(url);
                }
            }
        });
        webView.setFindListener(new WebView.FindListener() {
            @Override
            public void onFindResultReceived(int activeMatchOrdinal,
                                             int numberOfMatches,
                                             boolean isDoneCounting) {
                if (listener != null && isDoneCounting) {
                    int active = numberOfMatches == 0 ? 0 : activeMatchOrdinal + 1;
                    listener.onFindResult(active, numberOfMatches);
                }
            }
        });
        if (Build.VERSION.SDK_INT >= 23) {
            webView.setOnScrollChangeListener(new View.OnScrollChangeListener() {
                @Override
                public void onScrollChange(View view, int scrollX, int scrollY,
                                           int oldScrollX, int oldScrollY) {
                    saveScroll();
                }
            });
        }
    }

    private String buildBaseUrl(OpenDocument document) {
        String title = document.title == null || document.title.trim().isEmpty()
                ? "preview.html" : document.title.trim();
        if (DocKind.extensionOf(title).isEmpty()) {
            title += document.kind == DocKind.MARKDOWN ? ".md" : ".html";
        }
        return "https://" + PREVIEW_HOST + PREVIEW_PREFIX + Uri.encode(title);
    }

    private String relativePathFor(Uri uri) {
        if (uri == null || !PREVIEW_HOST.equals(uri.getHost())) {
            return null;
        }
        String path = uri.getPath() == null ? "" : uri.getPath();
        if (path.startsWith(PREVIEW_PREFIX)) {
            return PreviewAssetResolver.normalizeRelative(
                    path.substring(PREVIEW_PREFIX.length()));
        }
        String relative = PreviewAssetResolver.normalizeRelative(path);
        return relative.isEmpty() ? ".." : "../" + relative;
    }

    private boolean handleNavigation(String url) {
        if (url == null || url.isEmpty() || url.equals("about:blank")) {
            return false;
        }
        Uri uri = Uri.parse(url);
        String scheme = uri.getScheme() == null ? ""
                : uri.getScheme().toLowerCase(Locale.US);
        if (PREVIEW_HOST.equals(uri.getHost())) {
            String relative = relativePathFor(uri);
            String currentName = currentDocument == null ? ""
                    : currentDocument.title;
            if (relative == null || relative.isEmpty()
                    || relative.equals(currentName)) {
                return false;
            }
            PreviewAssetResolver.Location location = resolver.locationFor(relative);
            if (location != null && listener != null) {
                listener.onLocalDocument(relative, location.path, location.uri);
            } else {
                noticeMissing(relative);
            }
            return true;
        }
        if (scheme.equals("http") || scheme.equals("https")
                || scheme.equals("mailto") || scheme.equals("tel")
                || scheme.equals("sms") || scheme.equals("geo")) {
            if (listener != null) {
                listener.onExternalLink(url);
                return true;
            }
            return false;
        }
        if (scheme.equals("blob")) {
            return false;
        }
        if (listener != null) {
            listener.onNotice("Blocked link: " + url);
        }
        return true;
    }

    private WebResourceResponse intercept(String url) {
        if (url == null) {
            return null;
        }
        Uri uri = Uri.parse(url);
        String scheme = uri.getScheme() == null ? ""
                : uri.getScheme().toLowerCase(Locale.US);
        if (scheme.equals("file") || scheme.equals("content")) {
            addError("Blocked local resource: " + url);
            return textResponse(403, "Blocked", "Blocked local resource");
        }
        if (!PREVIEW_HOST.equals(uri.getHost())) {
            return null;
        }
        String relative = relativePathFor(uri);
        String currentName = currentDocument == null ? "" : currentDocument.title;
        if (relative == null || relative.isEmpty()
                || relative.equals(currentName)) {
            return null;
        }
        PreviewAssetResolver.Asset asset = resolver.resolve(relative);
        if (asset == null) {
            postMissingNotice(relative);
            return textResponse(404, "Not Found", "Missing file: " + relative);
        }
        Map<String, String> headers = new HashMap<String, String>();
        headers.put("Cache-Control", "no-store");
        headers.put("Access-Control-Allow-Origin", "*");
        String encoding = needsUtf8(asset.mime) ? "UTF-8" : null;
        return new WebResourceResponse(asset.mime, encoding, 200, "OK", headers,
                new ByteArrayInputStream(asset.data));
    }

    private static boolean needsUtf8(String mime) {
        return mime != null && (mime.startsWith("text/")
                || mime.equals("application/json")
                || mime.equals("application/javascript")
                || mime.equals("application/xml")
                || mime.equals("image/svg+xml"));
    }

    private static WebResourceResponse textResponse(int status, String reason,
                                                    String body) {
        Map<String, String> headers = new HashMap<String, String>();
        headers.put("Cache-Control", "no-store");
        return new WebResourceResponse("text/plain", "UTF-8", status, reason,
                headers, new ByteArrayInputStream(
                body.getBytes(StandardCharsets.UTF_8)));
    }

    private void restoreScroll() {
        if (pendingScrollY <= 0 && pendingScrollFraction <= 0f) {
            return;
        }
        String script = "(function(){"
                + "var y=" + pendingScrollY + ";"
                + "var fraction=" + pendingScrollFraction + ";"
                + "requestAnimationFrame(function(){"
                + "var max=Math.max(0,document.documentElement.scrollHeight"
                + "-window.innerHeight);"
                + "var target=y>0?Math.min(y,max):Math.round(max*fraction);"
                + "window.scrollTo(0,target);});})();";
        webView.evaluateJavascript(script, null);
    }

    private void postMissingNotice(final String relativePath) {
        webView.post(new Runnable() {
            @Override
            public void run() {
                noticeMissing(relativePath);
                notifyDebug();
            }
        });
    }

    private void noticeMissing(String relativePath) {
        if (relativePath == null || !noticesShown.add(relativePath)) {
            return;
        }
        if (listener == null) {
            return;
        }
        if (!resolver.hasFolder()) {
            listener.onNotice("Missing file: " + relativePath
                    + ". Save this document first so relative files can load.");
        } else {
            listener.onNotice("Missing file: " + relativePath);
        }
    }

    private void addConsole(String message) {
        consoleMessages.add(message);
        while (consoleMessages.size() > MAX_CONSOLE_MESSAGES) {
            consoleMessages.remove(0);
        }
    }

    private void addError(String message) {
        if (!errors.contains(message)) {
            errors.add(message);
        }
    }

    private void setLoading(boolean value) {
        if (loading != value) {
            loading = value;
            if (listener != null) {
                listener.onLoadingChanged(value);
            }
        }
    }

    private void notifyTitle() {
        if (listener != null) {
            listener.onTitleChanged(currentTitle);
        }
    }

    private void notifyDebug() {
        if (listener != null) {
            listener.onDebugChanged(debugText());
        }
    }

    private static String jsString(String value) {
        return value.replace("\\", "\\\\").replace("'", "\\'")
                .replace("\n", "\\n").replace("\r", "\\r");
    }

    private final class PreviewWebViewClient extends WebViewClient {

        @Override
        public boolean shouldOverrideUrlLoading(WebView view,
                                                WebResourceRequest request) {
            return handleNavigation(request.getUrl().toString());
        }

        @Override
        @SuppressWarnings("deprecation")
        public boolean shouldOverrideUrlLoading(WebView view, String url) {
            return handleNavigation(url);
        }

        @Override
        public WebResourceResponse shouldInterceptRequest(
                WebView view, WebResourceRequest request) {
            return intercept(request.getUrl().toString());
        }

        @Override
        @SuppressWarnings("deprecation")
        public WebResourceResponse shouldInterceptRequest(WebView view, String url) {
            return intercept(url);
        }

        @Override
        public void onPageStarted(WebView view, String url, Bitmap favicon) {
            setLoading(true);
        }

        @Override
        public void onPageFinished(WebView view, String url) {
            setLoading(false);
            restoreScroll();
            notifyDebug();
        }

        @Override
        public void onReceivedError(WebView view, WebResourceRequest request,
                                    WebResourceError error) {
            String description = error.getDescription() == null ? "Load error"
                    : error.getDescription().toString();
            addError(description + ": " + request.getUrl());
            if (request.isForMainFrame()) {
                setLoading(false);
                if (listener != null) {
                    listener.onNotice(description);
                }
            }
            notifyDebug();
        }

        @Override
        @SuppressWarnings("deprecation")
        public void onReceivedError(WebView view, int errorCode,
                                    String description, String failingUrl) {
            addError(description + ": " + failingUrl);
            notifyDebug();
        }

        @Override
        public void onReceivedHttpError(WebView view, WebResourceRequest request,
                                        WebResourceResponse errorResponse) {
            if (!PREVIEW_HOST.equals(request.getUrl().getHost())) {
                addError("HTTP " + errorResponse.getStatusCode()
                        + ": " + request.getUrl());
                notifyDebug();
            }
        }

        @Override
        public void onReceivedSslError(WebView view, SslErrorHandler handler,
                                       SslError error) {
            handler.cancel();
            addError("SSL error: " + error.getUrl());
            if (listener != null) {
                listener.onNotice("Blocked a page with an invalid certificate");
            }
            notifyDebug();
        }
    }

    private final class PreviewChromeClient extends WebChromeClient {

        @Override
        public boolean onConsoleMessage(ConsoleMessage consoleMessage) {
            String message = consoleMessage.message();
            String source = consoleMessage.sourceId();
            StringBuilder line = new StringBuilder();
            line.append(consoleMessage.messageLevel().name()).append(": ")
                    .append(message);
            if (source != null && !source.isEmpty()) {
                line.append(" (").append(source);
                if (consoleMessage.lineNumber() > 0) {
                    line.append(':').append(consoleMessage.lineNumber());
                }
                line.append(')');
            }
            addConsole(line.toString());
            if (message.startsWith("[preview-missing]")) {
                noticeMissing(message.substring("[preview-missing]".length()).trim());
            }
            if (message.startsWith("[preview-error]")) {
                addError(message.substring("[preview-error]".length()).trim());
            }
            notifyDebug();
            return true;
        }

        @Override
        public void onReceivedTitle(WebView view, String title) {
            if (title != null && !title.trim().isEmpty()) {
                currentTitle = title.trim();
                notifyTitle();
            }
        }

        @Override
        public void onProgressChanged(WebView view, int newProgress) {
            setLoading(newProgress < 100);
        }
    }
}
