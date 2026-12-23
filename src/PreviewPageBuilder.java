import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class PreviewPageBuilder {

    public static final class Result {
        public final String html;
        public final String title;
        public final boolean markdown;
        public final List<MarkdownRenderer.Heading> headings;
        public final List<String> referencedAssets;

        Result(String html, String title, boolean markdown,
               List<MarkdownRenderer.Heading> headings,
               List<String> referencedAssets) {
            this.html = html;
            this.title = title;
            this.markdown = markdown;
            this.headings = headings;
            this.referencedAssets = referencedAssets;
        }
    }

    private static final Pattern TITLE_PATTERN = Pattern.compile(
            "<title[^>]*>(.*?)</title>", Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
    private static final Pattern ASSET_PATTERN = Pattern.compile(
            "(?:src|href)\\s*=\\s*(?:\"([^\"]+)\"|'([^']+)')",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern HEAD_OPEN = Pattern.compile(
            "<head(\\s[^>]*)?>", Pattern.CASE_INSENSITIVE);
    private static final Pattern HTML_OPEN = Pattern.compile(
            "<html(\\s[^>]*)?>", Pattern.CASE_INSENSITIVE);

    private PreviewPageBuilder() {
    }

    public static Result build(String documentTitle, DocKind kind, String text,
                               PreviewTheme theme, boolean debug) {
        String safeTitle = documentTitle == null || documentTitle.trim().isEmpty()
                ? "Preview" : documentTitle.trim();
        DocKind safeKind = kind == null ? DocKind.TEXT : kind;
        String safeText = text == null ? "" : text;
        PreviewTheme safeTheme = theme == null ? PreviewTheme.dark() : theme;
        if (safeKind == DocKind.MARKDOWN) {
            MarkdownRenderer.Result rendered = MarkdownRenderer.render(safeText);
            String title = rendered.title.isEmpty() ? safeTitle : rendered.title;
            String html = buildMarkdownPage(title, rendered.html, safeTheme, debug,
                    rendered.referencedAssets);
            return new Result(html, title, true, rendered.headings,
                    rendered.referencedAssets);
        }
        String title = extractHtmlTitle(safeText);
        if (title.isEmpty()) {
            title = safeTitle;
        }
        List<String> assets = collectHtmlAssets(safeText);
        String html = buildHtmlPage(title, safeText, safeTheme, debug, assets);
        return new Result(html, title, false,
                new ArrayList<MarkdownRenderer.Heading>(), assets);
    }

    private static String buildMarkdownPage(String title, String bodyHtml,
                                            PreviewTheme theme, boolean debug,
                                            List<String> assets) {
        StringBuilder out = new StringBuilder();
        out.append("<!DOCTYPE html>\n<html lang=\"en\">\n<head>\n");
        out.append(headContent(title, theme, true, debug, assets));
        out.append("</head>\n<body data-preview-kind=\"markdown\"");
        if (debug) {
            out.append(" class=\"preview-debug\"");
        }
        out.append(">\n<article class=\"markdown-body\" dir=\"auto\">\n");
        if (bodyHtml.trim().isEmpty()) {
            out.append("<p class=\"empty-preview\">Nothing to preview yet.</p>\n");
        } else {
            out.append(bodyHtml);
        }
        out.append("</article>\n</body>\n</html>\n");
        return out.toString();
    }

    private static String buildHtmlPage(String title, String source,
                                        PreviewTheme theme, boolean debug,
                                        List<String> assets) {
        String head = headContent(title, theme, false, debug, assets);
        String lower = source.toLowerCase(Locale.US);
        boolean fullDocument = lower.contains("<html") || lower.contains("<head")
                || lower.contains("<body");
        if (!fullDocument) {
            StringBuilder out = new StringBuilder();
            out.append("<!DOCTYPE html>\n<html lang=\"en\">\n<head>\n");
            out.append(head);
            out.append("</head>\n<body data-preview-kind=\"html\"");
            if (debug) {
                out.append(" class=\"preview-debug\"");
            }
            out.append(">\n").append(source).append("\n</body>\n</html>\n");
            return out.toString();
        }
        Matcher headMatcher = HEAD_OPEN.matcher(source);
        if (headMatcher.find()) {
            return source.substring(0, headMatcher.end()) + "\n" + head
                    + source.substring(headMatcher.end());
        }
        Matcher htmlMatcher = HTML_OPEN.matcher(source);
        if (htmlMatcher.find()) {
            return source.substring(0, htmlMatcher.end())
                    + "\n<head>\n" + head + "</head>\n"
                    + source.substring(htmlMatcher.end());
        }
        return "<!DOCTYPE html>\n<html><head>\n" + head + "</head><body>\n"
                + source + "\n</body></html>\n";
    }

    private static String headContent(String title, PreviewTheme theme,
                                      boolean markdown, boolean debug,
                                      List<String> assets) {
        StringBuilder out = new StringBuilder();
        out.append("<meta charset=\"utf-8\">\n");
        out.append("<meta name=\"viewport\" content=\"width=device-width, "
                + "initial-scale=1\">\n");
        out.append("<meta name=\"color-scheme\" content=\"")
                .append(theme.dark ? "dark" : "light").append("\">\n");
        out.append("<meta http-equiv=\"Content-Security-Policy\" content=\"")
                .append(markdown ? markdownCsp() : htmlCsp()).append("\">\n");
        out.append("<title>").append(MarkdownRenderer.escapeHtml(title))
                .append("</title>\n");
        out.append("<style>\n").append(css(theme, markdown, debug)).append("</style>\n");
        out.append("<script>\n").append(previewScript(markdown, debug, assets))
                .append("</script>\n");
        return out.toString();
    }

    private static String markdownCsp() {
        return "default-src 'none'; "
                + "img-src 'self' data: blob: https: http:; "
                + "media-src 'self' data: blob: https: http:; "
                + "style-src 'unsafe-inline' 'self' https: http:; "
                + "font-src 'self' data: https: http:; "
                + "script-src 'unsafe-inline'; "
                + "connect-src 'none'; frame-src 'none'; object-src 'none'; "
                + "base-uri 'self'; form-action 'none'";
    }

    private static String htmlCsp() {
        return "default-src 'self' data: blob: https: http:; "
                + "script-src 'self' 'unsafe-inline' 'unsafe-eval' blob: https: http:; "
                + "style-src 'self' 'unsafe-inline' https: http:; "
                + "img-src 'self' data: blob: https: http:; "
                + "media-src 'self' data: blob: https: http:; "
                + "font-src 'self' data: https: http:; "
                + "connect-src 'self' https: http: ws: wss:; "
                + "frame-src 'self' https: http:; "
                + "object-src 'none'; base-uri 'self' https: http:; "
                + "form-action 'self' https: http:";
    }

    private static String css(PreviewTheme theme, boolean markdown, boolean debug) {
        StringBuilder out = new StringBuilder();
        out.append(":root{color-scheme:").append(theme.dark ? "dark" : "light")
                .append(";--preview-bg:").append(theme.cssColor(theme.background))
                .append(";--preview-surface:").append(theme.cssColor(theme.surface))
                .append(";--preview-text:").append(theme.cssColor(theme.text))
                .append(";--preview-muted:").append(theme.cssColor(theme.muted))
                .append(";--preview-accent:").append(theme.cssColor(theme.accent))
                .append(";--preview-border:").append(theme.cssColor(theme.border))
                .append(";--preview-code-bg:")
                .append(theme.cssColor(theme.codeBackground))
                .append(";--preview-code-text:")
                .append(theme.cssColor(theme.codeText))
                .append(";--preview-quote:")
                .append(theme.cssColor(theme.quoteBorder))
                .append(";--preview-table-head:")
                .append(theme.cssColor(theme.tableHeaderBackground))
                .append(";--preview-error:").append(theme.cssColor(theme.error))
                .append(";--preview-warning:")
                .append(theme.cssColor(theme.warning))
                .append("}\n");
        out.append("img,video{max-width:100%}\n");
        out.append(".preview-broken-image{outline:1px dashed var(--preview-error);"
                + "min-width:48px;min-height:32px}\n");
        out.append(".missing-asset{display:block;margin:12px 0;padding:10px 12px;"
                + "border:1px dashed var(--preview-error);border-radius:8px;"
                + "color:var(--preview-error);background:var(--preview-surface);"
                + "font:14px/1.45 system-ui,sans-serif;word-break:break-word}\n");
        if (debug) {
            out.append("[data-local-src],[data-local-href]{outline:1px dashed "
                    + "var(--preview-warning);outline-offset:2px}\n");
        }
        if (!markdown) {
            out.append("body{background:var(--preview-bg);color:var(--preview-text)}\n");
            return out.toString();
        }
        out.append("html{background:var(--preview-bg)}\n");
        out.append("body{margin:0;background:var(--preview-bg);"
                + "color:var(--preview-text);"
                + "font:16px/1.65 -apple-system,BlinkMacSystemFont,'Segoe UI',"
                + "Roboto,'Noto Sans',sans-serif;-webkit-text-size-adjust:100%}\n");
        out.append(".markdown-body{max-width:860px;margin:0 auto;"
                + "padding:20px 18px 56px;word-wrap:break-word}\n");
        out.append(".markdown-body p,.markdown-body li,.markdown-body td,"
                + ".markdown-body th,.markdown-body blockquote"
                + "{unicode-bidi:plaintext}\n");
        out.append(".markdown-body h1,.markdown-body h2,.markdown-body h3,"
                + ".markdown-body h4,.markdown-body h5,.markdown-body h6"
                + "{line-height:1.25;margin:1.4em 0 .6em;font-weight:700}\n");
        out.append(".markdown-body h1{font-size:2em;padding-bottom:.3em;"
                + "border-bottom:1px solid var(--preview-border)}\n");
        out.append(".markdown-body h2{font-size:1.55em;padding-bottom:.25em;"
                + "border-bottom:1px solid var(--preview-border)}\n");
        out.append(".markdown-body h3{font-size:1.3em}\n");
        out.append(".markdown-body h4{font-size:1.12em}\n");
        out.append(".markdown-body p{margin:.8em 0}\n");
        out.append(".markdown-body a{color:var(--preview-accent);"
                + "text-decoration:none}\n");
        out.append(".markdown-body a:active{text-decoration:underline}\n");
        out.append(".markdown-body img{height:auto;border-radius:6px}\n");
        out.append(".markdown-body code{font-family:ui-monospace,SFMono-Regular,"
                + "Menlo,Consolas,monospace;font-size:.88em;"
                + "background:var(--preview-code-bg);"
                + "color:var(--preview-code-text);padding:.15em .35em;"
                + "border-radius:5px}\n");
        out.append(".markdown-body pre{background:var(--preview-code-bg);"
                + "border:1px solid var(--preview-border);border-radius:10px;"
                + "padding:14px;overflow:auto;line-height:1.5}\n");
        out.append(".markdown-body pre code{background:transparent;padding:0;"
                + "color:var(--preview-text);font-size:13.5px}\n");
        out.append(".markdown-body blockquote{margin:1em 0;padding:.2em 1em;"
                + "border-left:4px solid var(--preview-quote);"
                + "color:var(--preview-muted)}\n");
        out.append(".markdown-body ul,.markdown-body ol{padding-left:1.6em;"
                + "margin:.8em 0}\n");
        out.append(".markdown-body li{margin:.3em 0}\n");
        out.append(".markdown-body .task-list-item{list-style:none;"
                + "margin-left:-1.35em}\n");
        out.append(".markdown-body .task-list-item input{margin-right:.45em;"
                + "accent-color:var(--preview-accent)}\n");
        out.append(".markdown-body hr{border:0;"
                + "border-top:1px solid var(--preview-border);margin:2em 0}\n");
        out.append(".table-wrap{overflow-x:auto;margin:1em 0}\n");
        out.append(".markdown-body table{border-collapse:collapse;width:100%}\n");
        out.append(".markdown-body th,.markdown-body td{"
                + "border:1px solid var(--preview-border);padding:7px 10px}\n");
        out.append(".markdown-body th{background:var(--preview-table-head)}\n");
        out.append(".markdown-body details{border:1px solid var(--preview-border);"
                + "border-radius:8px;padding:10px 12px;margin:1em 0}\n");
        out.append(".markdown-body kbd{border:1px solid var(--preview-border);"
                + "border-bottom-width:2px;border-radius:5px;padding:1px 5px;"
                + "background:var(--preview-surface);font-size:.85em}\n");
        out.append(".markdown-body mark{background:var(--preview-warning);"
                + "color:#111;padding:0 .15em;border-radius:3px}\n");
        out.append(".empty-preview{color:var(--preview-muted);text-align:center;"
                + "padding:48px 0}\n");
        out.append("::selection{background:var(--preview-accent);color:#fff}\n");
        return out.toString();
    }

    private static String previewScript(boolean markdown, boolean debug,
                                        List<String> assets) {
        StringBuilder out = new StringBuilder();
        out.append("(function(){\n");
        out.append("window.addEventListener('error',function(event){\n");
        out.append("if(event&&event.target&&event.target.tagName==='IMG'){return;}\n");
        out.append("console.error('[preview-error] '+(event.message||'Script error')"
                + "+(event.filename?' @ '+event.filename+':'+event.lineno:''));\n");
        out.append("},true);\n");
        out.append("window.addEventListener('unhandledrejection',function(event){\n");
        out.append("console.error('[preview-error] Unhandled promise rejection: '"
                + "+(event.reason&&event.reason.message?event.reason.message"
                + ":event.reason));\n");
        out.append("});\n");
        out.append("function markBroken(img){\n");
        out.append("if(!img||img.dataset.previewBroken){return;}\n");
        out.append("img.dataset.previewBroken='1';\n");
        out.append("var source=img.getAttribute('data-local-src')"
                + "||img.getAttribute('src')||'';\n");
        out.append("console.error('[preview-missing] '+source);\n");
        if (markdown) {
            out.append("var notice=document.createElement('span');\n");
            out.append("notice.className='missing-asset';\n");
            out.append("notice.textContent='Missing image: '"
                    + "+(img.alt?img.alt+' ('+source+')':source);\n");
            out.append("if(img.parentNode){img.parentNode.replaceChild(notice,img);}\n");
        } else {
            out.append("img.classList.add('preview-broken-image');\n");
            out.append("img.title='Missing image: '+source;\n");
        }
        out.append("}\n");
        out.append("document.addEventListener('error',function(event){\n");
        out.append("if(event.target&&event.target.tagName==='IMG')"
                + "{markBroken(event.target);}\n");
        out.append("},true);\n");
        out.append("document.addEventListener('DOMContentLoaded',function(){\n");
        out.append("var images=document.images;\n");
        out.append("for(var i=0;i<images.length;i++){\n");
        out.append("if(images[i].complete&&images[i].naturalWidth===0)"
                + "{markBroken(images[i]);}\n");
        out.append("}\n");
        if (debug) {
            out.append("console.info('[preview-debug] kind="
                    + (markdown ? "markdown" : "html") + " assets="
                    + assets.size() + "');\n");
            for (String asset : assets) {
                out.append("console.info('[preview-asset] ")
                        .append(jsString(asset)).append("');\n");
            }
        }
        out.append("});\n");
        out.append("})();\n");
        return out.toString();
    }

    private static String jsString(String value) {
        if (value == null) {
            return "";
        }
        return value.replace("\\", "\\\\").replace("'", "\\'")
                .replace("\n", "\\n").replace("\r", "\\r");
    }

    private static String extractHtmlTitle(String source) {
        Matcher matcher = TITLE_PATTERN.matcher(source);
        if (!matcher.find()) {
            return "";
        }
        return matcher.group(1).replaceAll("<[^>]+>", "").trim();
    }

    private static List<String> collectHtmlAssets(String source) {
        List<String> assets = new ArrayList<String>();
        Matcher matcher = ASSET_PATTERN.matcher(source);
        while (matcher.find()) {
            String url = matcher.group(1) != null ? matcher.group(1) : matcher.group(2);
            if (url != null && MarkdownRenderer.isLocalUrl(url.trim())
                    && !assets.contains(url.trim())) {
                assets.add(url.trim());
            }
        }
        return assets;
    }
}
