package software.coley.recaf.ui.control.richtext.highlight;

import com.google.common.annotations.VisibleForTesting;
import jakarta.annotation.Nonnull;
import jakarta.annotation.Nullable;
import javafx.beans.value.ChangeListener;
import javafx.event.EventHandler;
import javafx.scene.control.IndexRange;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import org.fxmisc.richtext.CodeArea;
import org.fxmisc.richtext.model.PlainTextChange;
import org.fxmisc.richtext.model.StyleSpan;
import org.fxmisc.richtext.model.StyleSpans;
import org.fxmisc.richtext.model.StyleSpansBuilder;
import org.reactfx.EventStream;
import org.slf4j.Logger;
import software.coley.recaf.analytics.logging.Logging;
import software.coley.recaf.ui.control.richtext.Editor;
import software.coley.recaf.ui.control.richtext.EditorComponent;
import software.coley.recaf.util.IntRange;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * Applies same-word match highlights to editor style spans.
 *
 * @author Matt Coley
 */
public class SelectedWordHighlighting implements EditorComponent {
	private static final Logger logger = Logging.get(SelectedWordHighlighting.class);
	private static final String MATCH_STYLE_CLASS = "selected-word-match";
	private static final String OVERSIZED_SELECTION_PLACEHOLDER = " "; // Any whitespace char works as a placeholder
	private static final long NO_SCAN = -1;

	public static final int DEFAULT_MAX_MATCHES = 1_000;
	public static final int DEFAULT_MAX_MATCHES_PER_LINE = 50;
	public static final int DEFAULT_MAX_TEXT_LENGTH = 1_000_000;
	public static final int DEFAULT_MAX_SELECTED_WORD_LENGTH = 100;

	private final int maxMatches;
	private final int maxMatchesPerLine;
	private final int maxTextLength;
	private final int maxWordLength;
	private final Predicate<String> selectionBlacklist;
	private List<IntRange> matchRanges = Collections.emptyList();
	private List<IntRange> styledRanges = Collections.emptyList();
	private Editor editor;
	private CodeArea codeArea;
	private EventStream<PlainTextChange> textChangeRangeEventStream;
	private Consumer<PlainTextChange> textChangeRangeObserver;
	private EventStream<PlainTextChange> textChangeEventStream;
	private Consumer<PlainTextChange> textChangeObserver;
	private ChangeListener<IndexRange> selectionListener;
	private EventHandler<MouseEvent> mousePressedHandler;
	private EventHandler<MouseEvent> mouseReleasedHandler;
	private boolean mouseSelectionInProgress;
	private long textGeneration;
	private long scannedGeneration = NO_SCAN;
	private String scannedWord;

	/**
	 * New highlighter with default match limits.
	 */
	public SelectedWordHighlighting() {
		this(DEFAULT_MAX_MATCHES, DEFAULT_MAX_MATCHES_PER_LINE, DEFAULT_MAX_TEXT_LENGTH, DEFAULT_MAX_SELECTED_WORD_LENGTH, Collections.emptySet());
	}

	/**
	 * New highlighter with the given match limits.
	 *
	 * @param maxMatches
	 * 		Max match count to allow.
	 * @param maxMatchesPerLine
	 * 		Max match count per line to allow.
	 */
	public SelectedWordHighlighting(int maxMatches, int maxMatchesPerLine) {
		this(maxMatches, maxMatchesPerLine, DEFAULT_MAX_TEXT_LENGTH, DEFAULT_MAX_SELECTED_WORD_LENGTH, Collections.emptySet());
	}

	/**
	 * New highlighter with the given selection blacklist and default match limits.
	 *
	 * @param selectionBlacklist
	 * 		Words to exclude from selected-word highlighting.
	 */
	public SelectedWordHighlighting(@Nonnull Collection<String> selectionBlacklist) {
		this(DEFAULT_MAX_MATCHES, DEFAULT_MAX_MATCHES_PER_LINE, DEFAULT_MAX_TEXT_LENGTH, DEFAULT_MAX_SELECTED_WORD_LENGTH, selectionBlacklist);
	}

