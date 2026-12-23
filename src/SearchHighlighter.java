import \u0061ndroid.text.Editable;
import \u0061ndroid.text.Spannable;
import \u0061ndroid.text.style.BackgroundColorSpan;

import java.util.List;

public final class SearchHighlighter {

    public static class MatchSpan extends BackgroundColorSpan {
        public MatchSpan(int color) {
            super(color);
        }
    }

    public static final class CurrentMatchSpan extends MatchSpan {
        public CurrentMatchSpan(int color) {
            super(color);
        }
    }

    private static final int MAX_SPAN_CHUNK = 1500;
    private static final int MAX_SPANS = 10000;

    private SearchHighlighter() {
    }

    public static void apply(Editable editable, List<SearchEngine.Match> matches,
                             int currentIndex, int matchColor, int currentColor) {
        if (editable == null) {
            return;
        }
        clear(editable);
        if (matches == null || matches.isEmpty()) {
            return;
        }
        int applied = 0;
        for (int i = 0; i < matches.size() && applied < MAX_SPANS; i++) {
            if (i == currentIndex) {
                continue;
            }
            applied += applyMatch(editable, matches.get(i),
                    new MatchSpan(matchColor), MAX_SPANS - applied);
        }
        if (currentIndex >= 0 && currentIndex < matches.size()) {
            applyMatch(editable, matches.get(currentIndex),
                    new CurrentMatchSpan(currentColor), MAX_SPAN_CHUNK);
        }
    }

    public static void clear(Editable editable) {
        if (editable == null) {
            return;
        }
        MatchSpan[] spans = editable.getSpans(0, editable.length(), MatchSpan.class);
        for (MatchSpan span : spans) {
            editable.removeSpan(span);
        }
    }

    private static int applyMatch(Editable editable, SearchEngine.Match match,
                                  MatchSpan span, int budget) {
        if (match == null || budget <= 0) {
            return 0;
        }
        int start = Math.max(0, Math.min(match.start, editable.length()));
        int end = Math.max(start, Math.min(match.end, editable.length()));
        if (end <= start) {
            return 0;
        }
        int applied = 0;
        int chunkStart = start;
        boolean first = true;
        while (chunkStart < end && applied < budget) {
            int chunkEnd = Math.min(end, chunkStart + MAX_SPAN_CHUNK);
            MatchSpan chunkSpan = first ? span
                    : new MatchSpan(span.getBackgroundColor());
            editable.setSpan(chunkSpan, chunkStart, chunkEnd,
                    Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
            first = false;
            applied++;
            chunkStart = chunkEnd;
        }
        return applied;
    }
}
