package software.coley.recaf.ui.control.richtext;

import jakarta.annotation.Nonnull;
import javafx.scene.input.KeyCode;

import java.util.function.IntFunction;

/**
 * Indentation unit of a document.
 *
 * @param unit
 * 		Text of a single indentation level.
 *
 * @author Matt Coley
 */
public record IndentationStyle(@Nonnull String unit) {
	/** Style that indents with a tab character. */
	public static final IndentationStyle TABS = new IndentationStyle("\t");
	/** Number of characters following the caret that {@link #newline(String, String)} should be given. */
	public static final int NEWLINE_LOOKAHEAD = 4096;

	private static final int DEFAULT_SPACES = 4;
	private static final int TAB_COLUMNS = 4;
	private static final int SAMPLE_LINES = 200;
	private static final int MAX_SCANNED_LINES = 2000;
	private static final int[] SPACE_WIDTH_CANDIDATES = {4, 2, 3};
	private static final double SPACE_WIDTH_MATCH_RATIO = 0.75;

	/**
	 * @param count
	 * 		Number of spaces per level.
	 *
	 * @return Style indenting with the given number of spaces.
	 */
	@Nonnull
	public static IndentationStyle spaces(int count) {
		return new IndentationStyle(" ".repeat(count));
	}

	/**
	 * Detects the indentation style of a text document.
	 * Leading whitespace of lines around {@code center} are sampled,
	 * and the most common style is returned.
	 *
	 * @param center
	 * 		Line index to start scanning from.
	 * @param lineCount
	 * 		Total number of lines in the document.
	 * @param lines
	 * 		Mapping of a line index to the text of the line, without its line break.
	 *
	 * @return Detected indentation style.
	 */
	@Nonnull
	public static IndentationStyle detect(int center, int lineCount, @Nonnull IntFunction<? extends String> lines) {
		int tabLines = 0;
		int[] spaceCounts = new int[SAMPLE_LINES];
		int spaceLines = 0;
		int sampled = 0;

		// Visit center, center - 1, center + 1, center - 2, ...
		for (int distance = 0; distance < MAX_SCANNED_LINES && sampled < SAMPLE_LINES; distance++) {
			for (int sign = distance == 0 ? 1 : -1; sign <= 1 && sampled < SAMPLE_LINES; sign += 2) {
				int index = center + (sign * distance);
				if (index < 0 || index >= lineCount)
					continue;
				String line = lines.apply(index);
				if (line.isEmpty())
					continue;
				if (line.charAt(0) == '\t') {
					tabLines++;
					sampled++;
				} else if (line.charAt(0) == ' ') {
					int spaces = 0;
					while (spaces < line.length() && line.charAt(spaces) == ' ')
						spaces++;

					// Skip blank lines and lone-space comment continuations.
					if (spaces < 2 || spaces == line.length())
						continue;
					spaceCounts[spaceLines++] = spaces;
					sampled++;
				}
			}
		}

		if (spaceLines <= tabLines)
			return TABS;

		// Pick the first width that most of the space-indented lines are a multiple of.
		for (int width : SPACE_WIDTH_CANDIDATES) {
			int matching = 0;
			for (int i = 0; i < spaceLines; i++)
				if (spaceCounts[i] % width == 0)
					matching++;
			if (matching >= spaceLines * SPACE_WIDTH_MATCH_RATIO)
				return spaces(width);
		}
		return spaces(DEFAULT_SPACES);
	}

	/**
	 * @return {@code true} when a level is a tab character.
	 */
	public boolean usesTabs() {
		return unit.charAt(0) == '\t';
	}

	/**
	 * @return Visual width of a level, in columns.
	 */
	public int columns() {
		return usesTabs() ? TAB_COLUMNS : unit.length();
	}

	/**
	 * @param lineBeforeCaret
	 * 		Text of the caret's line up to the caret.
	 *
	 * @return Text to insert for a {@link KeyCode#TAB} press without a selection.
	 * A tab character, or the spaces up to the next tab stop.
	 */
	@Nonnull
	public String tabInsertion(@Nonnull String lineBeforeCaret) {
		if (usesTabs())
			return unit;
		int column = columnOf(lineBeforeCaret, lineBeforeCaret.length());
		int width = columns();
		return " ".repeat(width - (column % width));
	}

