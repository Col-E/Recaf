package software.coley.recaf.ui.control.richtext.syntax;

import jakarta.annotation.Nonnull;
import org.fxmisc.richtext.model.StyleSpan;
import org.fxmisc.richtext.model.StyleSpans;
import org.slf4j.Logger;
import software.coley.recaf.analytics.logging.Logging;

import java.util.Collection;
import java.util.Collections;

/**
 * Common base for syntax highlighter implementations.
 *
 * @author Matt Coley
 */
public abstract class AbstractSyntaxHighlighter implements SyntaxHighlighter {
	private static final Logger logger = Logging.get(AbstractSyntaxHighlighter.class);
	public static final int DEFAULT_MAX_SPANS = 400_000;
	public static final int DEFAULT_MAX_SPANS_PER_LINE = 25_000;
	public static final int DEFAULT_MAX_CHARS = 4 * 1024 * 1024;
	public static final int DEFAULT_MAX_LINE_LENGTH = 100_000;
	public static final long DEFAULT_MAX_SCAN_LENGTH = 16 * 1024 * 1024;
	private final int maxSpans;
	private final int maxSpansPerLine;
	private final int maxChars;
	private final int maxLineLength;
	private final long maxScanLength;

	/**
	 * New base highlighter with default limits.
	 */
	protected AbstractSyntaxHighlighter() {
		this(DEFAULT_MAX_SPANS, DEFAULT_MAX_SPANS_PER_LINE);
	}

	/**
	 * New base highlighter with the given span limits and default limits for the rest.
	 *
	 * @param maxSpans
	 * 		Max span count to allow in output.
	 * @param maxSpansPerLine
	 * 		Max span count per line to allow in output.
	 */
	protected AbstractSyntaxHighlighter(int maxSpans, int maxSpansPerLine) {
		this(maxSpans, maxSpansPerLine, DEFAULT_MAX_CHARS, DEFAULT_MAX_LINE_LENGTH, DEFAULT_MAX_SCAN_LENGTH);
	}

	/**
	 * New base highlighter with the given limits.
	 *
	 * @param maxSpans
	 * 		Max span count to allow in output.
	 * @param maxSpansPerLine
	 * 		Max span count per line to allow in output.
	 * @param maxChars
	 * 		Max characters in a requested range.
	 * @param maxLineLength
	 * 		Max characters in a line of a requested range.
	 * @param maxScanLength
	 * 		Max estimated scan work, see {@link #estimateScanLength(String, int, int)}.
	 */
	protected AbstractSyntaxHighlighter(int maxSpans, int maxSpansPerLine, int maxChars, int maxLineLength, long maxScanLength) {
		this.maxSpans = maxSpans;
		this.maxSpansPerLine = maxSpansPerLine;
		this.maxChars = maxChars;
		this.maxLineLength = maxLineLength;
		this.maxScanLength = maxScanLength;
	}

	@Nonnull
	@Override
	public final StyleSpans<Collection<String>> createStyleSpans(@Nonnull String text, int start, int end) {
		int length = end - start;
		if (length > maxChars) {
			logger.warn("Skipping syntax computation, range of {} chars, max is {}", length, maxChars);
			return unstyled(length);
		}

		int longestLine = longestLine(text, start, end);
		if (longestLine > maxLineLength) {
			logger.warn("Skipping syntax computation, line of {} chars, max line length is {}", longestLine, maxLineLength);
			return unstyled(length);
		}

		long scanLength = estimateScanLength(text, start, end);
		if (scanLength > maxScanLength) {
			logger.warn("Skipping syntax computation, estimated scan of {} chars, max is {}", scanLength, maxScanLength);
			return unstyled(length);
		}

		// Prevent bogus inputs from hanging the application by emitting stupidly complex span collections.
		// This counts the number of global spans across all lines.
		StyleSpans<Collection<String>> spans = createStyleSpansImpl(text, start, end);
		int spanCount = spans.getSpanCount();
		if (spanCount > maxSpans) {
			logger.warn("Skipping syntax computation, input of {} spans, max is {}", spanCount, maxSpans);
			return unstyled(length);
		}

		// The more problematic "lag" comes when a single line holds many spans.
		// This is because if 100_000 spans are separated across 100_000 lines, rendering 1 span per line is trivial
		// when considering the lines are virtualized vertically. However, because text is not horizontally virtualized
		// 100_000 spans on one line would cause problems.
		int spansOnLine = maxSpansOnOneLine(spans, text, start, end);
		if (spansOnLine > maxSpansPerLine) {
			logger.warn("Skipping syntax computation, input of {} spans on one line, max-per-line is {}", spansOnLine, maxSpansPerLine);
			return unstyled(length);
		}

		return spans;
	}

	@Nonnull
	protected abstract StyleSpans<Collection<String>> createStyleSpansImpl(@Nonnull String text, int start, int end);

	protected abstract long estimateScanLength(@Nonnull String text, int start, int end);

	private int maxSpansOnOneLine(@Nonnull StyleSpans<Collection<String>> spans, @Nonnull String text, int start, int end) {
		int max = 0;
		int spansOnLine = 0;
		int lineEnd = lineEndAfter(text, start, end);
		int position = start;
		for (StyleSpan<Collection<String>> span : spans) {
			int spanEnd = position + span.getLength();
			spansOnLine++;
			max = Math.max(max, spansOnLine);

			// If the span ends after the current line, we need to move to the next line and reset the span count.
			while (spanEnd > lineEnd + 1) {
				lineEnd = lineEndAfter(text, lineEnd + 1, end);
				spansOnLine = 1;
			}
			position = spanEnd;
		}
		return max;
	}

	private static int lineEndAfter(@Nonnull String text, int from, int end) {
		int lineBreak = text.indexOf('\n', from);
		return lineBreak < 0 || lineBreak >= end ? end : lineBreak;
	}

	private static int longestLine(@Nonnull String text, int start, int end) {
		int longest = 0;
		int lineStart = start;
		while (true) {
			int lineEnd = lineEndAfter(text, lineStart, end);
			longest = Math.max(longest, lineEnd - lineStart);
			if (lineEnd >= end)
				return longest;
			lineStart = lineEnd + 1;
		}
	}

	@Nonnull
	private static StyleSpans<Collection<String>> unstyled(int length) {
		return StyleSpans.singleton(Collections.emptyList(), length);
	}
}
