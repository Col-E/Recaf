package software.coley.recaf.ui.control.richtext;

import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import software.coley.recaf.ui.control.richtext.IndentationStyle.BlockEdit;
import software.coley.recaf.ui.control.richtext.IndentationStyle.NewlineEdit;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests for {@link IndentationStyle}.
 */
class IndentationStyleTest {
	private static final IndentationStyle SPACES = IndentationStyle.spaces(4);
	private static final IndentationStyle TABS = IndentationStyle.TABS;

	@Nested
	class Detect {
		@Test
		void spaces() {
			assertEquals(IndentationStyle.spaces(4), detect("class A {", "    int x;", "    void foo() {", "        bar();", "    }", "}"));
			assertEquals(IndentationStyle.spaces(2), detect("class A {", "  int x;", "  void foo() {", "    if (x) {", "      bar();", "    }", "  }", "}"));
		}

		@Test
		void tabs() {
			assertEquals(TABS, detect("class A {", "\tint x;", "\tvoid foo() {", "\t\tbar();", "\t}", "}"));
		}

		@Test
		void mixedUsesMajority() {
			assertEquals(TABS, detect("\ta", "\tb", "\tc", "    d"));
			assertEquals(SPACES, detect("    a", "    b", "    c", "\td"));
		}

		@Test
		void undecidableDefaultsToTabs() {
			assertEquals(TABS, detect());
			assertEquals(TABS, detect("a", "b", "", "c"));
			assertEquals(TABS, detect("    ", "\t", ""));
		}

		@Test
		void tieDefaultsToTabs() {
			assertEquals(TABS, detect("\ta", "    b"));
		}

		@Test
		void singleSpaceCommentContinuationsAreNotIndentation() {
			assertEquals(TABS, detect("/**", " * doc", " */", "class A {", "\tint x;"));
		}

		@Test
		void oddIndentFallsBackToDefaultWidth() {
			assertEquals(SPACES, detect("     a", "       b", "     c"));
		}

		@Test
		void prefersLinesNearCenter() {
			// Sampling stops after enough lines, so the lines near the caret decide.
			String[] lines = new String[1000];
			for (int i = 0; i < lines.length; i++)
				lines[i] = i < 500 ? "\ttab" : "    spaces";
			assertEquals(TABS, IndentationStyle.detect(0, lines.length, i -> lines[i]));
			assertEquals(SPACES, IndentationStyle.detect(999, lines.length, i -> lines[i]));
		}

		private static IndentationStyle detect(String... lines) {
			return IndentationStyle.detect(0, lines.length, i -> lines[i]);
		}
	}

	@Nested
	class Newline {
		@Test
		void plainLineCopiesIndentation() {
			assertEquals(new NewlineEdit(0, "\n\t\t", 3), TABS.newline("\t\tfoo();", ""));
			assertEquals(new NewlineEdit(0, "\n", 1), TABS.newline("foo();", ""));
			assertEquals(new NewlineEdit(0, "\n    ", 5), SPACES.newline("    foo();", ""));
		}

		@Test
		void caretInsideIndentationOnlyCopiesPartBeforeCaret() {
			assertEquals(new NewlineEdit(0, "\n\t", 2), TABS.newline("\t", "\t\tfoo();"));
		}

		@Test
		void textBeforeCaretDecidesOpener() {
			// Caret before a trailing brace, the text before it is not an opener.
			assertEquals(new NewlineEdit(0, "\n\t", 2), TABS.newline("\tfoo ", "{"));
			// Brace not at the end of the line, text after it prevents completing the pair.
			assertEquals(new NewlineEdit(0, "\n\t\t", 3), TABS.newline("\tfoo {", " bar"));
			// A brace followed by other text is not an opener.
			assertEquals(new NewlineEdit(0, "\n\t", 2), TABS.newline("\tfoo { // trailing", ""));
		}

		@Test
		void openerAddsLevelInDetectedUnit() {
			// Blanks between the brace and the caret are ignored.
			assertEquals(new NewlineEdit(0, "\n        ", 9), SPACES.newline("    foo { bar {  ", "x"));
			assertEquals(new NewlineEdit(0, "\n    ", 5), SPACES.newline("{", "x"));
			assertEquals(new NewlineEdit(0, "\n\t", 2), TABS.newline("[", "x"));
		}

		@Test
		void unbalancedOpenerGetsCloserAtBaseIndentation() {
			assertEquals(new NewlineEdit(0, "\n\t\t\n\t}", 3), TABS.newline("\tfoo() {", ""));
			assertEquals(new NewlineEdit(0, "\n        \n    }", 9), SPACES.newline("    foo() {", "\n"));
			assertEquals(new NewlineEdit(0, "\n\t\n]", 2), TABS.newline("x = [", ""));
		}

