package software.coley.recaf.ui.control.richtext.bracket;

import jakarta.annotation.Nonnull;
import jakarta.annotation.Nullable;
import javafx.application.Platform;
import org.fxmisc.richtext.CodeArea;
import org.fxmisc.richtext.model.Paragraph;
import org.fxmisc.richtext.model.PlainTextChange;
import org.fxmisc.richtext.model.StyleSpan;
import org.fxmisc.richtext.model.StyleSpans;
import org.fxmisc.richtext.model.TwoDimensional;
import org.reactfx.Change;
import org.reactfx.EventStream;
import org.reactfx.Subscription;
import software.coley.recaf.ui.control.richtext.Editor;
import software.coley.recaf.ui.control.richtext.EditorComponent;
import software.coley.recaf.util.IntRange;

import java.time.Duration;
import java.util.Collection;
import java.util.function.Consumer;

/**
 * Bracket tracking component for {@link Editor}.
 * Records matching bracket pairs the user is interacting with.
 *
 * @author Matt Coley
 * @see BracketMatchGraphicFactory Adds a line indicator to an {@link Editor} for lines covering the {@link #getRange() range}.
 * @see Editor#setSelectedBracketTracking(SelectedBracketTracking) Call to install into an {@link Editor}.
 */
public class SelectedBracketTracking implements EditorComponent, Consumer<Change<Integer>> {
	public static final int MAX_SCAN_DISTANCE = 50_000;
	private static final int MAX_PARAGRAPH_TEXT = 4_096;
	private EventStream<Change<Integer>> lastEventStream;
	private Subscription textChangeSubscription;
	private CodeArea codeArea;
	private Editor editor;
	private IntRange range;
	private int startParagraph = -1;
	private int endParagraph = -1;

	@Override
	public void install(@Nonnull Editor editor) {
		this.editor = editor;
		codeArea = editor.getCodeArea();

		// Register event observer with short delay so rapid event fires only
		// consume the most recent event instance.
		lastEventStream = editor.getCaretPosEventStream()
				.successionEnds(Duration.ofMillis(Editor.SHORT_DELAY_MS));
		lastEventStream.addObserver(this);

		// Keep the range consistent with edits, without waiting for the delayed caret event.
		textChangeSubscription = editor.getTextChangeEventStream().subscribe(this::onTextChange);
	}

	@Override
	public void uninstall(@Nonnull Editor editor) {
		if (codeArea != null) {
			lastEventStream.removeObserver(this);
			lastEventStream = null;
			textChangeSubscription.unsubscribe();
			textChangeSubscription = null;
			codeArea = null;
			range = null;
			startParagraph = -1;
			endParagraph = -1;
		}
	}

	@Override
	public void accept(Change<Integer> change) {
		setRange(scanAround(change.getNewValue()), false);
	}

	/**
	 * Updates the range to remain valid after the given edit, or removes it if the edit touches either bracket.
	 *
	 * @param change
	 * 		Text change that was just applied.
	 */
	private void onTextChange(@Nonnull PlainTextChange change) {
		IntRange current = range;
		if (current == null) return;

		int changeStart = change.getPosition();
		int changeEnd = change.getRemovalEnd();
		int delta = change.getNetLength();
		IntRange mapped;
		if (changeEnd <= current.start()) {
			// Edit is before the pair, which shifts both brackets.
			mapped = new IntRange(current.start() + delta, current.end() + delta);
		} else if (changeStart > current.end()) {
			// Edit is after the pair.
			return;
		} else if (changeStart > current.start() && changeEnd <= current.end()) {
			// Edit is between the brackets, which only shifts the closing one.
			mapped = new IntRange(current.start(), current.end() + delta);
		} else {
			// Edit touches a bracket, the pair is no longer known to be valid.
			mapped = null;
		}

		// The graphics cannot be recreated while the document is mid-update, so wait for the change to settle.
		setRange(mapped, true);
	}

	/**
	 * @return Current range of bracket pair. {@code null} when no pair is selected currently.
	 */
	@Nullable
	public IntRange getRange() {
		return range;
	}

	/**
	 * Assigns the current selected bracket pair range.
	 * <p>
	 * When the lines covered by the range differ from the last range, the linked editor will redraw
	 * the paragraph graphics for the lines covered by the old and new ranges.
	 *
	 * @param newRange
	 * 		New range to assign. {@code null} to remove selected bracket pair range.
	 * @param deferRedraw
	 * 		Flag to redraw later instead of immediately.
	 */
	private void setRange(@Nullable IntRange newRange, boolean deferRedraw) {
		int lastStartParagraph = startParagraph;
		int lastEndParagraph = endParagraph;
		range = newRange;
		if (newRange == null) {
			startParagraph = -1;
			endParagraph = -1;
		} else {
			// Map to the paragraphs of the bracket characters, which are resolved once here
			// so graphic creation only has to compare indices.
			startParagraph = codeArea.offsetToPosition(newRange.start(), TwoDimensional.Bias.Forward).getMajor();
			endParagraph = codeArea.offsetToPosition(newRange.end(), TwoDimensional.Bias.Forward).getMajor();
		}

		// Lines that keep their place in the range look the same.
		if (lastStartParagraph == startParagraph && lastEndParagraph == endParagraph)
			return;

		int newStartParagraph = startParagraph;
		int newEndParagraph = endParagraph;
		Runnable redraw = () -> redraw(lastStartParagraph, lastEndParagraph, newStartParagraph, newEndParagraph);
		if (deferRedraw) Platform.runLater(redraw);
		else redraw.run();
	}