	/**
	 * Computes the edit for an Enter press.
	 *
	 * @param lineBeforeCaret
	 * 		Text of the caret's line up to the caret.
	 * @param textAfterCaret
	 * 		Up to {@link #NEWLINE_LOOKAHEAD} characters following the caret.
	 *
	 * @return Edit to apply at the caret.
	 */
	@Nonnull
	public NewlineEdit newline(@Nonnull String lineBeforeCaret, @Nonnull String textAfterCaret) {
		String base = leadingWhitespace(lineBeforeCaret);

		// Find the last non-blank character before the caret.
		int last = lineBeforeCaret.length() - 1;
		while (last >= 0 && isBlank(lineBeforeCaret.charAt(last)))
			last--;
		char opener = last >= 0 ? lineBeforeCaret.charAt(last) : '\0';
		if (opener != '{' && opener != '[')
			return new NewlineEdit(0, "\n" + base, 1 + base.length());
		char closer = opener == '{' ? '}' : ']';
		String inner = base + unit;

		// Skip blanks following the caret.
		int blanks = 0;
		while (blanks < textAfterCaret.length() && isBlank(textAfterCaret.charAt(blanks)))
			blanks++;
		boolean lineRestBlank = blanks == textAfterCaret.length() || isLineBreak(textAfterCaret.charAt(blanks));

		// Split an existing pair onto three lines.
		if (blanks < textAfterCaret.length() && textAfterCaret.charAt(blanks) == closer)
			return new NewlineEdit(blanks, "\n" + inner + "\n" + base, 1 + inner.length());

		// Complete the pair if it has no closer yet.
		if (lineRestBlank && !hasCloser(textAfterCaret, opener, closer, columnOf(base, base.length())))
			return new NewlineEdit(0, "\n" + inner + "\n" + base + closer, 1 + inner.length());
		return new NewlineEdit(0, "\n" + inner, 1 + inner.length());
	}

	/**
	 * Computes the edit for {@link KeyCode#TAB} on a selection,
	 * adding one level to each non-blank covered line.
	 *
	 * @param lines
	 * 		Mapping of a line index to the text of the line, without its line break.
	 * @param startLine
	 * 		Line of the selection start.
	 * @param startColumn
	 * 		Column of the selection start.
	 * @param endLine
	 * 		Line of the selection end.
	 * @param endColumn
	 * 		Column of the selection end.
	 *
	 * @return Edit of the covered lines.
	 *
	 * @see #unindentBlock(IntFunction, int, int, int, int)
	 */
	@Nonnull
	public BlockEdit indentBlock(@Nonnull IntFunction<? extends String> lines,
	                             int startLine, int startColumn, int endLine, int endColumn) {
		return block(true, lines, startLine, startColumn, endLine, endColumn);
	}

	/**
	 * Computes the edit for {@link KeyCode#SHIFT}+{@link KeyCode#TAB} on a selection,
	 * removing one level from each covered line.
	 * A level is a tab, or up to {@link #columns()} spaces.
	 *
	 * @param lines
	 * 		Mapping of a line index to the text of the line, without its line break.
	 * @param startLine
	 * 		Line of the selection start.
	 * @param startColumn
	 * 		Column of the selection start.
	 * @param endLine
	 * 		Line of the selection end.
	 * @param endColumn
	 * 		Column of the selection end.
	 *
	 * @return Edit of the covered lines.
	 *
	 * @see #indentBlock(IntFunction, int, int, int, int)
	 */
	@Nonnull
	public BlockEdit unindentBlock(@Nonnull IntFunction<? extends String> lines,
	                               int startLine, int startColumn, int endLine, int endColumn) {
		return block(false, lines, startLine, startColumn, endLine, endColumn);
	}

