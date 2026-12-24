package com.butterflugel.texteditor;

import android.text.Editable;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class SyntaxHighlighter {
    private SyntaxHighlighter() {}

    public static final class Palette {
        public final int kw, str, com, num, tag, red;
        public Palette(int kw, int str, int com, int num, int tag, int red) {
            this.kw = kw; this.str = str; this.com = com; this.num = num; this.tag = tag; this.red = red;
        }
    }

    private static final class Region {
        final int start, end;
        final String type;
        Region(int start, int end, String type) { this.start = start; this.end = end; this.type = type; }
    }

    public static void highlight(Editable e, String type, int from, int to, Palette p) {
        if (e == null || type == null || p == null || from >= to) return;
        from = Math.max(0, from);
        to = Math.min(e.length(), to);
        if (from >= to) return;
        if (type.equals("html")) {
            highlightHtml(e, e.toString(), from, to, p);
            return;
        }
        String t = e.subSequence(from, to).toString();
        highlightCode(e, t, type, from, p);
    }

    private static void highlightCode(Editable e, String t, String type, int base, Palette p) {
        if (type.equals("php") || type.equals("xml")) {
            span(e, t, base, "</?[a-zA-Z][^>\\s]*", p.tag);
            span(e, t, base, "\\s[a-zA-Z-]+(?==)", p.kw);
            span(e, t, base, "\"[^\"]*\"|'[^']*'", p.str);
            if (type.equals("php")) {
                span(e, t, base, "\\$[a-zA-Z_]\\w*", p.tag);
                span(e, t, base, "\\b(echo|function|return|if|else|foreach|while|class|new|public|private|static|try|catch|as|use|namespace|true|false|null|require|include|isset|empty|array)\\b", p.kw);
            }
            span(e, t, base, "<!--[\\s\\S]*?-->", p.com);
            return;
        }
        if (type.equals("css")) {
            span(e, t, base, "[.#]?[a-zA-Z][\\w-]*(?=\\s*[,{])", p.tag);
            span(e, t, base, "[a-zA-Z-]+(?=\\s*:)", p.kw);
            span(e, t, base, "\"[^\"]*\"|'[^']*'", p.str);
            span(e, t, base, "#[0-9a-fA-F]{3,8}\\b|\\b\\d+(\\.\\d+)?(px|em|rem|%|vh|vw|s|ms)?\\b", p.num);
            span(e, t, base, "/\\*[\\s\\S]*?\\*/", p.com);
            return;
        }
        if (type.equals("md")) {
            span(e, t, base, "(?m)^#{1,6} .*$", p.tag);
            span(e, t, base, "\\*\\*[^*]+\\*\\*|`[^`]+`", p.str);
            span(e, t, base, "\\[[^\\]]+\\]\\([^)]+\\)", p.kw);
            return;
        }
        if (type.equals("yaml")) {
            span(e, t, base, "(?m)^\\s*-?\\s*[a-zA-Z_][\\w-]*(?=\\s*:)", p.tag);
            span(e, t, base, "\"[^\"]*\"|'[^']*'", p.str);
            span(e, t, base, "\\b(true|false|null|yes|no|on|off)\\b", p.kw);
            span(e, t, base, "\\b\\d+(\\.\\d+)?\\b", p.num);
            span(e, t, base, "#[^\\n]*", p.com);
            return;
        }
        if (type.equals("ini")) {
            span(e, t, base, "(?m)^\\s*\\[[^\\]\\n]+\\]", p.tag);
            span(e, t, base, "(?m)^\\s*[A-Za-z_][\\w.-]*(?=\\s*[=:])", p.kw);
            span(e, t, base, "\"[^\"]*\"|'[^']*'", p.str);
            span(e, t, base, "\\b\\d+(\\.\\d+)?\\b", p.num);
            span(e, t, base, "(?m)[#;][^\\n]*", p.com);
            return;
        }
        if (type.equals("make")) {
            span(e, t, base, "(?m)^[A-Za-z0-9_./%+-]+(?=\\s*:(?!=))", p.tag);
            span(e, t, base, "\\$[({][^)}]*[)}]|\\$[@<^?*%]", p.num);
            span(e, t, base, "\\b(ifeq|ifneq|ifdef|ifndef|else|endif|include|define|endef|export|unexport|override|vpath)\\b", p.kw);
            span(e, t, base, "\"[^\"]*\"|'[^']*'", p.str);
            span(e, t, base, "#[^\\n]*", p.com);
            return;
        }
        if (type.equals("docker")) {
            span(e, t, base, "(?im)^\\s*(FROM|RUN|CMD|LABEL|MAINTAINER|EXPOSE|ENV|ADD|COPY|ENTRYPOINT|VOLUME|USER|WORKDIR|ARG|ONBUILD|STOPSIGNAL|HEALTHCHECK|SHELL)\\b", p.kw);
            span(e, t, base, "\"[^\"]*\"|'[^']*'", p.str);
            span(e, t, base, "\\$\\{?[A-Za-z_]\\w*\\}?", p.tag);
            span(e, t, base, "(?m)^\\s*#[^\\n]*", p.com);
            return;
        }
        if (type.equals("diff")) {
            span(e, t, base, "(?m)^\\+[^\\n]*", p.str);
            span(e, t, base, "(?m)^-[^\\n]*", p.red);
            span(e, t, base, "(?m)^@@[^\\n]*", p.tag);
            span(e, t, base, "(?m)^(diff|index|---|\\+\\+\\+)[^\\n]*", p.com);
            return;
        }
        span(e, t, base, "\"(?:\\\\.|[^\"\\\\])*\"|'(?:\\\\.|[^'\\\\])*'|`(?:\\\\.|[^`\\\\])*`", p.str);
        span(e, t, base, keywordsFor(type), p.kw);
        span(e, t, base, "\\b0[xX][0-9a-fA-F]+\\b|\\b\\d+(\\.\\d+)?[fFlLuU]*\\b", p.num);
        if (type.equals("json")) span(e, t, base, "\"[^\"]+\"(?=\\s*:)", p.tag);
        if (type.equals("sh")) span(e, t, base, "\\$\\{?[a-zA-Z_]\\w*\\}?|\\$[0-9@#?]", p.tag);
        if (type.equals("py")) span(e, t, base, "@[a-zA-Z_]\\w*", p.tag);
        if (type.equals("perl")) span(e, t, base, "[$@%][a-zA-Z_]\\w*", p.tag);
        if (type.equals("ruby")) span(e, t, base, ":[a-zA-Z_]\\w*|@{1,2}[a-zA-Z_]\\w*", p.tag);
        if (type.equals("powershell")) span(e, t, base, "\\$\\{?[\\w:]+\\}?", p.tag);
        if (type.equals("bat")) {
            span(e, t, base, "%[\\w~]+%|%%[\\w~]+", p.tag);
            span(e, t, base, "(?m)^\\s*:\\w+", p.tag);
        }
        if (type.equals("graphql")) span(e, t, base, "\\$[a-zA-Z_]\\w*", p.tag);
        if (type.equals("elixir")) span(e, t, base, ":[a-zA-Z_]\\w*|@[a-zA-Z_]\\w*", p.tag);
        if (type.equals("clojure")) span(e, t, base, ":[a-zA-Z_][\\w-]*", p.tag);
        if (type.equals("rust")) span(e, t, base, "\\b[a-zA-Z_]\\w*!(?!=)", p.tag);
        if (type.equals("asm")) span(e, t, base, "(?m)^[A-Za-z_.][\\w.]*:", p.tag);
        if (type.equals("hcl")) span(e, t, base, "\\b(var|local|module|data|count|each)\\.[\\w-]+", p.tag);
        span(e, t, base, commentsFor(type), p.com);
    }

    private static void highlightHtml(Editable e, String t, int from, int to, Palette p) {
        List<Region> regions = new ArrayList<Region>();
        Matcher ms = Pattern.compile("(?is)<script\\b([^>]*)>(.*?)</script\\s*>").matcher(t);
        while (ms.find()) {
            String attrs = ms.group(1).toLowerCase(java.util.Locale.ROOT);
            String lang = attrs.contains("application/json") ? "json" : "js";
            regions.add(new Region(ms.start(2), ms.end(2), lang));
        }
        ms = Pattern.compile("(?is)<style\\b[^>]*>(.*?)</style\\s*>").matcher(t);
        while (ms.find()) regions.add(new Region(ms.start(1), ms.end(1), "css"));
        ms = Pattern.compile("(?s)<\\?php(.*?)(?:\\?>|$)").matcher(t);
        while (ms.find()) regions.add(new Region(ms.start(1), ms.end(1), "php"));
        Collections.sort(regions, (a, b) -> Integer.compare(a.start, b.start));
        int pos = from;
        for (Region r : regions) {
            if (r.end <= from || r.start >= to) continue;
            int rs = Math.max(r.start, from);
            int re = Math.min(r.end, to);
            if (re <= pos) continue;
            if (rs < pos) rs = pos;
            highlightHtmlSegment(e, t, pos, rs, p);
            highlightCodeRegion(e, t, rs, re, r.type, p);
            pos = re;
        }
        highlightHtmlSegment(e, t, pos, to, p);
    }

    private static void highlightHtmlSegment(Editable e, String t, int from, int to, Palette p) {
        spanSub(e, t, 0, from, to, "</?[a-zA-Z][^>\\s]*", p.tag);
        spanSub(e, t, 0, from, to, "\\s[a-zA-Z-]+(?==)", p.kw);
        spanSub(e, t, 0, from, to, "\"[^\"]*\"|'[^']*'", p.str);
        spanSub(e, t, 0, from, to, "<!--[\\s\\S]*?-->", p.com);
    }

    private static void highlightCodeRegion(Editable e, String t, int from, int to, String type, Palette p) {
        if (from >= to) return;
        if (type.equals("css")) {
            spanSub(e, t, 0, from, to, "[.#]?[a-zA-Z][\\w-]*(?=\\s*[,{])", p.tag);
            spanSub(e, t, 0, from, to, "[a-zA-Z-]+(?=\\s*:)", p.kw);
            spanSub(e, t, 0, from, to, "\"[^\"]*\"|'[^']*'", p.str);
            spanSub(e, t, 0, from, to, "#[0-9a-fA-F]{3,8}\\b|\\b\\d+(\\.\\d+)?(px|em|rem|%|vh|vw|s|ms)?\\b", p.num);
            spanSub(e, t, 0, from, to, "/\\*[\\s\\S]*?\\*/", p.com);
            return;
        }
        if (type.equals("php")) {
            spanSub(e, t, 0, from, to, "\\$[a-zA-Z_]\\w*", p.tag);
            spanSub(e, t, 0, from, to, "\\b(echo|function|return|if|else|foreach|while|class|new|public|private|static|try|catch|as|use|namespace|true|false|null|require|include|isset|empty|array)\\b", p.kw);
            spanSub(e, t, 0, from, to, "\"(?:\\\\.|[^\"\\\\])*\"|'(?:\\\\.|[^'\\\\])*'", p.str);
            spanSub(e, t, 0, from, to, "\\b\\d+(\\.\\d+)?\\b", p.num);
            spanSub(e, t, 0, from, to, "//[^\\n]*|#[^\\n]*|/\\*[\\s\\S]*?\\*/", p.com);
            return;
        }
        if (type.equals("json")) {
            spanSub(e, t, 0, from, to, "\"(?:\\\\.|[^\"\\\\])*\"", p.str);
            spanSub(e, t, 0, from, to, "\"[^\"]+\"(?=\\s*:)", p.tag);
            spanSub(e, t, 0, from, to, "\\b(true|false|null)\\b", p.kw);
            spanSub(e, t, 0, from, to, "\\b\\d+(\\.\\d+)?\\b", p.num);
            return;
        }
        spanSub(e, t, 0, from, to, "\"(?:\\\\.|[^\"\\\\])*\"|'(?:\\\\.|[^'\\\\])*'|`(?:\\\\.|[^`\\\\])*`", p.str);
        spanSub(e, t, 0, from, to, keywordsFor("js"), p.kw);
        spanSub(e, t, 0, from, to, "\\b0[xX][0-9a-fA-F]+\\b|\\b\\d+(\\.\\d+)?[fFlLuU]*\\b", p.num);
        spanSub(e, t, 0, from, to, "/\\*[\\s\\S]*?\\*/|//[^\\n]*", p.com);
    }

    private static void span(Editable e, String t, int base, String regex, int color) {
        spanSub(e, t, base, 0, t.length(), regex, color);
    }

    private static void spanSub(Editable e, String t, int base, int from, int to, String regex, int color) {
        if (from >= to) return;
        Matcher m = Pattern.compile(regex).matcher(t.substring(from, to));
        while (m.find()) {
            e.setSpan(new ForegroundColorSpan(color), base + from + m.start(), base + from + m.end(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
    }

    private static String commentsFor(String type) {
        switch (type) {
            case "py": case "sh": case "ruby": case "perl": case "r": case "elixir":
            case "powershell": case "graphql":
                return "#[^\\n]*";
            case "hcl": return "#[^\\n]*|//[^\\n]*";
            case "lua": return "--\\[\\[[\\s\\S]*?\\]\\]|--[^\\n]*";
            case "haskell": return "\\{-[\\s\\S]*?-\\}|--[^\\n]*";
            case "clojure": return ";[^\\n]*";
            case "sql": return "--[^\\n]*|/\\*[\\s\\S]*?\\*/";
            case "fsharp": return "\\(\\*[\\s\\S]*?\\*\\)|//[^\\n]*";
            case "bat": return "(?im)^\\s*(rem\\b|::)[^\\n]*";
            case "asm": return ";[^\\n]*|#[^\\n]*";
            default: return "/\\*[\\s\\S]*?\\*/|//[^\\n]*";
        }
    }

    private static String keywordsFor(String type) {
        String words;
        switch (type) {
            case "py":
                words = "def|class|return|if|elif|else|for|while|import|from|as|with|try|except|finally|raise|pass|break|continue|lambda|yield|global|assert|del|in|is|not|and|or|True|False|None|async|await|print|len|range|self";
                break;
            case "sql":
                return "(?i)\\b(select|from|where|insert|into|values|update|set|delete|create|table|drop|alter|add|primary|key|foreign|references|join|left|right|inner|outer|on|group|by|order|having|limit|offset|as|and|or|not|null|is|in|like|between|exists|case|when|then|else|end|distinct|union|all|count|sum|avg|max|min|index|view|begin|commit|rollback)\\b";
            case "sh":
                words = "if|then|else|elif|fi|for|while|until|do|done|case|esac|function|return|exit|echo|printf|read|local|export|source|set|shift|test|in";
                break;
            case "go":
                words = "package|import|func|return|if|else|for|range|switch|case|default|break|continue|go|defer|chan|select|map|struct|interface|type|const|var|nil|true|false|make|new|len|cap|append|copy|delete|panic|recover|fallthrough|goto|byte|rune|string|int|int8|int16|int32|int64|uint|uint8|uint16|uint32|uint64|uintptr|float32|float64|bool|error";
                break;
            case "rust":
                words = "fn|let|mut|const|static|struct|enum|impl|trait|pub|use|mod|crate|self|Self|super|match|if|else|for|while|loop|break|continue|return|move|ref|as|in|where|dyn|unsafe|async|await|type|Box|Vec|String|Option|Result|Some|None|Ok|Err|true|false|u8|u16|u32|u64|u128|usize|i8|i16|i32|i64|i128|isize|f32|f64|bool|char|str";
                break;
            case "ruby":
                words = "def|end|class|module|if|elsif|else|unless|while|until|for|in|do|begin|rescue|ensure|raise|return|yield|then|case|when|require|require_relative|include|extend|attr_accessor|attr_reader|attr_writer|puts|print|nil|true|false|self|super|lambda|proc|new|and|or|not|defined|block_given|loop|each|map|select|reject";
                break;
            case "swift":
                words = "func|let|var|class|struct|enum|protocol|extension|import|return|if|else|guard|for|else|repeat|switch|case|default|break|continue|in|where|do|try|catch|throw|throws|defer|init|deinit|self|super|nil|true|false|public|private|internal|fileprivate|open|static|final|override|mutating|weak|unowned|lazy|some|any|async|await|actor|typealias|associatedtype|as|is|print|Int|Double|String|Bool|Array|Dictionary|Optional";
                break;
            case "dart":
                words = "import|export|library|part|class|abstract|extends|implements|with|mixin|enum|void|int|double|num|String|bool|var|final|const|static|late|dynamic|Future|Stream|async|await|yield|if|else|for|while|do|switch|case|default|break|continue|return|try|catch|finally|throw|rethrow|new|this|super|null|true|false|factory|operator|get|set|required|typedef|print|List|Map|Set";
                break;
            case "lua":
                words = "function|end|local|if|then|else|elseif|for|while|do|repeat|until|return|break|in|and|or|not|nil|true|false|goto|print|pairs|ipairs|require|table|string|math";
                break;
            case "perl":
                words = "my|our|local|sub|if|elsif|else|unless|while|until|for|foreach|do|last|next|redo|return|use|require|package|print|printf|say|die|warn|chomp|push|pop|shift|unshift|keys|values|each|map|grep|sort|join|split|defined|undef|eval|BEGIN|END";
                break;
            case "r":
                words = "function|if|else|for|while|repeat|break|next|return|in|TRUE|FALSE|NULL|NA|Inf|NaN|library|require|source|print|paste|paste0|list|data.frame|matrix|vector|factor|apply|sapply|lapply|tapply|switch|tryCatch|stop|warning|message";
                break;
            case "scala":
                words = "def|val|var|class|object|trait|extends|with|import|package|if|else|for|while|do|match|case|yield|return|new|this|super|override|abstract|final|sealed|implicit|lazy|type|try|catch|finally|throw|throws|null|true|false|Option|Some|None|List|Seq|Map|Set|String|Int|Double|Boolean|Unit|Any|AnyRef|Nothing";
                break;
            case "groovy":
                words = "def|class|interface|trait|extends|implements|import|package|if|else|for|while|switch|case|default|break|continue|return|try|catch|finally|throw|throws|new|this|super|null|true|false|static|final|abstract|public|private|protected|void|in|as|instanceof|assert|String|List|Map";
                break;
            case "powershell":
                return "(?i)\\b(function|param|begin|process|end|if|elseif|else|switch|for|foreach|while|do|until|break|continue|return|exit|try|catch|finally|throw|trap|filter|in|not|and|or|xor|Write-Host|Write-Output|Write-Error|Write-Warning|New-Object|Import-Module|Export-ModuleMember|Set-Variable|Get-Content|Set-Content|true|false)\\b";
            case "bat":
                return "(?i)\\b(echo|set|setlocal|endlocal|if|else|for|in|do|goto|call|exit|pause|shift|start|cd|md|rd|del|copy|move|ren|type|not|exist|defined|errorlevel|equ|neq|lss|leq|gtr|geq)\\b";
            case "graphql":
                words = "query|mutation|subscription|fragment|on|schema|type|interface|union|enum|input|scalar|extend|implements|directive|true|false|null|String|Int|Float|Boolean|ID";
                break;
            case "proto":
                words = "syntax|package|import|option|message|service|rpc|returns|enum|oneof|map|repeated|optional|required|reserved|extend|stream|true|false|double|float|int32|int64|uint32|uint64|sint32|sint64|fixed32|fixed64|sfixed32|sfixed64|bool|string|bytes";
                break;
            case "elixir":
                words = "def|defp|defmodule|defmacro|defstruct|defprotocol|defimpl|do|end|if|else|unless|cond|case|when|with|for|fn|receive|after|rescue|catch|try|raise|throw|import|alias|require|use|nil|true|false|and|or|not|in|quote|unquote|spawn|send|self|IO|Enum|Map|String";
                break;
            case "haskell":
                words = "module|where|import|data|type|newtype|class|instance|deriving|do|let|in|case|of|if|then|else|otherwise|True|False|Nothing|Just|Left|Right|return|pure|undefined|error|show|read|print|putStrLn|Int|Integer|String|Bool|Char|Float|Double|Maybe|Either|IO";
                break;
            case "clojure":
                words = "def|defn|defmacro|defonce|defmulti|defmethod|defprotocol|defrecord|deftype|let|letfn|if|when|cond|condp|case|do|fn|loop|recur|doseq|dotimes|for|while|try|catch|finally|throw|quote|ns|require|use|import|nil|true|false";
                break;
            case "fsharp":
                words = "let|mutable|rec|fun|function|match|with|if|then|elif|else|for|while|do|done|begin|end|module|namespace|open|type|member|static|abstract|override|interface|inherit|new|try|finally|raise|yield|return|val|of|when|as|in|upcast|downcast|true|false|null|unit|async";
                break;
            case "asm":
                return "(?i)\\b(section|segment|global|extern|db|dw|dd|dq|resb|resw|resd|resq|equ|times|align|bits|use16|use32|use64|mov|add|sub|mul|div|inc|dec|cmp|jmp|je|jne|jz|jnz|jg|jl|jge|jle|call|ret|push|pop|lea|int|nop|xor|or|and|test|shl|shr)\\b";
            case "hcl":
                words = "resource|data|variable|output|module|provider|terraform|locals|backend|required_providers|required_version|source|version|count|for_each|depends_on|lifecycle|true|false|null";
                break;
            case "java": case "kt": case "c": case "cpp": case "cs":
                words = "public|private|protected|static|final|void|int|long|double|float|boolean|bool|char|byte|short|class|interface|enum|extends|implements|new|return|if|else|for|while|do|switch|case|break|continue|try|catch|finally|throw|throws|import|package|namespace|using|struct|union|typedef|const|unsigned|signed|virtual|override|abstract|fun|val|var|object|companion|when|is|in|as|this|super|null|true|false|String|async|await|internal|sealed|data|init|sizeof|auto|template|typename|nullptr|foreach|get|set";
                break;
            default:
                words = "const|let|var|function|return|if|else|for|while|class|new|import|from|export|default|await|async|true|false|null|undefined|this|typeof|instanceof|switch|case|break|continue|try|catch|throw|interface|type|enum|extends|implements|public|private|readonly|void";
        }
        return "\\b(" + words + ")\\b";
    }
}
