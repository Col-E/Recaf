package software.coley.recaf.ui.control.richtext.linegraphics;

import jakarta.annotation.Nonnull;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import org.fxmisc.richtext.CodeArea;
import org.reactfx.Subscription;
import software.coley.recaf.ui.control.richtext.Editor;

import java.util.Arrays;

/**
 * Graphic factory to draw line numbers.
 *
 * @author Matt Coley
 */
public class LineNumberFactory extends AbstractLineGraphicFactory {
	private static final int CACHE_SIZE = 1024;
	private static final int[] POWERS_OF_TEN = {
			10, 100, 1_000, 10_000, 100_000, 1_000_000, 10_000_000, 100_000_000, 1_000_000_000
	};
	// Padded text of line numbers, indexed by line - 1. Entries are only reused when their width matches.
	private final String[] cache = new String[CACHE_SIZE];
	private CodeArea codeArea;
	private Subscription lineCountWatch;
	// Digit width of the gutter as of the last text change.
	private int digits;

	/**
	 * New line number factory.
	 */
	public LineNumberFactory() {
		super(P_LINE_NUMBERS);
	}

	@Override
	public void install(@Nonnull Editor editor) {
		codeArea = editor.getCodeArea();
		digits = computeDigits(codeArea.getParagraphs().size());

		// Visible gutter cells keep the width they were created with, so they are redrawn when the width changes.
		lineCountWatch = codeArea.plainTextChanges().subscribe(change -> {
			int newDigits = computeDigits(codeArea.getParagraphs().size());
			if (newDigits != digits) {
				digits = newDigits;
				editor.redrawParagraphGraphics();
			}
		});
	}

	@Override
	public void uninstall(@Nonnull Editor editor) {
		lineCountWatch.unsubscribe();
		lineCountWatch = null;
		codeArea = null;
	}

	@Override
	public void apply(@Nonnull LineContainer container, int paragraph) {
		if (codeArea == null) return;

		Label label = new Label(format(paragraph + 1, computeDigits(codeArea.getParagraphs().size())));
		HBox.setHgrow(label, Priority.ALWAYS);
		container.addHorizontal(label);
	}

	@Nonnull
	private String format(int line, int digits) {
		if (line > CACHE_SIZE)
			return pad(line, digits);

		String cached = cache[line - 1];
		if (cached == null || cached.length() != digits)
			cached = cache[line - 1] = pad(line, digits);

		return cached;
	}

	@Nonnull
	private static String pad(int line, int digits) {
		char[] chars = new char[digits];
		Arrays.fill(chars, ' ');
		for (int i = digits - 1; line > 0; i--) {
			chars[i] = (char) ('0' + line % 10);
			line /= 10;
		}
		return new String(chars);
	}

	private static int computeDigits(int size) {
		int digits = 1;
		for (int power : POWERS_OF_TEN) {
			if (size < power) break;
			digits++;
		}
		return digits;
	}
}