	/**
	 * Redraws the graphics of the lines covered by two inclusive paragraph ranges.
	 * A range starting at {@code -1} is empty.
	 * @param start1
	 * 		Start of the first range, inclusive.
	 * @param end1
	 * 		End of the first range, inclusive.
	 * @param start2
	 * 		Start of the second range, inclusive.
	 * @param end2
	 * 		End of the second range, inclusive.
	 */
	private void redraw(int start1, int end1, int start2, int end2) {
		if (codeArea == null) return;

		boolean has1 = start1 >= 0;
		boolean has2 = start2 >= 0;
		if (has1 && has2 && start2 <= end1 + 1 && start1 <= end2 + 1) {
			// Overlapping ranges, redraw as one.
			editor.redrawParagraphGraphics(Math.min(start1, start2), Math.max(end1, end2));
		} else {
			if (has1) editor.redrawParagraphGraphics(start1, end1);
			if (has2) editor.redrawParagraphGraphics(start2, end2);
		}
	}

	/**
	 * @param line
	 * 		Line number.
	 *
	 * @return {@code true} when the line belongs to the {@link #getRange() selected bracket pair range}.
	 */
	public boolean isSelectedLine(int line) {
		return isSelectedParagraph(line - 1);
	}

	/**
	 * @param paragraph
	 * 		Paragraph index, which is {@code line - 1}.
	 *
	 * @return {@code true} when the line belongs to the {@link #getRange() selected bracket pair range}.
	 */
	public boolean isSelectedParagraph(int paragraph) {
		return paragraph >= startParagraph && paragraph <= endParagraph;
	}

	/**
	 * @param pos
	 * 		Caret position.
	 *
	 * @return Range of the bracket pair adjacent to the caret, or {@code null} if there is none.
	 */
	protected IntRange scanAround(int pos) {
		int len = codeArea.getLength();

		// Check if character adjacent to the caret position is an open or closing bracket.
		IntRange found = null;
		if (pos > 0 && pos <= len)
			found = scanAt(pos - 1);
		if (found == null && pos >= 0 && pos < len)
			found = scanAt(pos);
		return found;
	}

	/**
	 * @param pos
	 * 		Caret position.
	 *
	 * @return Range of the bracket pair at the given position, or {@code null} if there is none.
	 */
	@Nullable
	private IntRange scanAt(int pos) {
		TwoDimensional.Position position = codeArea.offsetToPosition(pos, TwoDimensional.Bias.Forward);
		int paragraphIndex = position.getMajor();
		int column = position.getMinor();
		Paragraph<Collection<String>, String, Collection<String>> paragraph = codeArea.getParagraph(paragraphIndex);

		// Only characters in the paragraph can be brackets, not its line terminator.
		if (column >= paragraph.length())
			return null;

		char c = paragraph.charAt(column);
		char openChar;
		char closeChar;
		boolean forward;
		switch (c) {
			case '{', '}' -> {
				openChar = '{';
				closeChar = '}';
				forward = c == '{';
			}
			case '[', ']' -> {
				openChar = '[';
				closeChar = ']';
				forward = c == '[';
			}
			case '(', ')' -> {
				openChar = '(';
				closeChar = ')';
				forward = c == '(';
			}
			default -> {
				// Not a supported bracket pair
				return null;
			}
		}

		// A bracket in a string or comment is not part of the code structure.
		if (isIgnoredStyle(paragraph.getStyleOfChar(column)))
			return null;

		return forward ?
				scanForwards(pos, paragraphIndex, column, openChar, closeChar) :
				scanBackwards(pos, paragraphIndex, column, openChar, closeChar);
	}

	/**
	 * Scans forwards for the matching bracket.
	 *
	 * @param origin
	 * 		Offset of the opening bracket.
	 * @param originParagraph
	 * 		Paragraph index of the opening bracket.
	 * @param originColumn
	 * 		Column index of the opening bracket.
	 * @param openChar
	 * 		The opening bracket character.
	 * @param closeChar
	 * 		The closing bracket character.
	 *
	 * @return Range of the bracket pair, or {@code null} if no match was found.
	 */
	@Nullable
	private IntRange scanForwards(int origin, int originParagraph, int originColumn, char openChar, char closeChar) {
		// Last offset that can be the match.
		long limit = (long) origin + MAX_SCAN_DISTANCE;
		int paragraphCount = codeArea.getParagraphs().size();
		int paragraphStart = origin - originColumn;
		int balance = 1;
		for (int p = originParagraph; p < paragraphCount && paragraphStart <= limit; p++) {
			Paragraph<Collection<String>, String, Collection<String>> paragraph = codeArea.getParagraph(p);
			int from = p == originParagraph ? originColumn + 1 : 0;
			int to = (int) Math.min(paragraph.length(), limit - paragraphStart + 1);
			if (from < to) {
				Window window = window(paragraph, from, to);
				int base = paragraphStart + from;
				int spanStart = 0;
				for (StyleSpan<Collection<String>> span : window.spans) {
					int spanEnd = spanStart + span.getLength();
					if (!isIgnoredStyle(span.getStyle())) {
						for (int i = spanStart; i < spanEnd; i++) {
							char c = window.charAt(i);
							if (c == openChar)
								balance++;
							else if (c == closeChar && --balance == 0)
								return new IntRange(origin, base + i);
						}
					}
					spanStart = spanEnd;
				}
			}
			paragraphStart += paragraph.length() + 1;
		}
		return null;
	}

