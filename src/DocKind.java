import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public enum DocKind {
    TEXT("text", "Text", "text/plain", "txt", "text"),
    MARKDOWN("markdown", "Markdown", "text/markdown", "md", "markdown", "mdown"),
    HTML("html", "HTML", "text/html", "html", "htm", "xhtml"),
    CSS("css", "CSS", "text/css", "css", "scss", "less"),
    JAVASCRIPT("javascript", "JavaScript", "text/javascript", "js", "mjs", "cjs", "jsx"),
    TYPESCRIPT("typescript", "TypeScript", "text/typescript", "ts", "tsx", "mts", "cts"),
    JSON("json", "JSON", "application/json", "json", "jsonc", "json5"),
    XML("xml", "XML", "application/xml", "xml", "svg", "plist"),
    JAVA("java", "Java", "text/x-java-source", "java"),
    KOTLIN("kotlin", "Kotlin", "text/x-kotlin", "kt", "kts"),
    PYTHON("python", "Python", "text/x-python", "py", "pyw"),
    C("c", "C", "text/x-c", "c", "h"),
    CPP("cpp", "C++", "text/x-c++src", "cpp", "cc", "cxx", "hpp", "hh", "hxx"),
    CSHARP("csharp", "C#", "text/x-csharp", "cs"),
    GO("go", "Go", "text/x-go", "go"),
    RUST("rust", "Rust", "text/x-rustsrc", "rs"),
    PHP("php", "PHP", "application/x-httpd-php", "php"),
    RUBY("ruby", "Ruby", "text/x-ruby", "rb", "gemspec"),
    SHELL("shell", "Shell", "application/x-sh", "sh", "bash", "zsh", "fish"),
    SQL("sql", "SQL", "application/sql", "sql"),
    YAML("yaml", "YAML", "application/yaml", "yaml", "yml"),
    TOML("toml", "TOML", "application/toml", "toml"),
    INI("ini", "INI", "text/plain", "ini", "cfg", "conf", "properties", "env"),
    CSV("csv", "CSV", "text/csv", "csv", "tsv"),
    DOCKER("docker", "Dockerfile", "text/plain"),
    MAKE("make", "Makefile", "text/plain", "mk"),
    GRADLE("gradle", "Gradle", "text/plain", "gradle"),
    LOG("log", "Log", "text/plain", "log"),
    DIFF("diff", "Diff", "text/x-diff", "diff", "patch");

    private final String id;
    private final String label;
    private final String mime;
    private final List<String> extensions;

    DocKind(String id, String label, String mime, String... extensions) {
        this.id = id;
        this.label = label;
        this.mime = mime;
        this.extensions = Collections.unmodifiableList(Arrays.asList(extensions));
    }

    public String id() {
        return id;
    }

    public String label() {
        return label;
    }

    public String mime() {
        return mime;
    }

    public List<String> extensions() {
        return extensions;
    }

    public String primaryExtension() {
        return extensions.isEmpty() ? "" : extensions.get(0);
    }

    public boolean supportsPreview() {
        return this == MARKDOWN || this == HTML;
    }

    public boolean supportsFormat() {
        switch (this) {
            case MARKDOWN:
            case HTML:
            case CSS:
            case JAVASCRIPT:
            case TYPESCRIPT:
            case JSON:
            case XML:
            case JAVA:
            case KOTLIN:
            case PYTHON:
            case C:
            case CPP:
            case CSHARP:
            case GO:
            case RUST:
            case PHP:
            case RUBY:
            case SHELL:
            case SQL:
            case YAML:
            case TOML:
            case INI:
            case CSV:
                return true;
            default:
                return false;
        }
    }

    public boolean supportsValidate() {
        return supportsFormat() || this == DOCKER || this == MAKE || this == GRADLE;
    }

    public boolean supportsSort() {
        return this != HTML && this != XML && this != MARKDOWN && this != DIFF;
    }

    public static DocKind fromId(String id) {
        if (id != null) {
            for (DocKind kind : values()) {
                if (kind.id.equalsIgnoreCase(id.trim())) {
                    return kind;
                }
            }
        }
        return TEXT;
    }

    public static DocKind fromExtension(String extension) {
        String ext = cleanExtension(extension);
        if (!ext.isEmpty()) {
            for (DocKind kind : values()) {
                if (kind.extensions.contains(ext)) {
                    return kind;
                }
            }
        }
        return TEXT;
    }

    public static DocKind fromFileName(String fileName) {
        String name = fileNameOnly(fileName).toLowerCase(Locale.US);
        if (name.equals("dockerfile") || name.startsWith("dockerfile.")) {
            return DOCKER;
        }
        if (name.equals("makefile") || name.equals("gnumakefile")) {
            return MAKE;
        }
        if (name.equals(".env") || name.startsWith(".env.")) {
            return INI;
        }
        if (name.equals(".gitignore") || name.equals(".gitattributes")
                || name.equals(".editorconfig") || name.equals("license")
                || name.equals("copying") || name.equals("readme")
                || name.equals("changelog") || name.equals("authors")) {
            return TEXT;
        }
        return fromExtension(extensionOf(name));
    }

    public static String fileNameOnly(String path) {
        if (path == null) {
            return "";
        }
        String name = path.trim();
        int slash = Math.max(name.lastIndexOf('/'), name.lastIndexOf('\\'));
        if (slash >= 0 && slash + 1 < name.length()) {
            name = name.substring(slash + 1);
        }
        return name;
    }

    public static String extensionOf(String fileName) {
        String name = fileNameOnly(fileName);
        int dot = name.lastIndexOf('.');
        if (dot <= 0 || dot == name.length() - 1) {
            return "";
        }
        return name.substring(dot + 1).toLowerCase(Locale.US);
    }

    public static String baseNameOf(String fileName) {
        String name = fileNameOnly(fileName);
        int dot = name.lastIndexOf('.');
        if (dot <= 0) {
            return name;
        }
        return name.substring(0, dot);
    }

    public static String cleanExtension(String extension) {
        if (extension == null) {
            return "";
        }
        String ext = extension.trim().toLowerCase(Locale.US);
        while (ext.startsWith(".")) {
            ext = ext.substring(1);
        }
        return ext;
    }

    public static String withExtension(String fileName, String extension) {
        String base = baseNameOf(sanitizeFileName(fileName));
        String ext = cleanExtension(extension);
        if (base.isEmpty()) {
            base = "untitled";
        }
        return ext.isEmpty() ? base : base + "." + ext;
    }

    public static String sanitizeFileName(String fileName) {
        String name = fileNameOnly(fileName);
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < name.length(); i++) {
            char c = name.charAt(i);
            if (c < 32 || c == '/' || c == '\\' || c == ':' || c == '*'
                    || c == '?' || c == '"' || c == '<' || c == '>' || c == '|') {
                out.append('_');
            } else {
                out.append(c);
            }
        }
        String clean = out.toString().trim();
        if (clean.isEmpty() || clean.equals(".") || clean.equals("..")) {
            return "untitled.txt";
        }
        return clean;
    }

    public static boolean isValidFileName(String fileName) {
        if (fileName == null) {
            return false;
        }
        String name = fileName.trim();
        return !name.isEmpty() && !name.equals(".") && !name.equals("..")
                && name.equals(sanitizeFileName(name));
    }

    public static String uniqueName(String desired, Collection<String> existing) {
        String clean = sanitizeFileName(desired);
        Set<String> taken = new HashSet<String>();
        if (existing != null) {
            for (String name : existing) {
                if (name != null) {
                    taken.add(fileNameOnly(name).toLowerCase(Locale.US));
                }
            }
        }
        if (!taken.contains(clean.toLowerCase(Locale.US))) {
            return clean;
        }
        String base = baseNameOf(clean);
        String ext = extensionOf(clean);
        for (int i = 2; i < 10000; i++) {
            String candidate = ext.isEmpty()
                    ? base + " (" + i + ")"
                    : base + " (" + i + ")." + ext;
            if (!taken.contains(candidate.toLowerCase(Locale.US))) {
                return candidate;
            }
        }
        return clean;
    }
}