		@Test
		void balancedOpenerGetsNoSecondCloser() {
			assertEquals(new NewlineEdit(0, "\n\t\t", 3), TABS.newline("\tfoo() {", "\n\t\tbar();\n\t}\n"));
			assertEquals(new NewlineEdit(0, "\n\t", 2), TABS.newline("x = [", "\n]"));
		}

		@Test
		void closerOfEnclosingBlockIsNotAMatch() {
			// The only closer left belongs to the class, which is indented less than the new block.
			assertEquals(new NewlineEdit(0, "\n\t\t\n\t}", 3), TABS.newline("\tvoid foo() {", "\n}\n"));
			// Nested blocks inside the lookahead are skipped.
			assertEquals(new NewlineEdit(0, "\n\t\t", 3), TABS.newline("\tvoid foo() {", "\n\t\tif (x) {\n\t\t}\n\t}\n}\n"));
		}

		@Test
		void textAfterOpenerOnSameLineGetsNoCloser() {
			assertEquals(new NewlineEdit(0, "\n\t", 2), TABS.newline("{", " foo"));
		}

		@Test
		void pairIsSplitOverThreeLines() {
			assertEquals(new NewlineEdit(0, "\n\t\n", 2), TABS.newline("{", "}"));
			assertEquals(new NewlineEdit(0, "\n\t\t\n\t", 3), TABS.newline("\tfoo {", "}"));
			// Blanks between the pair are dropped so the closer lands at the base indentation.
			assertEquals(new NewlineEdit(2, "\n        \n    ", 9), SPACES.newline("    foo [", " \t] bar"));
		}
	}

	@Nested
	class Blocks {
		private final List<String> lines = List.of("a", "\tb", "", "    c", "d");

		@Test
		void indentSkipsBlankLines() {
			BlockEdit edit = TABS.indentBlock(lines::get, 0, 0, 3, 5);
			assertEquals(new BlockEdit(0, 3, "\ta\n\t\tb\n\n\t    c", true, 1, 6), edit);
		}

		@Test
		void indentWithSpaces() {
			BlockEdit edit = SPACES.indentBlock(lines::get, 1, 1, 1, 1);
			assertEquals(new BlockEdit(1, 1, "    \tb", true, 5, 5), edit);
		}

		@Test
		void selectionEndingAtLineStartExcludesThatLine() {
			BlockEdit edit = TABS.indentBlock(lines::get, 0, 1, 1, 0);
			assertEquals(new BlockEdit(0, 0, "\ta", true, 2, 0), edit);

			// Not when the selection has no extent over multiple lines.
			edit = TABS.indentBlock(lines::get, 4, 0, 4, 0);
			assertEquals(new BlockEdit(4, 4, "\td", true, 1, 1), edit);
		}

		@Test
		void unindentRemovesOneTab() {
			BlockEdit edit = TABS.unindentBlock(List.of("\t\ta", "\tb")::get, 0, 2, 1, 1);
			assertEquals(new BlockEdit(0, 1, "\ta\nb", true, 1, 0), edit);
		}

		@Test
		void unindentRemovesUpToOneUnitOfSpaces() {
			List<String> text = List.of("        a", "  b", " c", "d");
			BlockEdit edit = SPACES.unindentBlock(text::get, 0, 8, 3, 1);
			assertEquals(new BlockEdit(0, 3, "    a\nb\nc\nd", true, 4, 1), edit);
		}

		@Test
		void unindentClampsSelectionToLineStart() {
			// Both ends sat inside the removed whitespace.
			BlockEdit edit = SPACES.unindentBlock(List.of("    a", "    b")::get, 0, 2, 1, 3);
			assertEquals(new BlockEdit(0, 1, "a\nb", true, 0, 0), edit);
		}

		@Test
		void unindentOfUnindentedTextIsNotAChange() {
			BlockEdit edit = TABS.unindentBlock(List.of("a", "b")::get, 0, 1, 1, 1);
			assertFalse(edit.changed());
			assertEquals(1, edit.startColumn());
			assertEquals(1, edit.endColumn());
		}

		@Test
		void indentOfBlankLinesIsNotAChange() {
			assertFalse(TABS.indentBlock(List.of("", "  ")::get, 0, 0, 1, 2).changed());
		}
	}

	@Nested
	class TabInsertion {
		@Test
		void tabStyleInsertsTab() {
			assertEquals("\t", TABS.tabInsertion("foo"));
		}

		@Test
		void spaceStyleInsertsUpToNextTabStop() {
			assertEquals("    ", SPACES.tabInsertion(""));
			assertEquals("   ", SPACES.tabInsertion("a"));
			assertEquals(" ", SPACES.tabInsertion("abc"));
			assertEquals("    ", SPACES.tabInsertion("abcd"));
			assertEquals("    ", SPACES.tabInsertion("\t"));
		}
	}
}
