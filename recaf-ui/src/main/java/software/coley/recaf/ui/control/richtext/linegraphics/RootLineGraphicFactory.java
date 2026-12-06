package software.coley.recaf.ui.control.richtext.linegraphics;

import jakarta.annotation.Nonnull;
import javafx.scene.Node;
import javafx.scene.layout.BorderPane;
import software.coley.recaf.ui.control.richtext.Editor;
import software.coley.recaf.ui.control.richtext.bracket.BracketMatchGraphicFactory;
import software.coley.recaf.ui.control.richtext.problem.ProblemGutterGraphicFactory;
import software.coley.recaf.ui.control.richtext.problem.ProblemSquiggleGraphicFactory;

import java.util.SortedSet;
import java.util.TreeSet;
import java.util.function.IntFunction;

/**
 * Graphic factory for {@link Editor}.
 * <br>
 * Handles registration and display of additional {@link LineGraphicFactory} instances in a consistent manner.
 *
 * @author Matt Coley
 */
public class RootLineGraphicFactory extends AbstractLineGraphicFactory implements IntFunction<Node> {
	private final SortedSet<LineGraphicFactory> factories = new TreeSet<>();
	private final Editor editor;

	/**
	 * @param editor
	 * 		Base editor to work off of.
	 */
	public RootLineGraphicFactory(@Nonnull Editor editor) {
		super(-1);
		this.editor = editor;
		addLineGraphicFactory(new LineNumberFactory());
	}

	/**
	 * Adds the default graphic factories used for editor displays when the content is code.
	 */
	public void addDefaultCodeGraphicFactories() {
		addLineGraphicFactories(
				new BracketMatchGraphicFactory(),
				new ProblemGutterGraphicFactory(),
				new ProblemSquiggleGraphicFactory()
		);
	}

	/**
	 * Adds the given factories.
	 *
	 * @param factories
	 * 		Graphic factories to add.
	 */
	public void addLineGraphicFactories(LineGraphicFactory... factories) {
		for (LineGraphicFactory factory : factories)
			addLineGraphicFactory(factory);
	}

	/**
	 * Adds the given factory.
	 *
	 * @param factory
	 * 		Graphic factory to add.
	 */
	public void addLineGraphicFactory(@Nonnull LineGraphicFactory factory) {
		factories.add(factory);
		factory.install(editor);
	}

	/**
	 * @param factory
	 * 		Graphic factory to remove.
	 *
	 * @return {@code true} when removed. {@code false} when did not exist.
	 */
	public boolean removeLineGraphicFactory(@Nonnull LineGraphicFactory factory) {
		if (factories.remove(factory)) {
			factory.uninstall(editor);
			return true;
		}
		return false;
	}

	@Override
	public void apply(@Nonnull LineContainer container, int paragraph) {
		// no-op, this method is implemented by line-graphic factory children.
	}

	@Override
	public Node apply(int paragraph) {
		// Skip graphics that would otherwise paint over folded lines
		if (editor.isParagraphFolded(paragraph)) {
			Node empty = new BorderPane();
			empty.setVisible(false);
			empty.setManaged(false);
			return empty;
		}

		// Add all sub-factories in sorted order.
		LineContainer lineContainer = new LineContainer();
		for (LineGraphicFactory factory : factories)
			factory.apply(lineContainer, paragraph);

		// The padded content sizes the container, so the 'lineno' background fills the gutter cell.
		// No cursor is set here, as a cursor on this node replaces the editor's TEXT cursor even where nothing shows.
		lineContainer.getStyleClass().add("lineno");
		return lineContainer;
	}

	@Override
	public void install(@Nonnull Editor editor) {
		// no-op
	}

	@Override
	public void uninstall(@Nonnull Editor editor) {
		throw new IllegalArgumentException("The root line graphic factory should never be uninstalled!");
	}
}
