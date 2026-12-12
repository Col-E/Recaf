package software.coley.recaf.ui.control.richtext.syntax;

import org.fxmisc.richtext.model.PlainTextChange;
import org.fxmisc.richtext.model.StyleSpans;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import software.coley.recaf.util.IntRange;
import software.coley.recaf.util.StringUtil;

import java.time.Duration;
import java.util.Collection;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static software.coley.recaf.ui.control.richtext.syntax.RegexLanguages.getJavaLanguage;

/**
 * Tests for {@link RegexSyntaxHighlighter}.
 */
class RegexSyntaxHighlighterTest {
	private static final String JAVADOC_PATTERN = "/\\*\\*[\\w\\W]+\\*/";
	private static final RegexSyntaxHighlighter HIGHLIGHTER_JAVA = new RegexSyntaxHighlighter(getJavaLanguage());
	private static final String TEXT_JAVA = """
			{
			/**
			* one
			* @param foo
			*/
			void one(String foo);
			
			/**
			* two
			* @param bar
			*/
			void two(String bar);
			
			/**
			* three
			* @return it does not
			*/
			void three();
			}
			""";
	private static final StyleSpans<Collection<String>> styleSpans =
			HIGHLIGHTER_JAVA.createStyleSpans(TEXT_JAVA, 0, TEXT_JAVA.length());

	/**
	 * Change for inserting a space in a javadoc comment.
	 * Should only refresh the range of the javadoc comment, nothing before or after.
	 */
	@Nested
	class Simple_RangeForRestyle {
		@Test
		void testBlock1() {
			// Change for inserting a space
			int blockComment1 = TEXT_JAVA.indexOf("* one");
			int blockComment1Open = TEXT_JAVA.lastIndexOf("/**", blockComment1);
			int blockComment1Close = TEXT_JAVA.indexOf("*/", blockComment1) + 2;
			PlainTextChange change = new PlainTextChange(blockComment1 + 1, "", " ");
			String modifiedText = apply(change);

			// The restyled range should just be the block comment.
			// The change does not break the match, so we do not need to expand.
			IntRange restyledRange = restyleRange(modifiedText, styleSpans, change);
			String matchedText = restyledRange.sectionOfText(modifiedText);
			assertTrue(matchedText.matches(JAVADOC_PATTERN));
			assertEquals(blockComment1Open, restyledRange.start());
			assertEquals(blockComment1Close + change.getNetLength(), restyledRange.end());
		}

		@Test
		void testBlock2() {
			// Change for inserting a space
			int blockComment2 = TEXT_JAVA.indexOf("* two");
			int blockComment2Open = TEXT_JAVA.lastIndexOf("/**", blockComment2);
			int blockComment2Close = TEXT_JAVA.indexOf("*/", blockComment2) + 2;
			PlainTextChange change = new PlainTextChange(blockComment2 + 1, "", " ");
			String modifiedText = apply(change);

			// The restyled range should just be the block comment.
			// The change does not break the match, so we do not need to expand.
			IntRange restyledRange = restyleRange(modifiedText, styleSpans, change);
			String matchedText = restyledRange.sectionOfText(modifiedText);
			assertTrue(matchedText.matches(JAVADOC_PATTERN));
			assertEquals(blockComment2Open, restyledRange.start());
			assertEquals(blockComment2Close + change.getNetLength(), restyledRange.end());
		}

		@Test
		void testBlock3() {
			// Change for inserting a space
			int blockComment3 = TEXT_JAVA.indexOf("* three");
			int blockComment3Open = TEXT_JAVA.lastIndexOf("/**", blockComment3);
			int blockComment3Close = TEXT_JAVA.indexOf("*/", blockComment3) + 2;
			PlainTextChange change = new PlainTextChange(blockComment3 + 1, "", " ");
			String modifiedText = apply(change);

			// The restyled range should just be the block comment.
			// The change does not break the match, so we do not need to expand.
			IntRange restyledRange = restyleRange(modifiedText, styleSpans, change);
			String matchedText = restyledRange.sectionOfText(modifiedText);
			assertTrue(matchedText.matches(JAVADOC_PATTERN));
			assertEquals(blockComment3Open, restyledRange.start());
			assertEquals(blockComment3Close + change.getNetLength(), restyledRange.end());
		}
	}