	/**
	 * Scans backwards for the matching bracket.
	 *
	 * @param origin
	 * 		Offset of the closing bracket.
	 * @param originParagraph
	 * 		Paragraph index of the closing bracket.
	 * @param originColumn
	 * 		Column index of the closing bracket.
	 * @param openChar
	 * 		The opening bracket character.
	 * @param closeChar
	 * 		The closing bracket character.
	 *
	 * @return Range of the bracket pair, or {@code null} if no match was found.
	 */
	@Nullable
	private IntRange scanBackwards(int origin, int originParagraph, int originColumn, char openChar, char closeChar) {
		// First offset that can be the match.
		int limit = Math.max(0, origin - MAX_SCAN_DISTANCE);
		int paragraphStart = origin - originColumn;
		for (int p = originParagraph, balance = 1; p >= 0; p--) {
			Paragraph<Collection<String>, String, Collection<String>> paragraph = codeArea.getParagraph(p);
			int from = Math.max(0, limit - paragraphStart);
			int to = p == originParagraph ? originColumn : paragraph.length();
			if (from < to) {
				Window window = window(paragraph, from, to);
				int base = paragraphStart + from;
				int spanEnd = to - from;
				for (int s = window.spans.getSpanCount() - 1; s >= 0; s--) {
					StyleSpan<Collection<String>> span = window.spans.getStyleSpan(s);
					int spanStart = spanEnd - span.getLength();
					if (!isIgnoredStyle(span.getStyle())) {
						for (int i = spanEnd - 1; i >= spanStart; i--) {
							char c = window.charAt(i);
							if (c == closeChar)
								balance++;
							else if (c == openChar && --balance == 0)
								return new IntRange(base + i, origin);
						}
					}
					spanEnd = spanStart;
				}
			}

			// Stop once the paragraph is before the scan limit.
			if (p == 0 || paragraphStart <= limit) break;
			paragraphStart -= codeArea.getParagraph(p - 1).length() + 1;
		}
		return null;
	}

	/**
	 * @param paragraph
	 * 		Paragraph to read.
	 * @param from
	 * 		Start column of the range that will be scanned, inclusive.
	 * @param to
	 * 		End column of the range that will be scanned, exclusive.
	 *
	 * @return Window over the given range of the paragraph.
	 */
	@Nonnull
	private static Window window(@Nonnull Paragraph<Collection<String>, String, Collection<String>> paragraph,
	                             int from, int to) {
		// Paragraphs rebuild text from spans on demand, which is slow for large paragraphs.
		// So, only read the text if the paragraph is small enough.
		String text = paragraph.length() <= MAX_PARAGRAPH_TEXT ? paragraph.getText() : null;
		return new Window(paragraph, text, paragraph.getStyleSpans(from, to), from);
	}

	/**
	 * Characters and styles of part of a paragraph.
	 *
	 * @param paragraph
	 * 		Paragraph to read.
	 * @param text
	 * 		Text of the paragraph, or {@code null} to read from the paragraph.
	 * @param spans
	 * 		Styles of the part of the paragraph, starting at {@code from}.
	 * @param from
	 * 		Paragraph column of the start of the part.
	 */
	private record Window(@Nonnull Paragraph<Collection<String>, String, Collection<String>> paragraph,
	                      @Nullable String text, @Nonnull StyleSpans<Collection<String>> spans, int from) {
		/**
		 * @param index
		 * 		Index relative to the start of the part.
		 *
		 * @return Character at the index.
		 */
		private char charAt(int index) {
			int column = from + index;
			return text != null ? text.charAt(column) : paragraph.charAt(column);
		}
	}

	/**
	 * Brackets in strings, comments and character literals <i>(styled as {@code constant})</i> are not code structure.
	 *
	 * @param classes
	 * 		Style classes of some text.
	 *
	 * @return {@code true} when the style classes are those of a string or comment.
	 */
	private static boolean isIgnoredStyle(@Nonnull Collection<String> classes) {
		// We don't have a great way to model 'hey, we want to ignore this span for XYZ contexts'
		// but the language regex rule files generally share the same class names for these, so this works for now.
		for (String styleClass : classes)
			if (styleClass.equals("string") || styleClass.equals("constant") || styleClass.startsWith("comment"))
				return true;
		return false;
	}
}
