import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

public final class SearchEngine {

    public static final int MAX_MATCHES = 10000;

    public static final class Options {
        public final String query;
        public final boolean caseSensitive;
        public final boolean regex;

        public Options(String query, boolean caseSensitive, boolean regex) {
            this.query = query == null ? "" : query;
            this.caseSensitive = caseSensitive;
            this.regex = regex;
        }
    }

    public static final class Match {
        public final int start;
        public final int end;

        public Match(int start, int end) {
            this.start = start;
            this.end = end;
        }

        public int length() {
            return end - start;
        }
    }

    public static final class Result {
        public final List<Match> matches;
        public final boolean truncated;
        public final String error;

        Result(List<Match> matches, boolean truncated, String error) {
            this.matches = Collections.unmodifiableList(matches);
            this.truncated = truncated;
            this.error = error;
        }

        public boolean hasError() {
            return error != null;
        }
    }

    public static final class ReplaceResult {
        public final String text;
        public final int count;
        public final String error;

        ReplaceResult(String text, int count, String error) {
            this.text = text;
            this.count = count;
            this.error = error;
        }

        public boolean hasError() {
            return error != null;
        }
    }

    private SearchEngine() {
    }

    public static Result findAll(String text, Options options) {
        return findAll(text, options, MAX_MATCHES);
    }

    public static Result findAll(String text, Options options, int limit) {
        String safeText = text == null ? "" : text;
        List<Match> matches = new ArrayList<Match>();
        if (options == null || options.query.isEmpty() || safeText.isEmpty()) {
            return new Result(matches, false, null);
        }
        int safeLimit = Math.max(1, limit);
        if (options.regex) {
            Pattern pattern;
            try {
                pattern = compile(options);
            } catch (PatternSyntaxException e) {
                return new Result(matches, false, friendlyError(e));
            }
            Matcher matcher = pattern.matcher(safeText);
            int searchFrom = 0;
            while (searchFrom <= safeText.length() && matcher.find(searchFrom)) {
                matches.add(new Match(matcher.start(), matcher.end()));
                if (matches.size() >= safeLimit) {
                    return new Result(matches, true, null);
                }
                searchFrom = matcher.end() > matcher.start()
                        ? matcher.end() : matcher.end() + 1;
            }
            return new Result(matches, false, null);
        }
        int queryLength = options.query.length();
        int index = 0;
        while (index <= safeText.length() - queryLength) {
            if (safeText.regionMatches(!options.caseSensitive, index,
                    options.query, 0, queryLength)) {
                matches.add(new Match(index, index + queryLength));
                if (matches.size() >= safeLimit) {
                    return new Result(matches, true, null);
                }
                index += queryLength;
            } else {
                index++;
            }
        }
        return new Result(matches, false, null);
    }

    public static Match findNext(String text, Options options, int fromOffset) {
        Result result = findAll(text, options);
        if (result.matches.isEmpty()) {
            return null;
        }
        for (Match match : result.matches) {
            if (match.start >= fromOffset) {
                return match;
            }
        }
        return result.matches.get(0);
    }

    public static Match findPrevious(String text, Options options, int fromOffset) {
        Result result = findAll(text, options);
        if (result.matches.isEmpty()) {
            return null;
        }
        Match previous = null;
        for (Match match : result.matches) {
            if (match.start < fromOffset) {
                previous = match;
            } else {
                break;
            }
        }
        return previous == null
                ? result.matches.get(result.matches.size() - 1) : previous;
    }

    public static int indexForOffset(List<Match> matches, int offset) {
        if (matches == null || matches.isEmpty()) {
            return -1;
        }
        for (int i = 0; i < matches.size(); i++) {
            if (matches.get(i).start == offset) {
                return i;
            }
        }
        for (int i = 0; i < matches.size(); i++) {
            if (matches.get(i).start > offset) {
                return i;
            }
        }
        return matches.size() - 1;
    }