	/**
	 * New highlighter with the given match limits and selection blacklist.
	 *
	 * @param maxMatches
	 * 		Max match count to allow.
	 * @param maxMatchesPerLine
	 * 		Max match count per line to allow.
	 * @param maxTextLength
	 * 		Max text length to allow for highlighting.
	 * @param maxWordLength
	 * 		Max word length to allow for highlighting.
	 * @param selectionBlacklist
	 * 		Words to exclude from selected-word highlighting.
	 */
	public SelectedWordHighlighting(int maxMatches, int maxMatchesPerLine,
	                                int maxTextLength, int maxWordLength,
	                                @Nonnull Collection<String> selectionBlacklist) {
		this(maxMatches, maxMatchesPerLine, DEFAULT_MAX_TEXT_LENGTH, DEFAULT_MAX_SELECTED_WORD_LENGTH, toBlacklistPredicate(selectionBlacklist));
	}

	/**
	 * New highlighter with the given selection blacklist predicate and default match limits.
	 *
	 * @param selectionBlacklist
	 * 		Predicate returning {@code true} for words to exclude from selected-word highlighting.
	 */
	public SelectedWordHighlighting(@Nonnull Predicate<String> selectionBlacklist) {
		this(DEFAULT_MAX_MATCHES, DEFAULT_MAX_MATCHES_PER_LINE, DEFAULT_MAX_TEXT_LENGTH, DEFAULT_MAX_SELECTED_WORD_LENGTH, selectionBlacklist);
	}

	/**
	 * New highlighter with the given match limits and selection blacklist predicate.
	 *
	 * @param maxMatches
	 * 		Max match count to allow.
	 * @param maxMatchesPerLine
	 * 		Max match count per line to allow.
	 * @param maxTextLength
	 * 		Max text length to allow for highlighting.
	 * @param maxWordLength
	 * 		Max word length to allow for highlighting.
	 * @param selectionBlacklist
	 * 		Predicate returning {@code true} for words to exclude from selected-word highlighting.
	 */
	public SelectedWordHighlighting(int maxMatches, int maxMatchesPerLine,
	                                int maxTextLength, int maxWordLength,
	                                @Nonnull Predicate<String> selectionBlacklist) {
		this.maxMatches = maxMatches;
		this.maxMatchesPerLine = maxMatchesPerLine;
		this.maxTextLength = maxTextLength;
		this.maxWordLength = maxWordLength;
		this.selectionBlacklist = selectionBlacklist;
	}

	@Override
	public void install(@Nonnull Editor editor) {
		// Skip if already installed on this editor.
		if (this.editor == editor)
			return;

		// Uninstall from any previous editor.
		if (this.editor != null)
			uninstall(this.editor);

		// Record the editor we're installed to.
		this.editor = editor;
		codeArea = editor.getCodeArea();

		// Register listeners to update highlights when the caret position or selection changes.
		// The caret is part of the selection, so this also fires for every caret move.
		selectionListener = (ob, old, cur) -> {
			if (!editor.isTyping())
				refreshSelectedWordHighlights();
		};
		codeArea.selectionProperty().addListener(selectionListener);

		// Restyling while RichTextFX is processing a mouse selection can reset the drag anchor.
		mousePressedHandler = event -> {
			if (event.getButton() == MouseButton.PRIMARY)
				mouseSelectionInProgress = true;
		};
		mouseReleasedHandler = event -> {
			if (event.getButton() == MouseButton.PRIMARY) {
				mouseSelectionInProgress = false;
				refreshSelectedWordHighlights();
			}
		};
		codeArea.addEventFilter(MouseEvent.MOUSE_PRESSED, mousePressedHandler);
		codeArea.addEventHandler(MouseEvent.MOUSE_RELEASED, mouseReleasedHandler);
		textChangeRangeObserver = this::onTextChange;
		textChangeRangeEventStream = editor.getTextChangeEventStream();
		textChangeRangeEventStream.addObserver(textChangeRangeObserver);
		textChangeObserver = change -> updateSelectedWordHighlights();
		textChangeEventStream = editor.getTextChangeEventStream()
				.successionEnds(Duration.ofMillis(Editor.MEDIUM_DELAY_MS));
		textChangeEventStream.addObserver(textChangeObserver);

		// Do an initial scan to highlight any pre-existing selected word.
		matchRanges = scanEditorMatches(getEditorWord());
		styledRanges = matchRanges;
	}

