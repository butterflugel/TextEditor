import \u0061ndroid.content.Context;
import \u0061ndroid.graphics.Canvas;
import \u0061ndroid.graphics.Paint;
import \u0061ndroid.graphics.Typeface;
import \u0061ndroid.text.Editable;
import \u0061ndroid.text.InputType;
import \u0061ndroid.text.Layout;
import \u0061ndroid.text.TextWatcher;
import \u0061ndroid.util.AttributeSet;
import \u0061ndroid.util.TypedValue;
import \u0061ndroid.view.Gravity;
import \u0061ndroid.widget.EditText;
import \u0061ndroid.widget.TextView;

import java.util.ArrayDeque;
import java.util.Arrays;

public final class CodeEditText extends EditText {

    public interface OnEditorChangeListener {
        void onEditorChanged(CodeEditText editor);
    }

    private static final class Edit {
        int start;
        String removed;
        String inserted;
        int cursorBefore;
        int cursorAfter;
        long time;

        Edit(int start, String removed, String inserted,
             int cursorBefore, int cursorAfter, long time) {
            this.start = start;
            this.removed = removed;
            this.inserted = inserted;
            this.cursorBefore = cursorBefore;
            this.cursorAfter = cursorAfter;
            this.time = time;
        }
    }

    private static final int MAX_HISTORY = 200;
    private static final long GROUP_WINDOW_MS = 1200;

    private final EditorSettings settings = new EditorSettings();
    private final Paint gutterPaint = new Paint();
    private final Paint gutterBackgroundPaint = new Paint();
    private final Paint currentLinePaint = new Paint();
    private final Paint dividerPaint = new Paint();
    private final ArrayDeque<Edit> undoStack = new ArrayDeque<Edit>();
    private final ArrayDeque<Edit> redoStack = new ArrayDeque<Edit>();

    private OnEditorChangeListener listener;
    private int[] lineStarts = new int[]{0};
    private int gutterWidth = 0;
    private boolean internalEdit = false;
    private boolean loadingText = false;
    private int pendingStart = 0;
    private String pendingRemoved = "";
    private String pendingInserted = "";
    private int pendingCursorBefore = 0;

    public CodeEditText(Context context) {
        super(context);
        init();
    }