	@Nonnull
	private BlockEdit block(boolean indent, @Nonnull IntFunction<? extends String> lines,
	                        int startLine, int startColumn, int endLine, int endColumn) {
		// A selection ending at the very start of a line does not cover that line.
		int lastLine = endLine > startLine && endColumn == 0 ? endLine - 1 : endLine;

		StringBuilder replacement = new StringBuilder();
		boolean changed = false;
		int startShift = 0;
		int endShift = 0;
		for (int line = startLine; line <= lastLine; line++) {
			String text = lines.apply(line);
			int shift = 0;
			if (indent) {
				// Blank lines would only gain trailing whitespace.
				if (!text.isBlank()) {
					shift = unit.length();
					text = unit + text;
				}
			} else {
				shift = -removableWhitespace(text);
				text = text.substring(-shift);
			}
			if (line > startLine)
				replacement.append('\n');
			replacement.append(text);
			changed |= shift != 0;
			if (line == startLine) startShift = shift;
			if (line == endLine) endShift = shift;
		}

		return new BlockEdit(startLine, lastLine, replacement.toString(), changed,
				Math.max(0, startColumn + startShift), Math.max(0, endColumn + endShift));
	}

	private int removableWhitespace(@Nonnull String text) {
		if (!text.isEmpty() && text.charAt(0) == '\t')
			return 1;

		int spaces = 0;
		int limit = Math.min(text.length(), columns());
		while (spaces < limit && text.charAt(spaces) == ' ')
			spaces++;

		return spaces;
	}

	private boolean hasCloser(@Nonnull String text, char opener, char closer, int baseColumns) {
		int depth = 0;
		for (int i = 0; i < text.length(); i++) {
			char c = text.charAt(i);
			if (c == opener) {
				depth++;
			} else if (c == closer) {
				if (depth > 0) {
					depth--;
					continue;
				}

				// Find the indentation of the line the closer is on, if it is the first thing on the line.
				int start = i;
				while (start > 0 && isBlank(text.charAt(start - 1)))
					start--;
				boolean startsLine = start > 0 && isLineBreak(text.charAt(start - 1));
				return !startsLine || columnOf((String) text.subSequence(start, i), i - start) >= baseColumns;
			}
		}
		return false;
	}

	private int columnOf(@Nonnull String text, int length) {
		int column = 0;
		int width = columns();
		for (int i = 0; i < length; i++)
			column = text.charAt(i) == '\t' ? column + width - (column % width) : column + 1;
		return column;
	}

	@Nonnull
	private static String leadingWhitespace(@Nonnull String text) {
		int end = 0;
		while (end < text.length() && isBlank(text.charAt(end)))
			end++;
		return text.subSequence(0, end).toString();
	}

	private static boolean isBlank(char c) {
		return c == ' ' || c == '\t';
	}

	private static boolean isLineBreak(char c) {
		return c == '\n' || c == '\r';
	}

	/**
	 * Replacement for an {@link KeyCode#ENTER} press.
	 *
	 * @param deleteAfter
	 * 		Number of characters after the caret to delete.
	 * @param text
	 * 		Text to insert at the caret.
	 * @param caretOffset
	 * 		Offset of the caret within the inserted text, after the edit.
	 */
	public record NewlineEdit(int deleteAfter, @Nonnull String text, int caretOffset) {}

	/**
	 * Replacement for {@link KeyCode#TAB} / {@link KeyCode#SHIFT}+{@link KeyCode#TAB} on whole lines.
	 *
	 * @param firstLine
	 * 		First covered line.
	 * @param lastLine
	 * 		Last covered line, inclusive.
	 * @param replacement
	 * 		New text of the covered lines, joined by {@code \n}.
	 * @param changed
	 * 		Flag indicating the replacement differs from the original text.
	 * @param startColumn
	 * 		Column of the selection start after the edit.
	 * @param endColumn
	 * 		Column of the selection end after the edit.
	 */
	public record BlockEdit(int firstLine, int lastLine, @Nonnull String replacement, boolean changed,
	                        int startColumn, int endColumn) {}
}