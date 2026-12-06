package software.coley.recaf.ui.control.richtext.syntax;

import jakarta.annotation.Nonnull;
import jakarta.annotation.Nullable;
import org.fxmisc.richtext.model.PlainTextChange;
import org.fxmisc.richtext.model.StyleSpans;
import software.coley.recaf.util.IntRange;

import java.util.Collection;

import static java.lang.Math.max;
import static java.lang.Math.min;

/**
 * Various syntax utils, mostly for range computations.
 *
 * @author Matt Coley
 */
public class SyntaxUtil {
	// Initial distance either side of a change that is searched for flattened span boundaries.
	// Doubled until the search succeeds.
	private static final int INITIAL_RADIUS = 256;

	/**
	 * Finds the range to re-highlight for a change, widened to top-level flattened span and line boundaries.
	 *
	 * @param text
	 * 		Full document text, after the change.
	 * @param spanSource
	 * 		Style spans of the document, after the change.
	 * @param syntaxHighlighter
	 * 		Existing highlighter to use for {@link SyntaxHighlighter#expandRange(String, int, int)}.
	 * 		May be {@code null} to skip this process.
	 * @param changeStart
	 * 		Start of the changed text in {@code text}. See {@link #changeRange(PlainTextChange)}.
	 * @param changeEnd
	 * 		End of the changed text in {@code text}, exclusive.
	 *
	 * @return Range to restyle in order to fit the changed text.
	 */
	@Nonnull
	public static IntRange getRangeForRestyle(@Nonnull String text,
	                                          @Nonnull StyleSpanSource spanSource,
	                                          @Nullable SyntaxHighlighter syntaxHighlighter,
	                                          int changeStart, int changeEnd) {
		int length = text.length();
		if (length == 0) return IntRange.EMPTY;

		// Expand the range to the boundaries of top-level flattened style-spans.
		//
		// If you change a character in the middle of a multi-line comment, this will make the
		// bounds fit from '/*' to '*/'. This way when we pass the range to the styler it operates on a range
		// that previously matched a top-level rule. In most cases it will make the same match again.
		int lastIndex = length - 1;
		int styleStart = flattenedSpanAt(spanSource, length, min(lastIndex, max(0, changeStart - 1))).start();
		int styleEnd = flattenedSpanAt(spanSource, length, min(lastIndex, max(0, changeEnd - 1))).end();
		IntRange range = fitToLines(text, styleStart, styleEnd);

		// Allow the syntax highlighter implementation to reshape the range.
		//
		// Building on the example from before with multi-line comments, lets say you delete the last '/' that
		// closes a multi-line comment. The existing range up until here will cut off at the end of the prior range
		// of the multi-line comment. But now that the comment is open, it will continue until the next '*/'.
		//
		// Because of this, we let the syntax highlighter implementations expand the range if they have constructs
		// like multi-line comments.
		if (syntaxHighlighter != null) {
			IntRange expandedRange = syntaxHighlighter.expandRange(text, range.start(), range.end());
			range = fitToLines(text, min(range.start(), expandedRange.start()), max(range.end(), expandedRange.end()));
		}

		return range;
	}

	/**
	 * @param change
	 * 		The change made in the editor's text.
	 *
	 * @return Range of the changed text.
	 */
	@Nonnull
	public static IntRange changeRange(@Nonnull PlainTextChange change) {
		int changeStart = change.getPosition();
		if (!change.getInserted().isBlank())
			return new IntRange(changeStart, change.getInsertionEnd());
		if (!change.getRemoved().isBlank())
			return new IntRange(changeStart, change.getRemovalEnd());
		return new IntRange(changeStart, changeStart + Math.abs(change.getNetLength()));
	}

	/**
	 * @param text
	 * 		Full document text.
	 * @param start
	 * 		Start of the range.
	 * @param end
	 * 		End of the range, exclusive.
	 *
	 * @return Range covering the same lines.
	 */
	@Nonnull
	private static IntRange fitToLines(@Nonnull String text, int start, int end) {
		int lineStart = text.lastIndexOf('\n', start - 1) + 1;
		int newline = text.indexOf('\n', end - 1);
		int lineEnd = newline < 0 ? text.length() : newline;
		return new IntRange(min(start, lineStart), max(end, lineEnd));
	}

