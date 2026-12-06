package software.coley.recaf.ui.control.richtext.syntax;

import org.fxmisc.richtext.model.PlainTextChange;
import org.fxmisc.richtext.model.StyleSpans;
import org.junit.jupiter.api.Test;
import software.coley.recaf.util.IntRange;

import java.util.Collection;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static software.coley.recaf.ui.control.richtext.syntax.RegexLanguages.getJavaLanguage;

/**
 * Tests for {@link SyntaxUtil}.
 */
class SyntaxUtilTest {
	private static final RegexSyntaxHighlighter JAVA = new RegexSyntaxHighlighter(getJavaLanguage());

	@Test
	void changeRangeOfInsertionCoversInsertedText() {
		PlainTextChange change = new PlainTextChange(3, "", "abc");
		assertEquals(new IntRange(3, 6), SyntaxUtil.changeRange(change));
	}

	@Test
	void changeRangeOfRemovalCoversRemovedText() {
		PlainTextChange change = new PlainTextChange(3, "abc", "");
		assertEquals(new IntRange(3, 6), SyntaxUtil.changeRange(change));
	}

	@Test
	void restyleOfEmptyTextIsEmpty() {
		assertEquals(IntRange.EMPTY, restyle("", 0, 0, null));
	}

	@Test
	void restyleInsideBlockCommentCoversWholeComment() {
		// Typing a space inside the comment should restyle the whole comment.
		String text = """
				int a;
				/* note */
				int b;
				""";
		int commentStart = text.indexOf("/*");
		int commentEnd = text.indexOf("*/") + 2;
		int typed = text.indexOf("note") + 2;
		String edited = insert(text, typed, " ");

		// The comment grew by one character, so its end moves with it.
		IntRange range = restyle(edited, typed, typed + 1, JAVA);
		assertEquals(new IntRange(commentStart, commentEnd + 1), range);
	}

	@Test
	void restyleInsideMidLineCommentCoversWholeLine() {
		// The comment is only part of the line, but the restyle should widen to the full line.
		String text = """
				int a; /* note */ int b;
				int c;
				""";
		int typed = text.indexOf("note") + 2;
		String edited = insert(text, typed, " ");

		// Without a highlighter there is no expansion, so only the line fitting widens the comment.
		IntRange range = restyle(edited, typed, typed + 1, null);
		assertEquals(new IntRange(0, edited.indexOf('\n')), range);
	}

	@Test
	void restyleAfterUnclosingCommentExtendsToNextCommentEnd() {
		// Deleting the '/' of the first "*/" leaves that comment open, so it runs until the next "*/".
		String text = """
				/* one */
				int a;
				/* two */
				""";
		int closeSlash = text.indexOf("*/") + 1;
		String edited = text.substring(0, closeSlash) + text.substring(closeSlash + 1);
		PlainTextChange change = new PlainTextChange(closeSlash, "/", "");

		// The editor restyles using the previous spans with the change applied, not spans of the new text.
		// Those stale spans end the comment at the '*' so only the highlighter's expansion reaches the next "*/".
		StyleSpans<Collection<String>> previous = spansOf(text);
		StyleSpans<Collection<String>> mapped = previous.subView(0, closeSlash)
				.concat(previous.subView(closeSlash + 1, text.length()));
		IntRange changed = SyntaxUtil.changeRange(change);
		IntRange range = SyntaxUtil.getRangeForRestyle(edited, mapped::subView, JAVA, changed.start(), changed.end());
		assertEquals(edited.indexOf("two */") + "two */".length(), range.end());
	}

	private static IntRange restyle(String textAfterChange, int changeStart, int changeEnd, SyntaxHighlighter highlighter) {
		return SyntaxUtil.getRangeForRestyle(textAfterChange, spansOf(textAfterChange)::subView, highlighter, changeStart, changeEnd);
	}

	private static StyleSpans<Collection<String>> spansOf(String text) {
		return JAVA.createStyleSpans(text, 0, text.length());
	}

	private static String insert(String text, int offset, String value) {
		return new StringBuilder(text).insert(offset, value).toString();
	}
}