	@Override
	public void uninstall(@Nonnull Editor editor) {
		if (this.editor != editor)
			return;

		// Remove any existing match styling from the editor.
		List<IntRange> styledRanges = this.styledRanges;
		matchRanges = Collections.emptyList();
		this.styledRanges = Collections.emptyList();
		restyleSelectedWordHighlights(styledRanges);

		// Unregister listeners.
		if (textChangeRangeEventStream != null && textChangeRangeObserver != null)
			textChangeRangeEventStream.removeObserver(textChangeRangeObserver);
		if (textChangeEventStream != null && textChangeObserver != null)
			textChangeEventStream.removeObserver(textChangeObserver);
		if (codeArea != null && selectionListener != null)
			codeArea.selectionProperty().removeListener(selectionListener);
		if (codeArea != null && mousePressedHandler != null)
			codeArea.removeEventFilter(MouseEvent.MOUSE_PRESSED, mousePressedHandler);
		if (codeArea != null && mouseReleasedHandler != null)
			codeArea.removeEventHandler(MouseEvent.MOUSE_RELEASED, mouseReleasedHandler);
		textChangeRangeEventStream = null;
		textChangeRangeObserver = null;
		textChangeEventStream = null;
		textChangeObserver = null;
		selectionListener = null;
		mousePressedHandler = null;
		mouseReleasedHandler = null;
		mouseSelectionInProgress = false;
		scannedGeneration = NO_SCAN;
		scannedWord = null;

		// Clear out references to the editor.
		codeArea = null;
		this.editor = null;
	}

	/**
	 * @param text
	 * 		Current editor text.
	 * @param selectedText
	 * 		Current selected text.
	 * @param caret
	 * 		Current caret position.
	 *
	 * @return {@code true} when match ranges changed.
	 */
	public boolean refresh(@Nonnull String text, @Nullable String selectedText, int caret) {
		return !refreshAndGetAffectedRanges(text, selectedText, caret).isEmpty();
	}

	/**
	 * @param text
	 * 		Current editor text.
	 * @param selectedText
	 * 		Current selected text.
	 * @param caret
	 * 		Current caret position.
	 *
	 * @return Ranges that either had or now have selected-word match styling.
	 */
	@Nonnull
	public List<IntRange> refreshAndGetAffectedRanges(@Nonnull String text, @Nullable String selectedText, int caret) {
		scannedGeneration = NO_SCAN;
		return applyMatchRanges(findMatchRanges(text, selectedText, caret));
	}

	/**
	 * @param updatedRanges
	 * 		New match ranges.
	 *
	 * @return Ranges that either had or now have selected-word match styling.
	 */
	@Nonnull
	private List<IntRange> applyMatchRanges(@Nonnull List<IntRange> updatedRanges) {
		if (matchRanges.equals(updatedRanges) && styledRanges.equals(updatedRanges))
			return Collections.emptyList();

		List<IntRange> affectedRanges = mergeRanges(styledRanges, updatedRanges);
		matchRanges = updatedRanges;
		styledRanges = updatedRanges;
		return affectedRanges;
	}