	/**
	 * Change for removing '/' from block comments.
	 * Should refresh towards the open direction.
	 */
	@Nested
	class BreakOpenBlockComment_RangeForRestyle {
		@Test
		void testBlock1Start() {
			// Change for removing '/'
			int blockComment1 = TEXT_JAVA.indexOf("* one");
			int blockComment1Open = TEXT_JAVA.lastIndexOf("/**", blockComment1);
			int blockComment1Close = TEXT_JAVA.indexOf("*/", blockComment1) + 2;
			PlainTextChange change = new PlainTextChange(blockComment1Open, "/", "");
			String modifiedText = apply(change);

			// The comment is broken, and doesn't flow into any opening '/**' prior.
			// Currently, this will expand backwards to the start since the change is on the edge of these
			// two flattened ranges (0th and 1st).
			IntRange restyledRange = restyleRange(modifiedText, styleSpans, change);
			String matchedText = restyledRange.sectionOfText(modifiedText);
			assertFalse(matchedText.matches(JAVADOC_PATTERN));
			assertEquals(0, restyledRange.start());
			assertEquals(blockComment1Close + change.getNetLength(), restyledRange.end());
		}

		@Test
		void testBlock1End() {
			// Change for removing '/'
			int blockComment1 = TEXT_JAVA.indexOf("* one");
			int blockComment1Open = TEXT_JAVA.lastIndexOf("/**", blockComment1);
			int blockComment1Close = TEXT_JAVA.indexOf("*/", blockComment1) + 2;
			int blockComment2Close = TEXT_JAVA.indexOf("*/", blockComment1Close + 1) + 2;
			PlainTextChange change = new PlainTextChange(blockComment1Close - 1, "/", "");
			String modifiedText = apply(change);

			// The restyled range should expand into block 2, since the end of block 1 was removed.
			IntRange restyledRange = restyleRange(modifiedText, styleSpans, change);
			String matchedText = restyledRange.sectionOfText(modifiedText);
			assertTrue(matchedText.matches(JAVADOC_PATTERN));
			assertEquals(blockComment1Open, restyledRange.start());
			assertEquals(blockComment2Close + change.getNetLength(), restyledRange.end());
		}

		@Test
		void testBlock2Start() {
			// Change for removing '/'
			int blockComment2 = TEXT_JAVA.indexOf("* two");
			int blockComment2Open = TEXT_JAVA.lastIndexOf("/**", blockComment2);
			PlainTextChange change = new PlainTextChange(blockComment2Open, "/", "");
			String modifiedText = apply(change);

			// The restyled range should expand up to the first method declaration, since it is the prior adjacent flattened range
			IntRange restyledRange = restyleRange(modifiedText, styleSpans, change);
			String matchedText = restyledRange.sectionOfText(modifiedText);
			assertFalse(matchedText.matches(JAVADOC_PATTERN));
			assertTrue(matchedText.startsWith("void one("));
		}

		@Test
		void testBlock2End() {
			// Change for removing '/'
			int blockComment2 = TEXT_JAVA.indexOf("* two");
			int blockComment2Open = TEXT_JAVA.lastIndexOf("/**", blockComment2);
			int blockComment2Close = TEXT_JAVA.indexOf("*/", blockComment2) + 2;
			int blockComment3Close = TEXT_JAVA.indexOf("*/", blockComment2Close + 1) + 2;
			PlainTextChange change = new PlainTextChange(blockComment2Close - 1, "/", "");
			String modifiedText = apply(change);

			// The restyled range should expand into block 3, since the end of block 2 was removed.
			IntRange restyledRange = restyleRange(modifiedText, styleSpans, change);
			String matchedText = restyledRange.sectionOfText(modifiedText);
			assertTrue(matchedText.matches(JAVADOC_PATTERN));
			assertEquals(blockComment2Open, restyledRange.start());
			assertEquals(blockComment3Close + change.getNetLength(), restyledRange.end());
		}

		@Test
		void testBlock3Start() {
			// Change for removing '/'
			int blockComment3 = TEXT_JAVA.indexOf("* three");
			int blockComment3Open = TEXT_JAVA.lastIndexOf("/**", blockComment3);
			PlainTextChange change = new PlainTextChange(blockComment3Open, "/", "");
			String modifiedText = apply(change);

			// The restyled range should expand up to the second method declaration, since it is the prior adjacent flattened range
			IntRange restyledRange = restyleRange(modifiedText, styleSpans, change);
			String matchedText = restyledRange.sectionOfText(modifiedText);
			assertFalse(matchedText.matches(JAVADOC_PATTERN));
			assertTrue(matchedText.startsWith("void two("));
		}