    public CodeEditText(Context context, AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    public CodeEditText(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init();
    }

    private void init() {
        setGravity(Gravity.TOP | Gravity.START);
        setSingleLine(false);
        setInputType(InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        setTypeface(Typeface.MONOSPACE);
        setIncludeFontPadding(false);
        setLineSpacing(0f, 1.15f);
        gutterPaint.setAntiAlias(true);
        gutterPaint.setTypeface(Typeface.MONOSPACE);
        gutterPaint.setTextAlign(Paint.Align.RIGHT);
        gutterPaint.setColor(0xFF888888);
        gutterBackgroundPaint.setColor(0x11000000);
        currentLinePaint.setColor(0x18000000);
        dividerPaint.setColor(0x22000000);
        dividerPaint.setStrokeWidth(1f);
        super.setTextSize(TypedValue.COMPLEX_UNIT_SP, settings.fontSizeSp);
        gutterPaint.setTextSize(getTextSize());
        setHorizontallyScrolling(!settings.wrapText);
        updateGutterWidth(true);
        addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
                pendingStart = start;
                pendingRemoved = s.subSequence(start, start + count).toString();
                pendingCursorBefore = getSelectionStart();
            }

            public void onTextChanged(CharSequence s, int start, int before, int count) {
                pendingInserted = s.subSequence(start, start + count).toString();
            }

            public void afterTextChanged(Editable s) {
                if (internalEdit || loadingText) {
                    refreshLineStarts();
                    updateGutterWidth(false);
                    notifyChanged();
                    return;
                }
                processUserEdit(pendingStart, pendingRemoved, pendingInserted,
                        pendingCursorBefore);
            }
        });
    }

    public void setOnEditorChangeListener(OnEditorChangeListener listener) {
        this.listener = listener;
    }

    public EditorSettings settings() {
        return settings;
    }

    public void applySettings(EditorSettings newSettings) {
        settings.copyFrom(newSettings);
        super.setTextSize(TypedValue.COMPLEX_UNIT_SP, settings.fontSizeSp);
        gutterPaint.setTextSize(getTextSize());
        setHorizontallyScrolling(!settings.wrapText);
        updateGutterWidth(true);
        requestLayout();
        invalidate();
        notifyChanged();
    }

    public void setEditorColors(int background, int text, int gutterBackground,
                                int gutterText, int currentLine, int divider) {
        setBackgroundColor(background);
        setTextColor(text);
        gutterBackgroundPaint.setColor(gutterBackground);
        gutterPaint.setColor(gutterText);
        currentLinePaint.setColor(currentLine);
        dividerPaint.setColor(divider);
        invalidate();
    }

    @Override
    public void setTextSize(float size) {
        super.setTextSize(size);
        if (gutterPaint != null) {
            gutterPaint.setTextSize(getTextSize());
            updateGutterWidth(true);
        }
    }

    @Override
    public void setTextSize(int unit, float size) {
        super.setTextSize(unit, size);
        if (gutterPaint != null) {
            gutterPaint.setTextSize(getTextSize());
            updateGutterWidth(true);
        }
    }

    @Override
    public void setText(CharSequence text, TextView.BufferType type) {
        super.setText(text, type);
        if (undoStack != null) {
            undoStack.clear();
            redoStack.clear();
        }
        if (lineStarts != null) {
            refreshLineStarts();
            updateGutterWidth(false);
        }
    }

    public void loadText(String text, int cursor) {
        loadingText = true;
        super.setText(text == null ? "" : text, TextView.BufferType.EDITABLE);
        loadingText = false;
        undoStack.clear();
        redoStack.clear();
        refreshLineStarts();
        updateGutterWidth(true);
        int safeCursor = clamp(cursor, 0, length());
        setSelection(safeCursor);
        scrollTo(0, 0);
        post(new Runnable() {
            public void run() {
                ensureCursorVisible();
            }
        });
        notifyChanged();
    }

    public String getDocumentText() {
        Editable text = getText();
        return text == null ? "" : text.toString();
    }

    public boolean canUndo() {
        return !undoStack.isEmpty();
    }

    public boolean canRedo() {
        return !redoStack.isEmpty();
    }

    public void clearUndoHistory() {
        undoStack.clear();
        redoStack.clear();
        notifyChanged();
    }

    public boolean undo() {
        if (undoStack.isEmpty()) {
            return false;
        }
        Edit edit = undoStack.removeLast();
        applyEdit(edit.start, edit.inserted, edit.removed, edit.cursorBefore);
        redoStack.addLast(edit);
        notifyChanged();
        return true;
    }

    public boolean redo() {
        if (redoStack.isEmpty()) {
            return false;
        }
        Edit edit = redoStack.removeLast();
        applyEdit(edit.start, edit.removed, edit.inserted, edit.cursorAfter);
        undoStack.addLast(edit);
        notifyChanged();
        return true;
    }

    public void insertAtCursor(String value) {
        if (value == null || value.isEmpty()) {
            return;
        }
        int start = Math.min(getSelectionStart(), getSelectionEnd());
        int end = Math.max(getSelectionStart(), getSelectionEnd());
        getText().replace(start, end, value);
    }

    public boolean indentSelection() {
        int start = Math.min(getSelectionStart(), getSelectionEnd());
        int end = Math.max(getSelectionStart(), getSelectionEnd());
        int rangeStart = lineStartOffset(start);
        int rangeEnd = end;
        if (rangeEnd > rangeStart && getText().charAt(rangeEnd - 1) == '\n') {
            rangeEnd--;
        }
        String unit = settings.indentUnit();
        String oldRange = getText().subSequence(rangeStart, rangeEnd).toString();
        String[] lines = oldRange.split("\n", -1);
        StringBuilder builder = new StringBuilder();
        for (int i = 0; i < lines.length; i++) {
            if (i > 0) {
                builder.append('\n');
            }
            builder.append(unit).append(lines[i]);
        }
        String newRange = builder.toString();
        replaceRangeAsOneEdit(rangeStart, oldRange, newRange,
                start + unit.length(), end + unit.length() * lines.length);
        return true;
    }

    public boolean outdentSelection() {
        int start = Math.min(getSelectionStart(), getSelectionEnd());
        int end = Math.max(getSelectionStart(), getSelectionEnd());
        int rangeStart = lineStartOffset(start);
        int rangeEnd = end;
        if (rangeEnd > rangeStart && getText().charAt(rangeEnd - 1) == '\n') {
            rangeEnd--;
        }
        String oldRange = getText().subSequence(rangeStart, rangeEnd).toString();
        String[] lines = oldRange.split("\n", -1);
        StringBuilder builder = new StringBuilder();
        int removedFirst = 0;
        int removedTotal = 0;
        for (int i = 0; i < lines.length; i++) {
            if (i > 0) {
                builder.append('\n');
            }
            int remove = removableIndent(lines[i]);
            if (i == 0) {
                removedFirst = remove;
            }
            removedTotal += remove;
            builder.append(lines[i].substring(remove));
        }
        if (removedTotal == 0) {
            return false;
        }
        replaceRangeAsOneEdit(rangeStart, oldRange, builder.toString(),
                Math.max(rangeStart, start - removedFirst),
                Math.max(rangeStart, end - removedTotal));
        return true;
    }

    public int getCursorLine() {
        int offset = clamp(getSelectionEnd(), 0, length());
        int index = Arrays.binarySearch(lineStarts, offset);
        if (index >= 0) {
            return index + 1;
        }
        return -index - 1;
    }

    public int getCursorColumn() {
        int offset = clamp(getSelectionEnd(), 0, length());
        int lineStart = lineStartOffset(offset);
        int column = 1;
        for (int i = lineStart; i < offset; i++) {
            if (getText().charAt(i) == '\t') {
                int width = EditorSettings.clampTabWidth(settings.tabWidth);
                column += width - ((column - 1) % width);
            } else {
                column++;
            }
        }
        return column;
    }

    public int getLogicalLineCount() {
        return lineStarts.length;
    }

    public int getSelectedCharCount() {
        return Math.abs(getSelectionEnd() - getSelectionStart());
    }

    public int countWords() {
        String text = getDocumentText();
        int count = 0;
        boolean inWord = false;
        for (int i = 0; i < text.length(); i++) {
            if (Character.isWhitespace(text.charAt(i))) {
                inWord = false;
            } else if (!inWord) {
                inWord = true;
                count++;
            }
        }
        return count;
    }

    public void ensureCursorVisible() {
        Layout layout = getLayout();
        if (layout == null || getHeight() == 0) {
            return;
        }
        int offset = clamp(getSelectionEnd(), 0, length());
        int line = layout.getLineForOffset(offset);
        int top = layout.getLineTop(line) + getTotalPaddingTop();
        int bottom = layout.getLineBottom(line) + getTotalPaddingTop();
        int margin = getLineHeight();
        int newScrollY = getScrollY();
        if (top - margin < newScrollY) {
            newScrollY = Math.max(0, top - margin);
        } else if (bottom + margin > newScrollY + getHeight()) {
            newScrollY = bottom + margin - getHeight();
        }
        int newScrollX = getScrollX();
        if (!settings.wrapText) {
            float x = layout.getPrimaryHorizontal(offset) + getTotalPaddingLeft();
            int leftLimit = newScrollX + gutterWidth + dp(8);
            int rightLimit = newScrollX + getWidth() - dp(16);
            if (x < leftLimit) {
                newScrollX = Math.max(0, (int) x - gutterWidth - dp(24));
            } else if (x > rightLimit) {
                newScrollX = (int) x - getWidth() + dp(48);
            }
        } else {
            newScrollX = 0;
        }
        if (newScrollX != getScrollX() || newScrollY != getScrollY()) {
            scrollTo(Math.max(0, newScrollX), Math.max(0, newScrollY));
        }
    }

    @Override
    protected void onSelectionChanged(int selStart, int selEnd) {
        super.onSelectionChanged(selStart, selEnd);
        invalidate();
        notifyChanged();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        Layout layout = getLayout();
        if (layout != null) {
            drawCurrentLine(canvas, layout);
            if (settings.showLineNumbers) {
                drawGutter(canvas, layout);
            }
        }
        super.onDraw(canvas);
    }

    private void drawCurrentLine(Canvas canvas, Layout layout) {
        if (!settings.highlightCurrentLine || !hasFocus()) {
            return;
        }
        int offset = clamp(getSelectionEnd(), 0, length());
        int line = layout.getLineForOffset(offset);
        float top = layout.getLineTop(line) + getTotalPaddingTop();
        float bottom = layout.getLineBottom(line) + getTotalPaddingTop();
        float left = getScrollX();
        float right = getScrollX() + getWidth();
        canvas.drawRect(left, top, right, bottom, currentLinePaint);
    }

    private void drawGutter(Canvas canvas, Layout layout) {
        float left = getScrollX();
        float right = left + gutterWidth;
        float top = getScrollY();
        float bottom = getScrollY() + getHeight();
        canvas.drawRect(left, top, right, bottom, gutterBackgroundPaint);
        canvas.drawLine(right, top, right, bottom, dividerPaint);
        int firstLine = layout.getLineForVertical(
                Math.max(0, getScrollY() - getTotalPaddingTop()));
        int lastLine = layout.getLineForVertical(
                Math.max(0, getScrollY() + getHeight() - getTotalPaddingTop()));
        firstLine = clamp(firstLine, 0, layout.getLineCount() - 1);
        lastLine = clamp(lastLine, 0, layout.getLineCount() - 1);
        float numberX = right - dp(6);
        for (int visualLine = firstLine; visualLine <= lastLine; visualLine++) {
            int offset = layout.getLineStart(visualLine);
            int logicalIndex = Arrays.binarySearch(lineStarts, offset);
            if (logicalIndex < 0) {
                continue;
            }
            float baseline = layout.getLineBaseline(visualLine) + getTotalPaddingTop();
            canvas.drawText(String.valueOf(logicalIndex + 1), numberX, baseline, gutterPaint);
        }
    }

    private void processUserEdit(int start, String removed, String inserted,
                                 int cursorBefore) {
        Editable text = getText();
        int finalStart = start;
        String finalRemoved = removed;
        String finalInserted = inserted;
        int cursorAfter = getSelectionEnd();

        if (settings.autoClosePairs && removed.isEmpty() && inserted.length() == 1
                && isClosingChar(inserted.charAt(0))
                && start + 1 < text.length()
                && text.charAt(start + 1) == inserted.charAt(0)) {
            internalEdit = true;
            text.delete(start, start + 1);
            internalEdit = false;
            setSelection(start + 1);
            refreshLineStarts();
            updateGutterWidth(false);
            notifyChanged();
            return;
        }

        if (settings.autoClosePairs && inserted.length() == 1
                && isOpeningChar(inserted.charAt(0))
                && shouldPair(inserted.charAt(0), start, removed)) {
            char closing = closingFor(inserted.charAt(0));
            internalEdit = true;
            if (removed.isEmpty()) {
                text.insert(start + 1, String.valueOf(closing));
                finalInserted = inserted + closing;
                internalEdit = false;
                setSelection(start + 1);
                cursorAfter = start + 1;
            } else {
                text.insert(start + 1, removed + closing);
                finalInserted = inserted + removed + closing;
                internalEdit = false;
                setSelection(start + 1, start + 1 + removed.length());
                cursorAfter = start + 1 + removed.length();
            }
        } else if (settings.autoClosePairs && inserted.isEmpty()
                && removed.length() == 1 && isOpeningChar(removed.charAt(0))
                && start < text.length()
                && text.charAt(start) == closingFor(removed.charAt(0))) {
            char closing = text.charAt(start);
            internalEdit = true;
            text.delete(start, start + 1);
            internalEdit = false;
            finalRemoved = removed + closing;
            cursorAfter = start;
            setSelection(start);
        } else if (settings.autoIndent && removed.isEmpty() && "\n".equals(inserted)) {
            String baseIndent = leadingWhitespaceBefore(start);
            String indent = baseIndent;
            char before = lastNonWhitespaceBefore(start);
            if (before == '{' || before == '[' || before == '('
                    || (settings.indentAfterColon && before == ':')) {
                indent = baseIndent + settings.indentUnit();
            }
            boolean closingNext = start + 1 < text.length()
                    && isClosingBracket(text.charAt(start + 1));
            internalEdit = true;
            if (closingNext && !indent.equals(baseIndent)) {
                text.insert(start + 1, indent + "\n" + baseIndent);
                finalInserted = "\n" + indent + "\n" + baseIndent;
            } else {
                text.insert(start + 1, indent);
                finalInserted = "\n" + indent;
            }
            internalEdit = false;
            cursorAfter = start + 1 + indent.length();
            setSelection(cursorAfter);
        } else if (!settings.useTabs && removed.isEmpty() && "\t".equals(inserted)) {
            int column = columnAt(start);
            int width = EditorSettings.clampTabWidth(settings.tabWidth);
            int spaces = width - ((column - 1) % width);
            String replacement = repeat(' ', spaces);
            internalEdit = true;
            text.replace(start, start + 1, replacement);
            internalEdit = false;
            finalInserted = replacement;
            cursorAfter = start + spaces;
            setSelection(cursorAfter);
        } else if (settings.autoIndent && removed.isEmpty() && inserted.length() == 1
                && isClosingBracket(inserted.charAt(0))) {
            int lineStart = lineStartOffset(start);
            String prefix = text.subSequence(lineStart, start).toString();
            int remove = removableIndent(prefix);
            if (remove > 0 && isAllWhitespace(prefix)) {
                internalEdit = true;
                text.delete(start - remove, start);
                internalEdit = false;
                finalStart = lineStart;
                finalRemoved = prefix;
                finalInserted = prefix.substring(0, prefix.length() - remove) + inserted;
                cursorAfter = start - remove + 1;
                setSelection(cursorAfter);
            }
        }

        refreshLineStarts();
        updateGutterWidth(false);
        if (!finalRemoved.equals(finalInserted)) {
            recordEdit(finalStart, finalRemoved, finalInserted, cursorBefore, cursorAfter);
        }
        notifyChanged();
        post(new Runnable() {
            public void run() {
                ensureCursorVisible();
            }
        });
    }

    private void recordEdit(int start, String removed, String inserted,
                            int cursorBefore, int cursorAfter) {
        long now = System.currentTimeMillis();
        redoStack.clear();
        if (!undoStack.isEmpty()) {
            Edit last = undoStack.peekLast();
            boolean mergeInsert = removed.isEmpty() && inserted.length() == 1
                    && !"\n".equals(inserted)
                    && last.removed.isEmpty() && last.inserted.length() >= 1
                    && !last.inserted.contains("\n")
                    && start == last.start + last.inserted.length()
                    && now - last.time <= GROUP_WINDOW_MS;
            boolean mergeDelete = inserted.isEmpty() && removed.length() == 1
                    && last.inserted.isEmpty() && last.removed.length() >= 1
                    && start == last.start - 1
                    && now - last.time <= GROUP_WINDOW_MS;
            if (mergeInsert) {
                last.inserted = last.inserted + inserted;
                last.cursorAfter = cursorAfter;
                last.time = now;
                return;
            }
            if (mergeDelete) {
                last.start = start;
                last.removed = removed + last.removed;
                last.cursorAfter = cursorAfter;
                last.time = now;
                return;
            }
        }
        undoStack.addLast(new Edit(start, removed, inserted, cursorBefore, cursorAfter, now));
        while (undoStack.size() > MAX_HISTORY) {
            undoStack.removeFirst();
        }
    }

    private void applyEdit(int start, String currentText, String replacement, int cursor) {
        int safeStart = clamp(start, 0, length());
        int safeEnd = clamp(start + currentText.length(), safeStart, length());
        internalEdit = true;
        getText().replace(safeStart, safeEnd, replacement);
        internalEdit = false;
        setSelection(clamp(cursor, 0, length()));
        refreshLineStarts();
        updateGutterWidth(false);
        post(new Runnable() {
            public void run() {
                ensureCursorVisible();
            }
        });
    }

    private void replaceRangeAsOneEdit(int start, String oldRange, String newRange,
                                       int selectionStart, int selectionEnd) {
        int cursorBefore = getSelectionStart();
        internalEdit = true;
        getText().replace(start, start + oldRange.length(), newRange);
        internalEdit = false;
        setSelection(clamp(selectionStart, 0, length()), clamp(selectionEnd, 0, length()));
        refreshLineStarts();
        updateGutterWidth(false);
        recordEdit(start, oldRange, newRange, cursorBefore, getSelectionEnd());
        notifyChanged();
    }

    private void refreshLineStarts() {
        Editable text = getText();
        if (text == null) {
            lineStarts = new int[]{0};
            return;
        }
        int count = 1;
        for (int i = 0; i < text.length(); i++) {
            if (text.charAt(i) == '\n') {
                count++;
            }
        }
        int[] starts = new int[count];
        starts[0] = 0;
        int index = 1;
        for (int i = 0; i < text.length(); i++) {
            if (text.charAt(i) == '\n') {
                starts[index++] = i + 1;
            }
        }
        lineStarts = starts;
    }

    private void updateGutterWidth(boolean force) {
        int newWidth = 0;
        if (settings.showLineNumbers) {
            int digits = Math.max(3, String.valueOf(lineStarts.length).length());
            float charWidth = gutterPaint.measureText("0");
            newWidth = (int) Math.ceil(dp(6) + digits * charWidth + dp(6));
        }
        if (force || newWidth != gutterWidth) {
            gutterWidth = newWidth;
            setPadding(gutterWidth + dp(8), dp(8), dp(8), dp(8));
        }
    }

    private int lineStartOffset(int offset) {
        int safeOffset = clamp(offset, 0, length());
        int index = Arrays.binarySearch(lineStarts, safeOffset);
        if (index >= 0) {
            return lineStarts[index];
        }
        return lineStarts[-index - 2];
    }

    private String leadingWhitespaceBefore(int offset) {
        int lineStart = lineStartOffset(offset);
        StringBuilder builder = new StringBuilder();
        for (int i = lineStart; i < offset; i++) {
            char c = getText().charAt(i);
            if (c == ' ' || c == '\t') {
                builder.append(c);
            } else {
                break;
            }
        }
        return builder.toString();
    }

    private char lastNonWhitespaceBefore(int offset) {
        for (int i = offset - 1; i >= 0; i--) {
            char c = getText().charAt(i);
            if (c == '\n') {
                return 0;
            }
            if (!Character.isWhitespace(c)) {
                return c;
            }
        }
        return 0;
    }

    private int columnAt(int offset) {
        int lineStart = lineStartOffset(offset);
        int column = 1;
        for (int i = lineStart; i < offset && i < length(); i++) {
            if (getText().charAt(i) == '\t') {
                int width = EditorSettings.clampTabWidth(settings.tabWidth);
                column += width - ((column - 1) % width);
            } else {
                column++;
            }
        }
        return column;
    }

    private int removableIndent(String line) {
        if (line.startsWith("\t")) {
            return 1;
        }
        int count = 0;
        int width = EditorSettings.clampTabWidth(settings.tabWidth);
        while (count < line.length() && count < width && line.charAt(count) == ' ') {
            count++;
        }
        return count;
    }

    private boolean shouldPair(char opening, int start, String removed) {
        if (!removed.isEmpty()) {
            return true;
        }
        if (opening == '<') {
            return settings.autoCloseAngleBrackets;
        }
        if (opening == '"' || opening == '\'' || opening == '`') {
            if (start > 0) {
                char before = getText().charAt(start - 1);
                if (Character.isLetterOrDigit(before)) {
                    return false;
                }
            }
            if (start + 1 < length()) {
                char after = getText().charAt(start + 1);
                if (Character.isLetterOrDigit(after)) {
                    return false;
                }
            }
        }
        return true;
    }

    private boolean isOpeningChar(char c) {
        return c == '(' || c == '[' || c == '{' || c == '<'
                || c == '"' || c == '\'' || c == '`';
    }

    private boolean isClosingChar(char c) {
        return c == ')' || c == ']' || c == '}' || c == '>'
                || c == '"' || c == '\'' || c == '`';
    }

    private boolean isClosingBracket(char c) {
        return c == ')' || c == ']' || c == '}';
    }

    private char closingFor(char opening) {
        if (opening == '(') {
            return ')';
        }
        if (opening == '[') {
            return ']';
        }
        if (opening == '{') {
            return '}';
        }
        if (opening == '<') {
            return '>';
        }
        return opening;
    }

    private boolean isAllWhitespace(String value) {
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c != ' ' && c != '\t') {
                return false;
            }
        }
        return true;
    }

    private String repeat(char c, int count) {
        StringBuilder builder = new StringBuilder();
        for (int i = 0; i < count; i++) {
            builder.append(c);
        }
        return builder.toString();
    }

    private int dp(int value) {
        float density = getResources().getDisplayMetrics().density;
        return Math.round(value * density);
    }

    private int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    private void notifyChanged() {
        if (listener != null) {
            listener.onEditorChanged(this);
        }
    }
}