	/**
	 * @param spans
	 * 		Original style spans.
	 *
	 * @return Style spans without the selected-word match styling.
	 */
	@Nonnull
	public StyleSpans<Collection<String>> removeHighlightStyle(@Nonnull StyleSpans<Collection<String>> spans) {
		StyleSpansBuilder<Collection<String>> builder = new StyleSpansBuilder<>();
		boolean changed = false;
		for (StyleSpan<Collection<String>> span : spans) {
			Collection<String> style = span.getStyle();
			if (style.contains(MATCH_STYLE_CLASS)) {
				List<String> reducedStyles = new ArrayList<>(style);
				reducedStyles.remove(MATCH_STYLE_CLASS);
				builder.add(reducedStyles, span.getLength());
				changed = true;
			} else {
				builder.add(style, span.getLength());
			}
		}
		if (!changed)
			return spans;
		return builder.create();
	}

	/**
	 * @param text
	 * 		Current editor text.
	 * @param selectedText
	 * 		Current selected text.
	 * @param caret
	 * 		Current caret position.
	 */
	public void updateMatches(@Nonnull String text, @Nullable String selectedText, int caret) {
		scannedGeneration = NO_SCAN;
		matchRanges = findMatchRanges(text, selectedText, caret);
		styledRanges = matchRanges;
	}

	/**
	 * @param text
	 * 		Current editor text.
	 * @param selectedText
	 * 		Current selected text.
	 * @param caret
	 * 		Current caret position.
	 *
	 * @return Ranges that either had or now have selected-word match styling.
	 */
	@Nonnull
	public List<IntRange> updateMatchesAndGetAffectedRanges(@Nonnull String text, @Nullable String selectedText, int caret) {
		return refreshAndGetAffectedRanges(text, selectedText, caret);
	}

	/**
	 * @param from
	 * 		Absolute offset where the spans begin.
	 * @param spans
	 * 		Original style spans.
	 *
	 * @return Style spans with selected-word match styling appended where applicable.
	 */
	@Nonnull
	public StyleSpans<Collection<String>> apply(int from, @Nonnull StyleSpans<Collection<String>> spans) {
		if (matchRanges.isEmpty())
			return spans;

		// Check if we have any overlapping ranges with the given spans.
		// If not, we can skip the work of building new spans.
		int to = from + spans.length();
		List<IntRange> overlappingRanges = new ArrayList<>();
		for (IntRange range : matchRanges) {
			if (range.end() <= from)
				continue;
			if (range.start() >= to)
				break;
			overlappingRanges.add(range);
		}
		if (overlappingRanges.isEmpty())
			return spans;

		// Build new spans with the match style applied to overlapping ranges.
		StyleSpansBuilder<Collection<String>> builder = new StyleSpansBuilder<>();
		int absolutePosition = from;
		int rangeIndex = 0;
		for (StyleSpan<Collection<String>> span : spans) {
			int spanStart = absolutePosition;
			int spanEnd = spanStart + span.getLength();
			int cursor = spanStart;

			// Move forward to the first overlapping range that is relevant to this span.
			while (rangeIndex < overlappingRanges.size() && overlappingRanges.get(rangeIndex).end() <= cursor)
				rangeIndex++;

			// For each overlapping range, apply the match style to the overlapping portion of the span.
			int localRangeIndex = rangeIndex;
			while (localRangeIndex < overlappingRanges.size()) {
				IntRange range = overlappingRanges.get(localRangeIndex);
				if (range.start() >= spanEnd)
					break;

				// If the range starts after the cursor, add the original style up to the start of the range.
				int highlightStart = Math.max(cursor, range.start());
				if (cursor < highlightStart)
					builder.add(span.getStyle(), highlightStart - cursor);

				// Add the match style for the overlapping portion of the range.
				int highlightEnd = Math.min(spanEnd, range.end());
				builder.add(withHighlightStyle(span.getStyle()), highlightEnd - highlightStart);
				cursor = highlightEnd;

				if (range.end() <= cursor)
					localRangeIndex++;
				else
					break;
			}

			// Fill any remaining portion of the span with the original style.
			if (cursor < spanEnd)
				builder.add(span.getStyle(), spanEnd - cursor);

			// Update the absolute position and range index for the next span.
			absolutePosition = spanEnd;
			rangeIndex = localRangeIndex;
		}
		return builder.create();
	}

