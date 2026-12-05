package software.coley.recaf.ui.control.richtext.bracket;

import jakarta.annotation.Nonnull;
import javafx.application.Platform;
import javafx.scene.Scene;
import javafx.stage.Stage;
import org.fxmisc.richtext.CodeArea;
import org.fxmisc.richtext.model.StyleSpans;
import org.fxmisc.richtext.model.StyleSpansBuilder;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.mockito.Answers;
import org.reactfx.Change;
import software.coley.recaf.ui.BaseFxTest;
import software.coley.recaf.ui.control.richtext.Editor;
import software.coley.recaf.ui.control.richtext.linegraphics.AbstractLineGraphicFactory;
import software.coley.recaf.ui.control.richtext.linegraphics.LineContainer;
import software.coley.recaf.ui.control.richtext.syntax.RegexLanguages;
import software.coley.recaf.ui.control.richtext.syntax.RegexSyntaxHighlighter;
import software.coley.recaf.util.IntRange;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Tests for {@link SelectedBracketTracking}.
 */
class SelectedBracketTrackingTest extends BaseFxTest {
	@Nested
	class Simple {
		@Test
		void testImmediateAdjacent() {
			SelectedBracketTracking tracking = setup(" {} ");
			IntRange target = new IntRange(1, 2);

			// Caret not adjacent to bracket
			assertNull(tracking.scanAround(0));

			// { to right
			assertEquals(target, tracking.scanAround(1));

			// { to right
			assertEquals(target, tracking.scanAround(2));

			// } to left
			assertEquals(target, tracking.scanAround(3));

			// Caret not adjacent to bracket
			assertNull(tracking.scanAround(4));
		}

		@Test
		void testWithContent() {
			SelectedBracketTracking tracking = setup(" { ... } ");
			IntRange target = new IntRange(1, 7);

			// Caret not adjacent to bracket
			assertNull(tracking.scanAround(0));

			// { to right
			assertEquals(target, tracking.scanAround(1));

			// { to left
			assertEquals(target, tracking.scanAround(2));

			// Caret not adjacent to bracket
			assertNull(tracking.scanAround(3));
			assertNull(tracking.scanAround(4));
			assertNull(tracking.scanAround(5));
			assertNull(tracking.scanAround(6));

			// } to right
			assertEquals(target, tracking.scanAround(7));

			// } to left
			assertEquals(target, tracking.scanAround(8));

			// Caret not adjacent to bracket
			assertNull(tracking.scanAround(9));
		}

		@Test
		void testAtEdges() {
			SelectedBracketTracking tracking = setup("{...}");
			IntRange target = new IntRange(0, 4);

			// { to right
			assertEquals(target, tracking.scanAround(0));

			// { to left
			assertEquals(target, tracking.scanAround(1));

			// Caret not adjacent to bracket
			assertNull(tracking.scanAround(2));
			assertNull(tracking.scanAround(3));

			// { to right
			assertEquals(target, tracking.scanAround(4));

			// } to left
			assertEquals(target, tracking.scanAround(5));
		}
	}

	@Nested
	class Balance {
		@Test
		void testTwoLevels() {
			String text = """
					{
						{
						}
					}
					""";
			SelectedBracketTracking tracking = setup(text);
			IntRange outer = new IntRange(0, 8);
			IntRange inner = new IntRange(3, 6);

			// First open bracket
			IntRange fromOuterStart0 = tracking.scanAround(0);
			assertEquals(outer, fromOuterStart0);
			IntRange fromOuterStart1 = tracking.scanAround(1);
			assertEquals(outer, fromOuterStart1);

			// No adjacent brackets
			assertNull(tracking.scanAround(2));

			// Last open bracket
			IntRange fromInnerStart3 = tracking.scanAround(3);
			assertEquals(inner, fromInnerStart3);
			IntRange fromInnerStart4 = tracking.scanAround(4);
			assertEquals(inner, fromInnerStart4);

			// No adjacent brackets
			assertNull(tracking.scanAround(5));

			// First close bracket
			IntRange fromInnerEnd6 = tracking.scanAround(6);
			assertEquals(inner, fromInnerEnd6);
			IntRange fromInnerEnd7 = tracking.scanAround(7);
			assertEquals(inner, fromInnerEnd7);

			// Last close bracket (there is no unmatched region here, as there is no '\t' unlike before)
			IntRange fromOuterEnd8 = tracking.scanAround(8);
			assertEquals(outer, fromOuterEnd8);
			IntRange fromOuterEnd9 = tracking.scanAround(9);
			assertEquals(outer, fromOuterEnd9);
		}
	}