		@Test
		void testBlock3End() {
			// Change for removing '/'
			int blockComment3 = TEXT_JAVA.indexOf("* three");
			int blockComment3Open = TEXT_JAVA.lastIndexOf("/**", blockComment3);
			int blockComment3Close = TEXT_JAVA.indexOf("*/", blockComment3) + 2;
			PlainTextChange change = new PlainTextChange(blockComment3Close - 1, "/", "");
			String modifiedText = apply(change);

			// The comment is broken, and doesn't flow into any closing '*/' later.
			// Thus, it should only need to restyle what was previously the block comment.
			IntRange restyledRange = restyleRange(modifiedText, styleSpans, change);
			String matchedText = restyledRange.sectionOfText(modifiedText);
			assertFalse(matchedText.matches(JAVADOC_PATTERN)); // nothing to close
			assertEquals(blockComment3Open, restyledRange.start());
			assertEquals(blockComment3Close, restyledRange.end()); // Not adding + net like others since target is different
		}
	}

	/**
	 * Change for inserting '/' to a broken block comment.
	 * Should restyle the newly formed block comment range <i>(and some adjacent text, not ideal but not terrible)</i>.
	 */
	@Nested
	class CreateBlockComment_RangeForRestyle {
		@Test
		void testAtStart() {
			String textOpenMissing = """
					{
					**
					* @return foo
					*/
					}
					""";

			// Change for inserting '/' at start
			PlainTextChange change = new PlainTextChange(textOpenMissing.indexOf('*'), "", "/");
			String modifiedText = apply(textOpenMissing, change);

			// Initial spans
			StyleSpans<Collection<String>> spans = HIGHLIGHTER_JAVA.createStyleSpans(textOpenMissing, 0, textOpenMissing.length());

			// Expecting full match of block comment, plus prior unmatched text (range is adjacent)
			IntRange restyledRange = restyleRange(modifiedText, spans, change);
			String matchedText = restyledRange.sectionOfText(modifiedText);
			assertTrue(matchedText.substring(2).matches(JAVADOC_PATTERN));
			assertEquals(0, restyledRange.start());
			assertEquals(modifiedText.lastIndexOf('/') + 1, restyledRange.end());
		}

		@Test
		void testAtEnd() {
			String textCloseMissing = """
					{
					/**
					* @return foo
					*
					}
					""";

			// Change for inserting '/' at start
			PlainTextChange change = new PlainTextChange(textCloseMissing.lastIndexOf('*') + 1, "", "/");
			String modifiedText = apply(textCloseMissing, change);

			// Initial spans
			StyleSpans<Collection<String>> spans = HIGHLIGHTER_JAVA.createStyleSpans(textCloseMissing, 0, textCloseMissing.length());

			// Expecting full match of block comment, plus following unmatched text (range is adjacent).
			// The inserted '/' takes the unstyled style of the '*' before it, so the unmatched text after the comment
			// is in the same run as the comment's end, and the range extends to the end of the text.
			IntRange restyledRange = restyleRange(modifiedText, spans, change);
			String matchedText = restyledRange.sectionOfText(modifiedText);
			assertTrue(matchedText.substring(0, matchedText.indexOf("*/") + 2).matches(JAVADOC_PATTERN));
			assertEquals(modifiedText.indexOf('/'), restyledRange.start());
			assertEquals(modifiedText.length(), restyledRange.end());
		}
	}

	@Nested
	class LongLiterals {
		@Test
		void stringWithManyEscapesIsStyledWithoutOverflow() {
			// Some obfuscators with long strings that happen to be Unicode result in very long series of escape sequences.
			// We don't want those to process slowly or overflow. We have our line length limit which is the upper bound
			// to test against. Around 12k repeats gets us to that point.
			String literal = "\"" + "\\u00dc\\n".repeat(12_000) + "\"";
			String text = "String s = " + literal + ";";
			for (RegexRule language : List.of(getJavaLanguage(), RegexLanguages.getJasmLanguage())) {
				RegexSyntaxHighlighter highlighter = new RegexSyntaxHighlighter(language);
				StyleSpans<Collection<String>> spans = assertDoesNotThrow(() ->
						highlighter.createStyleSpans(text, 0, text.length()));

				// The whole literal, including its quotes, should be one string span.
				int literalStart = text.indexOf('"');
				assertEquals(List.of("string"), List.copyOf(styleAt(spans, literalStart)));
				assertEquals(List.of("string"), List.copyOf(styleAt(spans, literalStart + literal.length() - 1)));
			}
		}
	}

	@Nested
	class InputGuards {
		private static final RegexSyntaxHighlighter JAVA = new RegexSyntaxHighlighter(getJavaLanguage());