	/**
	 * @return Selected text, or a non-word placeholder for oversized selections.
	 */
	@Nonnull
	private String getCurrentSelectedText() {
		if (codeArea.getSelection().getLength() > maxWordLength)
			return OVERSIZED_SELECTION_PLACEHOLDER;
		return codeArea.getSelectedText();
	}

	/**
	 * Restyle any affected ranges due to a change in the selected word or caret position.
	 */
	private void refreshSelectedWordHighlights() {
		if (editor == null || codeArea == null || editor.isTyping() || mouseSelectionInProgress)
			return;
		rescanSelectedWord();
	}

	/**
	 * Restyle any affected ranges due to a change in the selected word or caret position after a text change event.
	 */
	private void updateSelectedWordHighlights() {
		if (editor == null || codeArea == null || mouseSelectionInProgress)
			return;
		rescanSelectedWord();
	}

	/**
	 * Restyles the editor when the selected word differs from the one last scanned, or the text has changed since.
	 */
	private void rescanSelectedWord() {
		String word = getEditorWord();
		if (scannedGeneration == textGeneration && Objects.equals(word, scannedWord))
			return;

		restyleSelectedWordHighlights(applyMatchRanges(scanEditorMatches(word)));
	}

	/**
	 * @param word
	 * 		Word to find, or {@code null} for none.
	 *
	 * @return Ranges of the word in the editor text.
	 */
	@Nonnull
	private List<IntRange> scanEditorMatches(@Nullable String word) {
		scannedGeneration = textGeneration;
		scannedWord = word;
		if (word == null || editor.getTextLength() > maxTextLength)
			return Collections.emptyList();
		return findWordMatchRanges(editor.getText(), word);
	}

	/**
	 * @return The selected word, or the word at the caret when nothing is selected.
	 */
	@Nullable
	private String getEditorWord() {
		String selectedText = getCurrentSelectedText();
		if (!selectedText.isEmpty())
			return getSelectionWord(selectedText);

		// A word longer than the max is rejected, so a window that is a little wider than that is enough to find it.
		int caret = codeArea.getCaretPosition();
		int start = Math.max(0, caret - maxWordLength - 1);
		int end = Math.min(codeArea.getLength(), caret + maxWordLength + 1);
		return getCaretWord(codeArea.getText(start, end), caret - start);
	}

	/**
	 * Advance cached ranges immediately as the document changes, before any delayed style updates can use their offsets.
	 *
	 * @param change
	 * 		Text change to apply to the cached ranges.
	 */
	@VisibleForTesting
	void onTextChange(@Nonnull PlainTextChange change) {
		textGeneration++;
		matchRanges = mapRangesThroughTextChange(matchRanges, change);
		styledRanges = withTextChangeRange(styledRanges, change);
	}

	/**
	 * Trigger restyle over the given ranges via {@link Editor#setStyleSpans(int, StyleSpans)}.
	 *
	 * @param ranges
	 * 		Ranges to restyle.
	 */
	private void restyleSelectedWordHighlights(@Nonnull List<IntRange> ranges) {
		if (ranges.isEmpty() || editor == null || codeArea == null)
			return;

		int textLength = editor.getTextLength();
		for (IntRange range : ranges) {
			int start = Math.max(0, Math.min(range.start(), textLength));
			int end = Math.max(start, Math.min(range.end(), textLength));
			if (start == end)
				continue;

			StyleSpans<Collection<String>> spans = codeArea.getStyleSpans(start, end);
			editor.setStyleSpans(start, removeHighlightStyle(spans));
		}
	}

	@Nullable
	private String getSelectedWord(@Nonnull String text, @Nullable String selectedText, int caret) {
		if (selectedText != null && !selectedText.isEmpty())
			return getSelectionWord(selectedText);
		return getCaretWord(text, caret);
	}