	@Nested
	class IgnoredRegions {
		@Test
		void testBracketInString() {
			// Text:  { "}" }
			// Index: 0123456
			SelectedBracketTracking tracking = setup("{ \"}\" }", style(2, 5, "string"));
			IntRange target = new IntRange(0, 6);

			// The '}' in the string is not the match for the '{' and vice versa.
			assertEquals(target, tracking.scanAround(0));
			assertEquals(target, tracking.scanAround(7));

			// A bracket in a string is not tracked itself.
			assertNull(tracking.scanAround(3));
			assertNull(tracking.scanAround(4));
		}

		@Test
		void testOpenBracketInString() {
			// Text:  { "{" }
			SelectedBracketTracking tracking = setup("{ \"{\" }", style(2, 5, "string"));
			IntRange target = new IntRange(0, 6);
			assertEquals(target, tracking.scanAround(0));
			assertEquals(target, tracking.scanAround(7));
		}

		@Test
		void testBracketInLineComment() {
			// Text:  { // }\n}
			SelectedBracketTracking tracking = setup("{ // }\n}", style(2, 6, "comment-line"));
			IntRange target = new IntRange(0, 7);
			assertEquals(target, tracking.scanAround(0));
			assertEquals(target, tracking.scanAround(8));
		}

		@Test
		void testBracketInMultilineAndDocComments() {
			// Text:  ( /* ( */ /** ) */ )
			String text = "( /* ( */ /** ) */ )";
			StyleSpans<Collection<String>> styles = new StyleSpansBuilder<Collection<String>>()
					.add(List.of(), 2)
					.add(List.of("comment-multi"), 7)
					.add(List.of(), 1)
					.add(List.of("comment-javadoc", "comment-javadoc-tag"), 9)
					.add(List.of(), 1)
					.create();
			assertEquals(text.length(), styles.length());
			SelectedBracketTracking tracking = setup(text, styles);
			IntRange target = new IntRange(0, text.length() - 1);
			assertEquals(target, tracking.scanAround(0));
			assertEquals(target, tracking.scanAround(text.length()));
		}

		@Test
		void testUnstyledTextIsScannedAsCode() {
			// Styles lag behind edits, so text without any styles must still be matched.
			// Here the '}' in the quotes is (wrongly, but unavoidably) taken as the match.
			SelectedBracketTracking tracking = setup("{ \"}\" }");
			assertEquals(new IntRange(0, 3), tracking.scanAround(0));
		}

		@Test
		void testWithJavaHighlighter() {
			// Uses the real style class names produced by the syntax definition.
			String text = """
					void f() {
						String s = "}";
						char c = '}';
						// }
						/* } */
					}
					""";
			RegexSyntaxHighlighter highlighter = new RegexSyntaxHighlighter(RegexLanguages.getJavaLanguage());
			SelectedBracketTracking tracking = setup(text, highlighter.createStyleSpans(text, 0, text.length()));
			int open = text.indexOf('{');
			int close = text.lastIndexOf('}');
			assertEquals(new IntRange(open, close), tracking.scanAround(open));
			assertEquals(new IntRange(open, close), tracking.scanAround(close + 1));
		}
	}

	@Nested
	class Limits {
		@Test
		void testUnbalanced() {
			SelectedBracketTracking tracking = setup("{ { }");
			assertNull(tracking.scanAround(0));
			assertEquals(new IntRange(2, 4), tracking.scanAround(2));

			tracking = setup("{ } }");
			assertNull(tracking.scanAround(5));
			assertNull(tracking.scanAround(4));

			// Different bracket types do not balance each other.
			tracking = setup("( ]");
			assertNull(tracking.scanAround(0));
			assertNull(tracking.scanAround(3));
		}