    public static ReplaceResult replaceAll(String text, Options options,
                                           String replacement) {
        String safeText = text == null ? "" : text;
        String safeReplacement = replacement == null ? "" : replacement;
        if (options == null || options.query.isEmpty()) {
            return new ReplaceResult(safeText, 0, null);
        }
        if (!options.regex) {
            Result result = findAll(safeText, options, Integer.MAX_VALUE);
            if (result.matches.isEmpty()) {
                return new ReplaceResult(safeText, 0, null);
            }
            StringBuilder out = new StringBuilder(safeText.length());
            int last = 0;
            for (Match match : result.matches) {
                out.append(safeText, last, match.start);
                out.append(safeReplacement);
                last = match.end;
            }
            out.append(safeText, last, safeText.length());
            return new ReplaceResult(out.toString(), result.matches.size(), null);
        }
        Pattern pattern;
        try {
            pattern = compile(options);
        } catch (PatternSyntaxException e) {
            return new ReplaceResult(safeText, 0, friendlyError(e));
        }
        Matcher matcher = pattern.matcher(safeText);
        StringBuilder out = new StringBuilder(safeText.length());
        int last = 0;
        int count = 0;
        int searchFrom = 0;
        try {
            while (searchFrom <= safeText.length() && matcher.find(searchFrom)) {
                out.append(safeText, last, matcher.start());
                out.append(expandReplacement(matcher, safeReplacement));
                last = matcher.end();
                count++;
                searchFrom = matcher.end() > matcher.start()
                        ? matcher.end() : matcher.end() + 1;
                if (matcher.end() == matcher.start() && last < safeText.length()) {
                    out.append(safeText.charAt(last));
                    last++;
                }
            }
        } catch (IllegalArgumentException e) {
            return new ReplaceResult(safeText, 0, e.getMessage());
        } catch (IndexOutOfBoundsException e) {
            return new ReplaceResult(safeText, 0, "Replacement group does not exist");
        }
        out.append(safeText, last, safeText.length());
        return new ReplaceResult(out.toString(), count, null);
    }

    public static ReplaceResult replaceOne(String text, Options options,
                                           Match match, String replacement) {
        String safeText = text == null ? "" : text;
        String safeReplacement = replacement == null ? "" : replacement;
        if (match == null || match.start < 0 || match.end > safeText.length()
                || match.end < match.start) {
            return new ReplaceResult(safeText, 0, null);
        }
        String expanded = safeReplacement;
        if (options != null && options.regex) {
            Pattern pattern;
            try {
                pattern = compile(options);
            } catch (PatternSyntaxException e) {
                return new ReplaceResult(safeText, 0, friendlyError(e));
            }
            Matcher matcher = pattern.matcher(safeText);
            if (!matcher.find(match.start) || matcher.start() != match.start
                    || matcher.end() != match.end) {
                return new ReplaceResult(safeText, 0, null);
            }
            try {
                expanded = expandReplacement(matcher, safeReplacement);
            } catch (IllegalArgumentException e) {
                return new ReplaceResult(safeText, 0, e.getMessage());
            } catch (IndexOutOfBoundsException e) {
                return new ReplaceResult(safeText, 0, "Replacement group does not exist");
            }
        }
        String out = safeText.substring(0, match.start) + expanded
                + safeText.substring(match.end);
        return new ReplaceResult(out, 1, null);
    }

    public static String expandReplacement(Matcher matcher, String replacement) {
        StringBuilder out = new StringBuilder();
        int i = 0;
        while (i < replacement.length()) {
            char c = replacement.charAt(i);
            if (c == '\\' && i + 1 < replacement.length()) {
                out.append(replacement.charAt(i + 1));
                i += 2;
            } else if (c == '$' && i + 1 < replacement.length()) {
                char next = replacement.charAt(i + 1);
                if (next == '$') {
                    out.append('$');
                    i += 2;
                } else if (next == '{') {
                    int close = replacement.indexOf('}', i + 2);
                    if (close < 0) {
                        throw new IllegalArgumentException("Missing closing brace in replacement");
                    }
                    String name = replacement.substring(i + 2, close);
                    String value;
                    try {
                        value = matcher.group(name);
                    } catch (IllegalArgumentException e) {
                        throw new IllegalArgumentException("Unknown replacement group: " + name);
                    }
                    if (value != null) {
                        out.append(value);
                    }
                    i = close + 1;
                } else if (Character.isDigit(next)) {
                    int end = i + 1;
                    while (end < replacement.length()
                            && Character.isDigit(replacement.charAt(end))) {
                        end++;
                    }
                    int group = Integer.parseInt(replacement.substring(i + 1, end));
                    if (group > matcher.groupCount()) {
                        throw new IllegalArgumentException(
                                "Replacement group does not exist: $" + group);
                    }
                    String value = matcher.group(group);
                    if (value != null) {
                        out.append(value);
                    }
                    i = end;
                } else {
                    out.append(c);
                    i++;
                }
            } else {
                out.append(c);
                i++;
            }
        }
        return out.toString();
    }

    public static String quoteLiteral(String query) {
        return Pattern.quote(query == null ? "" : query);
    }

    private static Pattern compile(Options options) {
        int flags = Pattern.MULTILINE;
        if (!options.caseSensitive) {
            flags |= Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE;
        }
        return Pattern.compile(options.query, flags);
    }

    private static String friendlyError(PatternSyntaxException e) {
        String description = e.getDescription();
        if (description == null || description.isEmpty()) {
            return "Invalid regular expression";
        }
        return "Invalid regular expression: " + description;
    }
}