		@Test
		void hugeSingleLineIsUnstyled() {
			String text = "int a=1;String s=\"x\";".repeat(250_000);
			assertUnstyled(JAVA.createStyleSpans(text, 0, text.length()), text.length());
		}

		@Test
		void unclosedCommentsAreRejectedBeforeMatching() {
			String text = "/* x\n".repeat(100_000);
			assertTimeoutPreemptively(Duration.ofSeconds(2), () ->
					assertUnstyled(JAVA.createStyleSpans(text, 0, text.length()), text.length()));
		}

		@Test
		void closedCommentsCostOnlyTheirLength() {
			String text = "/* x */ int a;\n".repeat(20_000);
			assertTrue(JAVA.estimateScanLength(text, 0, text.length()) <= text.length());
		}

		@Test
		void unclosedCommentsExceedScanLimit() {
			String text = "/* x\n".repeat(100_000);
			assertTrue(JAVA.estimateScanLength(text, 0, text.length()) > AbstractSyntaxHighlighter.DEFAULT_MAX_SCAN_LENGTH);
		}

		@Test
		void oddQuotesOverLongTextKeepRangeLength() {
			String text = "String s = \"abc;\n".repeat(50_000) + "\"";
			assertEquals(text.length(), JAVA.createStyleSpans(text, 0, text.length()).length());
		}

		@Test
		void unterminatedTextBlockKeepsRangeLength() {
			String text = "\"\"\"\n" + "int x = 1;\n".repeat(50_000);
			assertEquals(text.length(), JAVA.createStyleSpans(text, 0, text.length()).length());
		}

		@Test
		void spansPerLineOnPartialRangeAreCountedFromRangeStart() {
			RegexSyntaxHighlighter highlighter = new RegexSyntaxHighlighter(getJavaLanguage(), 400_000, 10);
			String prefix = "int a;\n".repeat(1_000);
			String suffix = "int b;\n".repeat(1_000);
			int start = 3_500;

			String dense = prefix + "x /*c*/ ".repeat(20) + "\n" + suffix;
			assertUnstyled(highlighter.createStyleSpans(dense, start, dense.length()), dense.length() - start);

			String sparse = prefix + "x /*c*/\n" + suffix;
			assertTrue(highlighter.createStyleSpans(sparse, start, sparse.length()).getSpanCount() > 1);
		}

		private static void assertUnstyled(StyleSpans<Collection<String>> spans, int length) {
			assertEquals(1, spans.getSpanCount(), "Expected one unstyled span");
			assertTrue(spans.getStyleSpan(0).getStyle().isEmpty(), "Expected no style classes");
			assertEquals(length, spans.length());
		}
	}

	private static IntRange restyleRange(String text, StyleSpans<Collection<String>> oldSpans, PlainTextChange change) {
		int position = change.getPosition();
		Collection<String> insertStyle = position > 0 ? styleAt(oldSpans, position - 1) : List.of();
		StyleSpans<Collection<String>> mapped = mapThroughChange(oldSpans, change, insertStyle);
		IntRange changed = SyntaxUtil.changeRange(change);
		return SyntaxUtil.getRangeForRestyle(text, mapped::subView, RegexSyntaxHighlighterTest.HIGHLIGHTER_JAVA,
				changed.start(), changed.end());
	}

	private static StyleSpans<Collection<String>> mapThroughChange(StyleSpans<Collection<String>> spans,
	                                                               PlainTextChange change,
	                                                               Collection<String> insertStyle) {
		int position = change.getPosition();
		int insertLength = change.getInserted().length();
		int afterRemoval = position + change.getRemoved().length();
		return slice(spans, 0, position)
				.concat(insertLength == 0 ? slice(spans, 0, 0) : StyleSpans.singleton(insertStyle, insertLength))
				.concat(slice(spans, afterRemoval, spans.length()));
	}

	private static Collection<String> styleAt(StyleSpans<Collection<String>> spans, int position) {
		return slice(spans, position, position + 1).getStyleSpan(0).getStyle();
	}

	private static StyleSpans<Collection<String>> slice(StyleSpans<Collection<String>> spans, int from, int to) {
		if (from == to) return StyleSpans.singleton(List.of(), 0);
		return spans.subView(from, to);
	}

	private static String apply(PlainTextChange change) {
		return apply(TEXT_JAVA, change);
	}

	private static String apply(String text, PlainTextChange change) {
		text = StringUtil.remove(text, change.getPosition(), change.getRemoved().length());
		text = StringUtil.insert(text, change.getPosition(), change.getInserted());
		return text;
	}
}