		@Test
		void testDistanceCap() {
			int max = SelectedBracketTracking.MAX_SCAN_DISTANCE;

			// Match at exactly the max distance is found, from both sides.
			String inside = "{" + "x".repeat(max - 1) + "}";
			SelectedBracketTracking tracking = setup(inside);
			IntRange target = new IntRange(0, max);
			assertEquals(target, tracking.scanAround(0));
			assertEquals(target, tracking.scanAround(inside.length()));

			// One further is not.
			String outside = "{" + "x".repeat(max) + "}";
			tracking = setup(outside);
			assertNull(tracking.scanAround(0));
			assertNull(tracking.scanAround(outside.length()));
		}

		@Test
		void testDistanceCapAcrossLines() {
			int max = SelectedBracketTracking.MAX_SCAN_DISTANCE;
			String lines = "x\n".repeat((max - 1) / 2) + "x";
			assertEquals(max - 1, lines.length());

			// Match at exactly the max distance is found, from both sides.
			String inside = "{" + lines + "}";
			SelectedBracketTracking tracking = setup(inside);
			IntRange target = new IntRange(0, max);
			assertEquals(target, tracking.scanAround(0));
			assertEquals(target, tracking.scanAround(inside.length()));

			// One further is not.
			String outside = "{" + lines + "x}";
			tracking = setup(outside);
			assertNull(tracking.scanAround(0));
			assertNull(tracking.scanAround(outside.length()));
		}

		@Test
		void testMatchInLongDocument() {
			// Pairs are only counted inside the scan, even when the match is in the middle of a long document.
			String filler = "(){}[]x\n".repeat(20_000);
			String text = filler + "{" + "(){}[]x\n".repeat(5_000) + "}" + filler;
			int open = filler.length();
			int close = text.length() - filler.length() - 1;
			SelectedBracketTracking tracking = setup(text);
			assertEquals(new IntRange(open, close), tracking.scanAround(open));
			assertEquals(new IntRange(open, close), tracking.scanAround(close + 1));
		}
	}

	@Nested
	class Redraw extends FxEditorBase {
		@Test
		void testOnlyOldAndNewPairLinesRedrawn() {
			// Two far apart pairs: lines 2-5 and 20-23, within a viewport showing all lines.
			List<String> lines = new ArrayList<>();
			for (int i = 0; i < 40; i++)
				lines.add(i == 2 || i == 20 ? "{" : i == 5 || i == 23 ? "}" : "x");
			String text = String.join("\n", lines);

			onEditor(text, (editor, tracking) -> {
				CodeArea area = editor.getCodeArea();
				CountingFactory counter = new CountingFactory();
				editor.getRootLineGraphicFactory().addLineGraphicFactory(counter);
				assertTrue(editor.isParagraphVisible(39), "Test viewport should show all lines");

				// Select the first pair.
				tracking.accept(new Change<>(0, area.getAbsolutePosition(2, 0)));
				assertEquals(new IntRange(area.getAbsolutePosition(2, 0), area.getAbsolutePosition(5, 0)), tracking.getRange());
				assertEquals(List.of(2, 3, 4, 5), counter.drain());
				assertTrue(tracking.isSelectedParagraph(3));
				assertFalse(tracking.isSelectedParagraph(6));

				// Select the second, the old and new pair lines are redrawn and no others.
				tracking.accept(new Change<>(0, area.getAbsolutePosition(20, 0)));
				assertEquals(List.of(2, 3, 4, 5, 20, 21, 22, 23), counter.drain());
				assertFalse(tracking.isSelectedParagraph(3));
				assertTrue(tracking.isSelectedParagraph(22));

				// Moving between brackets of the same pair does not change any line.
				tracking.accept(new Change<>(0, area.getAbsolutePosition(23, 0)));
				assertEquals(List.of(), counter.drain());

				// Clearing the pair redraws just its lines.
				tracking.accept(new Change<>(0, area.getAbsolutePosition(10, 0)));
				assertEquals(List.of(20, 21, 22, 23), counter.drain());
				assertNull(tracking.getRange());
			});
		}

