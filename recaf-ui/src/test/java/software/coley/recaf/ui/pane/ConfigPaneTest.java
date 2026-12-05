package software.coley.recaf.ui.pane;

import jakarta.annotation.Nonnull;
import javafx.application.Platform;
import javafx.geometry.Bounds;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TitledPane;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import software.coley.recaf.config.ConfigContainer;
import software.coley.recaf.config.ConfigValue;
import software.coley.recaf.services.config.ConfigComponentFactory;
import software.coley.recaf.services.config.ConfigComponentManager;
import software.coley.recaf.services.config.ConfigIconManager;
import software.coley.recaf.services.config.ConfigManager;
import software.coley.recaf.services.decompile.DecompilerManagerConfig;
import software.coley.recaf.services.decompile.cfr.CfrConfig;
import software.coley.recaf.test.TestBase;
import software.coley.recaf.util.Lang;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Tests for {@link ConfigPane}.
 */
class ConfigPaneTest extends TestBase {
	private static boolean fxAvailable;

	@BeforeAll
	static void startFx() {
		Lang.initialize();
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

	@Test
	void testDecompilerImplementationsCollapsedByDefault() {
		onConfigPane(pane -> {
			assertFalse(findPage(pane, recaf.get(CfrConfig.class)).isExpanded());
			assertTrue(findPage(pane, recaf.get(DecompilerManagerConfig.class)).isExpanded());
		});
	}

	@Test
	void testSelectPageScrollsToSection() {
		onConfigPane(pane -> {
			ConfigContainer container = recaf.get(CfrConfig.class);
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

	private static void onConfigPane(@Nonnull Consumer<ConfigPane> action) {
		assumeTrue(fxAvailable, "FX platform unavailable");

		AtomicReference<Throwable> error = new AtomicReference<>();
		CountDownLatch done = new CountDownLatch(1);
		Platform.runLater(() -> {
			try {
				ConfigPane pane = new ConfigPane(recaf.get(ConfigManager.class), mockComponentManager(), mock(ConfigIconManager.class));
				new Scene(pane, 800, 400);
				pane.applyCss();
				pane.layout();
				action.accept(pane);
			} catch (Throwable t) {
				error.set(t);
			} finally {
				done.countDown();
			}
		});

		try {
			assertTrue(done.await(30, TimeUnit.SECONDS), "FX task timed out");
		} catch (InterruptedException e) {
			throw new IllegalStateException(e);
		}
		if (error.get() instanceof RuntimeException re) throw re;
		if (error.get() instanceof Error err) throw err;
		if (error.get() != null) throw new IllegalStateException(error.get());
	}
}
