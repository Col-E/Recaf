package software.coley.recaf.ui.control.richtext;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * Tests for {@link TextDiff}.
 */
class TextDiffTest {
	@Test
	void identicalTextHasNoDiff() {
		assertNull(TextDiff.between("", ""));
		assertNull(TextDiff.between("abc", "abc"));
	}

	@Test
	void emptyToText() {
		assertEquals(new TextDiff(0, 0, "abc"), TextDiff.between("", "abc"));
	}

	@Test
	void textToEmpty() {
		assertEquals(new TextDiff(0, 3, ""), TextDiff.between("abc", ""));
	}

	@Test
	void prefixOnlyKeepsPrefix() {
		assertEquals(new TextDiff(3, 3, "def"), TextDiff.between("abc", "abcdef"));
		assertEquals(new TextDiff(3, 6, ""), TextDiff.between("abcdef", "abc"));
		assertEquals(new TextDiff(3, 6, "xyz"), TextDiff.between("abcdef", "abcxyz"));
	}

	@Test
	void suffixOnlyKeepsSuffix() {
		assertEquals(new TextDiff(0, 0, "abc"), TextDiff.between("def", "abcdef"));
		assertEquals(new TextDiff(0, 3, ""), TextDiff.between("abcdef", "def"));
		assertEquals(new TextDiff(0, 3, "xyz"), TextDiff.between("abcdef", "xyzdef"));
	}

	@Test
	void changeInMiddleKeepsBothEnds() {
		assertEquals(new TextDiff(2, 4, "XYZ"), TextDiff.between("abcdef", "abXYZef"));
		assertEquals(new TextDiff(2, 2, "X"), TextDiff.between("abcd", "abXcd"));
		assertEquals(new TextDiff(2, 3, ""), TextDiff.between("abcd", "abd"));
	}

	@Test
	void overlappingPrefixAndSuffixAreNotCountedTwice() {
		// The suffix of "aa" and "aaa" is all of "aa", which the prefix already claimed.
		assertEquals(new TextDiff(2, 2, "a"), TextDiff.between("aa", "aaa"));
		assertEquals(new TextDiff(2, 3, ""), TextDiff.between("aaa", "aa"));
		assertEquals(new TextDiff(4, 4, "ab"), TextDiff.between("abab", "ababab"));
	}

	@Test
	void appliedDiffReproducesNextText() {
		String[] samples = {"", "a", "aa", "aaa", "abab", "ababab", "a\r\nb", "a\nb", "x\ud83d\ude00y", "x\ud83d\ude01y", "\r\n", "\n"};
		for (String current : samples) {
			for (String next : samples) {
				TextDiff diff = TextDiff.between(current, next);
				if (current.equals(next)) {
					assertNull(diff);
				} else {
					String applied = current.substring(0, diff.start()) + diff.replacement() + current.substring(diff.end());
					assertEquals(next, applied, "Diff from '" + current + "' to '" + next + "'");
				}
			}
		}
	}

	@Test
	void prefixDoesNotSplitSurrogatePair() {
		// Both emojis share the high surrogate, so the common prefix would end between the pair.
		String current = "a\ud83d\ude00b";
		String next = "a\ud83d\ude01b";
		assertEquals(new TextDiff(1, 3, "\ud83d\ude01"), TextDiff.between(current, next));
	}

	@Test
	void suffixDoesNotSplitSurrogatePair() {
		// Both emojis share the low surrogate, so the common suffix would start between the pair.
		String current = "a\ud83d\ude00b";
		String next = "a\ud83c\ude00b";
		assertEquals(new TextDiff(1, 3, "\ud83c\ude00"), TextDiff.between(current, next));
	}

	@Test
	void prefixDoesNotSplitCrlf() {
		// The prefix would end between '\r' and '\n' of the current text.
		assertEquals(new TextDiff(1, 3, "\rx"), TextDiff.between("a\r\nb", "a\rxb"));
	}

	@Test
	void suffixDoesNotSplitCrlf() {
		// The suffix would start between '\r' and '\n' of the current text.
		assertEquals(new TextDiff(1, 3, "x\n"), TextDiff.between("a\r\nb", "ax\nb"));
		// The suffix would start between '\r' and '\n' of the next text.
		assertEquals(new TextDiff(1, 3, "\r\n"), TextDiff.between("ax\nb", "a\r\nb"));
	}
}