		@Test
		void testRangeFollowsEdits() {
			// Offsets: a=0 \n=1 {=2 \n=3 b=4 \n=5 }=6 \n=7 c=8
			onEditor("a\n{\nb\n}\nc", (editor, tracking) -> {
				CodeArea area = editor.getCodeArea();
				tracking.accept(new Change<>(0, 2));
				assertEquals(new IntRange(2, 6), tracking.getRange());

				// Edit after the pair does nothing.
				area.insertText(8, "zz");
				assertEquals(new IntRange(2, 6), tracking.getRange());

				// Edit before the pair shifts it.
				area.insertText(0, "yy");
				assertEquals(new IntRange(4, 8), tracking.getRange());
				assertEquals(1, area.offsetToPosition(4, org.fxmisc.richtext.model.TwoDimensional.Bias.Forward).getMajor());

				// Edit between the brackets moves the end, and lines.
				area.insertText(7, "\n\n");
				assertEquals(new IntRange(4, 10), tracking.getRange());
				assertTrue(tracking.isSelectedParagraph(5));
				assertFalse(tracking.isSelectedParagraph(6));

				// Removing a bracket drops the pair.
				area.deleteText(10, 11);
				assertNull(tracking.getRange());
				assertFalse(tracking.isSelectedParagraph(2));
			});
		}
	}

	private static StyleSpans<Collection<String>> style(int from, int to, String styleClass) {
		return new StyleSpansBuilder<Collection<String>>()
				.add(List.of(), from)
				.add(List.of(styleClass), to - from)
				.add(List.of(), Integer.MAX_VALUE / 2)
				.create();
	}

	private SelectedBracketTracking setup(String text) {
		return setup(text, null);
	}

	private SelectedBracketTracking setup(String text, StyleSpans<Collection<String>> styles) {
		CodeArea codeArea = new CodeArea();
		codeArea.replaceText(text);
		if (styles != null) {
			// Allow tests to give shorter style definitions than the text.
			int length = text.length();
			if (styles.length() > length) styles = styles.subView(0, length);
			codeArea.setStyleSpans(0, styles);
		}

		// Setup UI mocks
		Editor editor = mock(Editor.class, Answers.RETURNS_MOCKS);
		when(editor.getCodeArea()).thenReturn(codeArea);

		// Create bracket impl
		SelectedBracketTracking tracking = new SelectedBracketTracking();
		tracking.install(editor);
		return tracking;
	}

	/**
	 * Counts paragraphs which have their graphics created.
	 */
	private static class CountingFactory extends AbstractLineGraphicFactory {
		private final List<Integer> paragraphs = new ArrayList<>();

		private CountingFactory() {
			super(1000);
		}

		@Override
		public void install(@Nonnull Editor editor) {}

		@Override
		public void uninstall(@Nonnull Editor editor) {}

		@Override
		public void apply(@Nonnull LineContainer container, int paragraph) {
			paragraphs.add(paragraph);
		}

		private List<Integer> drain() {
			List<Integer> copy = paragraphs.stream().sorted().toList();
			paragraphs.clear();
			return copy;
		}
	}

	/**
	 * Runs test actions on the FX thread with a real editor.
	 */
	static abstract class FxEditorBase {
		void onEditor(String text, java.util.function.BiConsumer<Editor, SelectedBracketTracking> action) {
			assumeTrue(fxAvailable, "FX platform unavailable");

			AtomicReference<Throwable> error = new AtomicReference<>();
			CountDownLatch done = new CountDownLatch(1);
			Platform.runLater(() -> {
				Stage stage = new Stage();
				try {
					Editor editor = new Editor();
					SelectedBracketTracking tracking = new SelectedBracketTracking();
					editor.setSelectedBracketTracking(tracking);
					stage.setScene(new Scene(editor, 400, 1000));
					stage.show();
					editor.setText(text);
					editor.applyCss();
					editor.layout();
					action.accept(editor, tracking);
				} catch (Throwable t) {
					error.set(t);
				} finally {
					stage.hide();
					done.countDown();
				}
			});

			try {
				assertTrue(done.await(30, TimeUnit.SECONDS), "FX task timed out");
			} catch (InterruptedException e) {
				throw new IllegalStateException(e);
			}
			Throwable t = error.get();
			if (t instanceof RuntimeException re) throw re;
			if (t instanceof Error err) throw err;
			if (t != null) throw new IllegalStateException(t);
		}
	}

	private static boolean fxAvailable;

	@BeforeAll
	static void startFx() {
		try {
			CountDownLatch started = new CountDownLatch(1);
			Platform.startup(started::countDown);
			fxAvailable = started.await(10, TimeUnit.SECONDS);
		} catch (IllegalStateException e) {
			fxAvailable = true; // already running
		} catch (Throwable ignored) {
			fxAvailable = false;
		}
	}
}
