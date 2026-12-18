package software.coley.recaf.services.cell.context;

import javafx.scene.control.ContextMenu;
import javafx.scene.control.Menu;
import javafx.scene.control.MenuItem;
import org.junit.jupiter.api.Test;
import software.coley.recaf.info.AndroidClassInfo;
import software.coley.recaf.info.JvmClassInfo;
import software.coley.recaf.services.cell.icon.IconProviderService;
import software.coley.recaf.services.cell.text.TextProviderService;
import software.coley.recaf.services.navigation.Actions;
import software.coley.recaf.test.TestClassUtils;
import software.coley.recaf.ui.BaseFxTest;
import software.coley.recaf.workspace.model.Workspace;
import software.coley.recaf.workspace.model.bundle.AndroidClassBundle;
import software.coley.recaf.workspace.model.bundle.BasicAndroidClassBundle;
import software.coley.recaf.workspace.model.bundle.BasicJvmClassBundle;
import software.coley.recaf.workspace.model.bundle.JvmClassBundle;
import software.coley.recaf.workspace.model.resource.WorkspaceResource;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Tests for visibility of the replace-class-file menu entry.
 */
class ReplaceClassMenuTest extends BaseFxTest {
	private static final String REPLACE_CLASS_ID = "menu.edit.replace-class";

	@Test
	void jvmDeclarationMenuIncludesReplaceClass() {
		TestServices services = createServices();
		JvmClassInfo info = TestClassUtils.createEmptyClass("com/example/Target");
		BasicJvmClassBundle bundle = TestClassUtils.fromClasses(info);
		Workspace workspace = TestClassUtils.fromBundle(bundle);
		WorkspaceResource resource = workspace.getPrimaryResource();

		runOnFx(() -> {
			ContextMenu menu = services.factory().getJvmClassInfoContextMenuProvider(
					ContextSource.DECLARATION, workspace, resource, bundle, info).makeMenu();

			assertTrue(hasMenuItem(menu.getItems(), REPLACE_CLASS_ID),
					"Expected replace-class menu item in JVM declaration menu");
		});
	}

	@Test
	void jvmReferenceMenuDoesNotIncludeReplaceClass() {
		TestServices services = createServices();
		JvmClassInfo info = TestClassUtils.createEmptyClass("com/example/Target");
		BasicJvmClassBundle bundle = TestClassUtils.fromClasses(info);
		Workspace workspace = TestClassUtils.fromBundle(bundle);
		WorkspaceResource resource = workspace.getPrimaryResource();

		runOnFx(() -> {
			ContextMenu menu = services.factory().getJvmClassInfoContextMenuProvider(
					ContextSource.REFERENCE, workspace, resource, bundle, info).makeMenu();

			assertFalse(hasMenuItem(menu.getItems(), REPLACE_CLASS_ID),
					"Did not expect replace-class menu item in JVM reference menu");
		});
	}

	@Test
	void androidClassMenuDoesNotIncludeReplaceClass() {
		TestServices services = createServices();
		AndroidClassInfo info = mock(AndroidClassInfo.class);
		when(info.isJvmClass()).thenReturn(false);
		when(info.isAndroidClass()).thenReturn(true);
		when(info.asAndroidClass()).thenReturn(info);
		when(info.getName()).thenReturn("Lcom/example/Target;");
		BasicAndroidClassBundle bundle = new BasicAndroidClassBundle();
		bundle.initialPut(info);
		Workspace workspace = TestClassUtils.fromBundle(bundle);
		WorkspaceResource resource = workspace.getPrimaryResource();

		runOnFx(() -> {
			ContextMenu menu = services.factory().getAndroidClassInfoContextMenuProvider(
					ContextSource.DECLARATION, workspace, resource, bundle, info).makeMenu();

			assertFalse(hasMenuItem(menu.getItems(), REPLACE_CLASS_ID),
					"Did not expect replace-class menu item in Android class menu");
		});
	}

	private static TestServices createServices() {
		TextProviderService textService = mock(TextProviderService.class);
		when(textService.getClassInfoTextProvider(any(), any(), any(), any())).thenReturn(() -> "TestClass");
		when(textService.getJvmClassInfoTextProvider(any(), any(), any(), any())).thenReturn(() -> "TestClass");
		when(textService.getAndroidClassInfoTextProvider(any(), any(), any(), any())).thenReturn(() -> "TestClass");
		IconProviderService iconService = mock(IconProviderService.class);
		when(iconService.getJvmClassInfoIconProvider(any(), any(), any(JvmClassBundle.class), any(JvmClassInfo.class)))
				.thenReturn(() -> null);
		when(iconService.getAndroidClassInfoIconProvider(any(), any(), any(AndroidClassBundle.class), any(AndroidClassInfo.class)))
				.thenReturn(() -> null);
		Actions actions = mock(Actions.class);
		return new TestServices(new BasicClassContextMenuProviderFactory(textService, iconService, actions));
	}

	private static boolean hasMenuItem(List<MenuItem> items, String id) {
		for (MenuItem item : items) {
			if (id.equals(item.getId()))
				return true;
			if (item instanceof Menu menu && hasMenuItem(menu.getItems(), id))
				return true;
		}
		return false;
	}

	private record TestServices(BasicClassContextMenuProviderFactory factory) {
	}
}