	/**
	 * Finds the top-level flattened span containing a position.
	 *
	 * @param spanSource
	 * 		Source of style spans.
	 * @param length
	 * 		Length of the full document.
	 * @param position
	 * 		Position within the flattened span.
	 *
	 * @return Bounds of the flattened span containing the position.
	 */
	@Nonnull
	private static IntRange flattenedSpanAt(@Nonnull StyleSpanSource spanSource, int length, int position) {
		for (int radius = INITIAL_RADIUS; ; radius *= 2) {
			int from = max(0, position - radius);
			int to = min(length, position + radius);
			StyleSpans<Collection<String>> styleSpans = spanSource.getStyleSpans(from, to);
			IntRange flattened = flattenedSpanInWindow(styleSpans, from, to, length, position);
			if (flattened != null) return flattened;
		}
	}

	/**
	 * @param spans
	 * 		Style spans of the window {@code [from, to)}.
	 * @param from
	 * 		Start of the window.
	 * @param to
	 * 		End of the window, exclusive.
	 * @param length
	 * 		Length of the full document.
	 * @param position
	 * 		Position within the window.
	 *
	 * @return Bounds of the flattened span containing the position,
	 * or {@code null} when the window does not hold the whole flattened span.
	 */
	@Nullable
	private static IntRange flattenedSpanInWindow(@Nonnull StyleSpans<Collection<String>> spans,
	                                              int from, int to, int length, int position) {
		// Populate the start offsets of each span in the window.
		int count = spans.getSpanCount();
		int[] starts = new int[count];
		int offset = from;
		for (int i = 0; i < count; i++) {
			starts[i] = offset;
			offset += spans.getStyleSpan(i).getLength();
		}

		// Find the last span that starts at or before the position.
		int index = count - 1;
		while (starts[index] > position) index--;

		// Walk backwards from the position to find the first span that is not absorbed by the flattened span.
		// The flattened span starts at the first absorbed span, or the start of the text if the window reaches it.
		int boundary = -1;
		for (int i = index; i >= 0; i--) {
			boolean knownStart = from == 0 || starts[i] > from;
			if (knownStart && spans.getStyleSpan(i).getStyle().isEmpty()) {
				boundary = i;
				break;
			}
		}
		if (boundary < 0) {
			// The start of the text is also a boundary, but only if the window reaches it.
			if (from > 0) return null;
			boundary = 0;
		}

		// We walk forwards until we find a span that is not absorbed by the flattened span.
		Collection<String> flattenedStyle = spans.getStyleSpan(boundary).getStyle();
		int flattenedStart = starts[boundary];
		for (int i = boundary + 1; i < count; i++) {
			// Skip to the next span if this one is absorbed by the flattened span.
			Collection<String> style = spans.getStyleSpan(i).getStyle();
			if (!flattenedStyle.isEmpty() && style.containsAll(flattenedStyle))
				continue;

			// If this span isn't absorbed, end it here.
			if (starts[i] > position)
				return new IntRange(flattenedStart, starts[i]);

			flattenedStyle = style;
			flattenedStart = starts[i];
		}

		// We can only be sure of the end of the flattened span if the window reaches the end of the text.
		return to == length ? new IntRange(flattenedStart, length) : null;
	}

	/**
	 * Supplies style spans for a window of the document, so that range computation does not need all of them.
	 */
	@FunctionalInterface
	public interface StyleSpanSource {
		/**
		 * @param from
		 * 		Start offset of the window, inclusive.
		 * @param to
		 * 		End offset of the window, exclusive.
		 *
		 * @return Style spans covering the window, with a total length of {@code to - from}.
		 */
		@Nonnull
		StyleSpans<Collection<String>> getStyleSpans(int from, int to);
	}
}