	@Nullable
	private String getSelectionWord(@Nonnull String selectedText) {
		if (selectedText.length() > maxWordLength || !isSelectedWord(selectedText))
			return null;
		return selectedText;
	}

	@Nullable
	private String getCaretWord(@Nonnull String text, int caret) {
		if (text.isEmpty())
			return null;

		// The caret may be at the end of a word, so also check the character before it.
		int seed = -1;
		if (caret < text.length() && isWordChar(text.charAt(caret))) {
			seed = caret;
		} else if (caret > 0 && isWordChar(text.charAt(caret - 1))) {
			seed = caret - 1;
		}
		if (seed < 0)
			return null;

		int start = seed;
		while (start > 0 && isWordChar(text.charAt(start - 1))) {
			if (seed - start + 2 > maxWordLength)
				return null;
			start--;
		}

		int end = seed + 1;
		while (end < text.length() && isWordChar(text.charAt(end))) {
			if (end - start >= maxWordLength)
				return null;
			end++;
		}

		return text.substring(start, end);
	}

	@Nonnull
	private List<IntRange> findMatchRanges(@Nonnull String text, @Nullable String selectedText, int caret) {
		return findWordMatchRanges(text, getSelectedWord(text, selectedText, caret));
	}

	@Nonnull
	private List<IntRange> findWordMatchRanges(@Nonnull String text, @Nullable String selectedWord) {
		// Skip if there's too much text, and highlighting would be slow.
		if (text.length() > maxTextLength)
			return Collections.emptyList();

		if (selectedWord == null || text.isEmpty() || selectionBlacklist.test(selectedWord))
			return Collections.emptyList();

		// Knuth–Morris–Pratt (KMP) substring search to find all matches of the selected word in the text.
		List<IntRange> matches = new ArrayList<>();
		int wordLength = selectedWord.length();
		int maxMatchesLocal = maxMatches;
		int maxMatchesPerLineLocal = maxMatchesPerLine;
		int currentLine = 0;
		int lineMatchCount = 0;
		int matchedLength = 0;
		int[] prefixLengths = createPrefixLengths(selectedWord);
		for (int i = 0; i < text.length(); i++) {
			char c = text.charAt(i);
			if (c == '\n') {
				currentLine++;
				lineMatchCount = 0;
			}

			while (matchedLength > 0 && c != selectedWord.charAt(matchedLength))
				matchedLength = prefixLengths[matchedLength - 1];
			if (c == selectedWord.charAt(matchedLength))
				matchedLength++;

			if (matchedLength == wordLength) {
				int end = i + 1;
				int start = end - wordLength;
				if (isWordBoundary(text, start - 1) && isWordBoundary(text, end)) {
					matches.add(new IntRange(start, end));
					lineMatchCount++;

					// Prevent bogus inputs from emitting an overly complex match collection.
					if (matches.size() > maxMatchesLocal) {
						logger.warn("Skipping selected-word highlighting, max is {}", maxMatchesLocal);
						return Collections.emptyList();
					}

					// As with syntax highlighting, many matches on one long line are more expensive to render than the same
					// count split across many vertically virtualized lines.
					if (lineMatchCount > maxMatchesPerLineLocal) {
						logger.warn("Skipping selected-word highlighting on line {}, max-per-line is {}",
								currentLine + 1, maxMatchesPerLineLocal);
						return Collections.emptyList();
					}
				}

				matchedLength = prefixLengths[matchedLength - 1];
			}
		}
		return matches;
	}

	@Nonnull
	private static int[] createPrefixLengths(@Nonnull String word) {
		int[] prefixLengths = new int[word.length()];
		int prefixLength = 0;
		for (int i = 1; i < word.length(); ) {
			if (word.charAt(i) == word.charAt(prefixLength)) {
				prefixLengths[i++] = ++prefixLength;
			} else if (prefixLength > 0) {
				prefixLength = prefixLengths[prefixLength - 1];
			} else {
				prefixLengths[i++] = 0;
			}
		}
		return prefixLengths;
	}

