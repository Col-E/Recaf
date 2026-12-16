package software.coley.recaf.ui.pane;

import jakarta.annotation.Nonnull;
import javafx.css.PseudoClass;
import javafx.geometry.Bounds;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Label;
import javafx.scene.control.Labeled;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TitledPane;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import software.coley.observables.ObservableBoolean;
import software.coley.recaf.config.BasicConfigContainer;
import software.coley.recaf.config.BasicConfigValue;
import software.coley.recaf.config.ConfigContainer;
import software.coley.recaf.config.ConfigValue;
import software.coley.recaf.services.config.ConfigComponentFactory;
import software.coley.recaf.services.config.ConfigComponentManager;
import software.coley.recaf.services.config.ConfigIconManager;
import software.coley.recaf.services.config.ConfigManager;
import software.coley.recaf.ui.BaseFxTest;
import software.coley.recaf.util.Lang;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static software.coley.recaf.config.ConfigGroups.SERVICE_DECOMPILE;
import static software.coley.recaf.config.ConfigGroups.SERVICE_DECOMPILE_IMPL;
import static software.coley.recaf.config.ConfigGroups.SERVICE_IO;

/**
 * Tests for {@link ConfigPane}.
 */
class ConfigPaneTest extends BaseFxTest {
	private static final ConfigContainer DECOMPILER_CONFIG = container(SERVICE_DECOMPILE, "decompiler");
	private static final ConfigContainer DECOMPILER_IMPL_CONFIG = container(SERVICE_DECOMPILE_IMPL, "impl-last");
	private static final List<ConfigContainer> CONTAINERS = new ArrayList<>();

	static {
		// Enough sections that the last one is below the viewport.
		CONTAINERS.add(DECOMPILER_CONFIG);
		for (int i = 0; i < 10; i++)
			CONTAINERS.add(container(SERVICE_IO, "io-" + i));
		CONTAINERS.add(DECOMPILER_IMPL_CONFIG);
	}

	@BeforeAll
	static void initLang() {
		Lang.initialize();
	}

	@Test
	void testDecompilerImplementationsCollapsedByDefault() {
		onConfigPane(pane -> {
			assertFalse(findPage(pane, DECOMPILER_IMPL_CONFIG).isExpanded());
			assertTrue(findPage(pane, DECOMPILER_CONFIG).isExpanded());
		});
	}

	@Test
	void testSelectPageScrollsToSection() {
		onConfigPane(pane -> {
			ConfigContainer container = DECOMPILER_IMPL_CONFIG;
			assertTrue(pane.selectPage(container));

			TitledPane page = findPage(pane, container);
			ScrollPane scroll = findScrollPane(page);
			assertTrue(page.isExpanded(), "Selected section should be expanded");
			assertTrue(scroll.getVvalue() > 0, "Content should be scrolled");

			Bounds viewport = scroll.localToScene(scroll.getLayoutBounds());
			double pageTop = page.localToScene(page.getLayoutBounds()).getMinY();
			assertTrue(pageTop >= viewport.getMinY() && pageTop < viewport.getMaxY(),
					"Section title should be visible in the viewport");
		});
	}

	@Test
	void testPagesAreBelowTheHeaderOfTheirGroup() {
		onConfigPane(pane -> {
			TitledPane page = findPage(pane, DECOMPILER_CONFIG);
			List<String> sections = page.getParent().getChildrenUnmodifiable().stream()
					.map(node -> ((Labeled) node).getText())
					.toList();
			int header = sections.indexOf(Lang.getBinding(SERVICE_DECOMPILE).get());
			assertTrue(header >= 0, "Group should have a header");
			assertEquals(List.of(
					page.getText(),
					Lang.getBinding(SERVICE_DECOMPILE_IMPL).get(),
					findPage(pane, DECOMPILER_IMPL_CONFIG).getText()
			), sections.subList(header + 1, header + 4));
		});
	}

	@Test
	void testOnlyTheLastSelectedPageIsHighlighted() {
		onConfigPane(pane -> {
			TitledPane first = findPage(pane, DECOMPILER_CONFIG);
			TitledPane second = findPage(pane, DECOMPILER_IMPL_CONFIG);
			assertFalse(isHighlighted(first), "Initial selection should not be highlighted");

			pane.selectPage(DECOMPILER_CONFIG);
			assertTrue(isHighlighted(first));

			pane.selectPage(DECOMPILER_IMPL_CONFIG);
			assertFalse(isHighlighted(first));
			assertTrue(isHighlighted(second));
		});
	}

	private static boolean isHighlighted(@Nonnull Node node) {
		return node.getPseudoClassStates().contains(PseudoClass.getPseudoClass("highlighted"));
	}

	@Nonnull
	private static TitledPane findPage(@Nonnull ConfigPane pane, @Nonnull ConfigContainer container) {
		String title = Lang.getBinding(container.getGroupAndId()).get();
		for (Node node : pane.lookupAll(".titled-pane"))
			if (node instanceof TitledPane page && title.equals(page.getText()))
				return page;
		throw new AssertionError("No section for: " + container.getGroupAndId());
	}

	@Nonnull
	private static ScrollPane findScrollPane(@Nonnull Node node) {
		Parent parent = node.getParent();
		while (parent != null && !(parent instanceof ScrollPane))
			parent = parent.getParent();
		assertNotNull(parent, "Section should be inside a scroll pane");
		return (ScrollPane) parent;
	}

	/**
	 * UI beans are not part of the test container, so editors are replaced with plain labels.
	 */
	@Nonnull
	@SuppressWarnings({"rawtypes", "unchecked"})
	private static ConfigComponentManager mockComponentManager() {
		ConfigComponentFactory factory = new ConfigComponentFactory(false) {
			@Nonnull
			@Override
			public Node create(@Nonnull ConfigContainer container, @Nonnull ConfigValue value) {
				return new Label(value.getId());
			}
		};
		ConfigComponentManager manager = mock(ConfigComponentManager.class);
		when(manager.getFactory(any(), any())).thenReturn(factory);
		return manager;
	}

	@Nonnull
	private static ConfigManager mockConfigManager() {
		ConfigManager manager = mock(ConfigManager.class);
		when(manager.getContainers()).thenReturn(CONTAINERS);
		return manager;
	}

	@Nonnull
	private static ConfigContainer container(@Nonnull String group, @Nonnull String id) {
		return new BasicConfigContainer(group, id) {
			{
				for (int i = 0; i < 5; i++)
					addValue(new BasicConfigValue<>("value-" + i, boolean.class, new ObservableBoolean(false)));
			}
		};
	}

	private static void onConfigPane(@Nonnull Consumer<ConfigPane> action) {
		runOnFx(() -> {
			ConfigPane pane = new ConfigPane(mockConfigManager(), mockComponentManager(), mock(ConfigIconManager.class));
			new Scene(pane, 800, 400);
			pane.applyCss();
			pane.layout();
			action.accept(pane);
		});
	}
}
