package com.butterflugel.texteditor;

final class Syntax {
    static String commentsFor(String type) {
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

    static String keywordsFor(String type) {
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
                words = "func|let|var|class|struct|enum|protocol|extension|import|return|if|else|guard|for|while|repeat|switch|case|default|break|continue|in|where|do|try|catch|throw|throws|defer|init|deinit|self|super|nil|true|false|public|private|internal|fileprivate|open|static|final|override|mutating|weak|unowned|lazy|some|any|async|await|actor|typealias|associatedtype|as|is|print|Int|Double|String|Bool|Array|Dictionary|Optional";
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