	@Nonnull
	private static List<IntRange> withTextChangeRange(@Nonnull List<IntRange> ranges, @Nonnull PlainTextChange change) {
		List<IntRange> affectedRanges = mapRangesThroughTextChange(ranges, change);
		int changeStart = change.getPosition();
		int insertionEnd = change.getInsertionEnd();
		if (changeStart < insertionEnd) {
			IntRange insertedRange = new IntRange(changeStart, insertionEnd);
			affectedRanges = mergeRanges(affectedRanges, Collections.singletonList(insertedRange));
		}
		return affectedRanges;
	}

	@Nonnull
	private static List<IntRange> mapRangesThroughTextChange(@Nonnull List<IntRange> ranges, @Nonnull PlainTextChange change) {
		if (ranges.isEmpty())
			return ranges;

		int changeStart = change.getPosition();
		int removalEnd = change.getRemovalEnd();
		int insertionEnd = change.getInsertionEnd();
		int delta = insertionEnd - removalEnd;

		// Map ranges through the text change, adjusting their offsets based on the change's position and length.
		List<IntRange> mappedRanges = new ArrayList<>(ranges.size() + 1);
		for (IntRange range : ranges) {
			if (range.start() < changeStart) {
				int prefixEnd = Math.min(range.end(), changeStart);
				if (range.start() < prefixEnd)
					mappedRanges.add(new IntRange(range.start(), prefixEnd));
			}
			if (range.end() > removalEnd) {
				int suffixStart = Math.max(range.start(), removalEnd) + delta;
				int suffixEnd = range.end() + delta;
				if (suffixStart < suffixEnd)
					mappedRanges.add(new IntRange(suffixStart, suffixEnd));
			}
		}
		return mappedRanges;
	}

	@Nonnull
	private static Collection<String> withHighlightStyle(@Nonnull Collection<String> existingStyles) {
		if (existingStyles.contains(MATCH_STYLE_CLASS))
			return existingStyles;

		List<String> newStyles = new ArrayList<>(existingStyles.size() + 1);
		newStyles.addAll(existingStyles);
		newStyles.add(MATCH_STYLE_CLASS);
		return newStyles;
	}

	@Nonnull
	private static List<IntRange> mergeRanges(@Nonnull List<IntRange> oldRanges, @Nonnull List<IntRange> newRanges) {
		if (oldRanges.isEmpty())
			return newRanges;
		if (newRanges.isEmpty())
			return oldRanges;

		List<IntRange> allRanges = new ArrayList<>(oldRanges.size() + newRanges.size());
		allRanges.addAll(oldRanges);
		allRanges.addAll(newRanges);
		Collections.sort(allRanges);

		List<IntRange> mergedRanges = new ArrayList<>(allRanges.size());
		IntRange current = allRanges.getFirst();
		for (int i = 1; i < allRanges.size(); i++) {
			IntRange next = allRanges.get(i);
			if (next.start() <= current.end()) {
				current = new IntRange(current.start(), Math.max(current.end(), next.end()));
			} else {
				mergedRanges.add(current);
				current = next;
			}
		}
		mergedRanges.add(current);
		return mergedRanges;
	}

	private static boolean isSelectedWord(@Nullable String text) {
		if (text == null || text.isBlank())
			return false;
		for (int i = 0; i < text.length(); i++) {
			if (!isWordChar(text.charAt(i)))
				return false;
		}
		return true;
	}

	private static boolean isWordBoundary(@Nonnull String text, int index) {
		return index < 0 || index >= text.length() || !isWordChar(text.charAt(index));
	}

	private static boolean isWordChar(char c) {
		return Character.isJavaIdentifierPart(c);
	}

	@Nonnull
	private static Predicate<String> toBlacklistPredicate(@Nonnull Collection<String> selectionBlacklist) {
		Set<String> snapshot = Set.copyOf(selectionBlacklist);
		return snapshot::contains;
	}
}
