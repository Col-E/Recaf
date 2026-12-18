package software.coley.recaf.services.navigation;

import org.junit.jupiter.api.Test;
import org.objectweb.asm.Opcodes;
import software.coley.recaf.info.FileInfo;
import software.coley.recaf.info.JvmClassInfo;
import software.coley.recaf.info.properties.builtin.VersionedClassProperty;
import software.coley.recaf.services.navigation.Actions.ReplacementValidation;
import software.coley.recaf.test.TestClassUtils;
import software.coley.recaf.workspace.model.bundle.BasicJvmClassBundle;
import software.coley.recaf.workspace.model.bundle.BasicVersionedJvmClassBundle;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests for replacement class validation and bundle replacement behavior used by
 * {@link Actions#replaceClass(software.coley.recaf.workspace.model.Workspace,
 * software.coley.recaf.workspace.model.resource.WorkspaceResource,
 * software.coley.recaf.workspace.model.bundle.JvmClassBundle,
 * software.coley.recaf.info.JvmClassInfo)}.
 */
class ReplaceClassTest {
	private static final String TARGET_NAME = "com/example/Target";
	private static final String INNER_NAME = TARGET_NAME + "$Inner";
	private static final String OTHER_NAME = "com/example/Other";

	@Test
	void acceptsMatchingJvmClass() {
		JvmClassInfo replacement = TestClassUtils.createEmptyClass(TARGET_NAME);

		ReplacementValidation validation = Actions.validateReplacementClass(TARGET_NAME, replacement);

		assertEquals(ReplacementValidation.VALID, validation);
	}

	@Test
	void rejectsNonClassReplacement() {
		FileInfo replacement = TestClassUtils.createFile("Target.class", new byte[]{1, 2, 3});

		ReplacementValidation validation = Actions.validateReplacementClass(TARGET_NAME, replacement);

		assertEquals(ReplacementValidation.NOT_A_CLASS, validation);
	}

	@Test
	void rejectsMismatchedClassName() {
		JvmClassInfo replacement = TestClassUtils.createEmptyClass("com/example/OtherTarget");

		ReplacementValidation validation = Actions.validateReplacementClass(TARGET_NAME, replacement);

		assertEquals(ReplacementValidation.NAME_MISMATCH, validation);
	}

	@Test
	void replacingClassUpdatesOnlyTargetEntryAndHistory() {
		JvmClassInfo target = TestClassUtils.createEmptyClass(TARGET_NAME);
		JvmClassInfo inner = TestClassUtils.createEmptyClass(INNER_NAME);
		JvmClassInfo other = TestClassUtils.createEmptyClass(OTHER_NAME);
		JvmClassInfo replacement = TestClassUtils.createClass(TARGET_NAME,
				node -> node.visitField(Opcodes.ACC_PUBLIC, "value", "I", null, null).visitEnd());
		BasicJvmClassBundle bundle = TestClassUtils.fromClasses(target, inner, other);

		bundle.put(replacement);

		assertSame(replacement, bundle.get(TARGET_NAME));
		assertSame(inner, bundle.get(INNER_NAME));
		assertSame(other, bundle.get(OTHER_NAME));
		assertEquals(3, bundle.size());
		assertTrue(bundle.getDirtyKeys().contains(TARGET_NAME));
		assertTrue(bundle.hasHistory(TARGET_NAME));
		assertFalse(bundle.getDirtyKeys().contains(INNER_NAME));
		assertFalse(bundle.getDirtyKeys().contains(OTHER_NAME));
	}

	@Test
	void replacingVersionedClassPreservesVersion() {
		JvmClassInfo target = TestClassUtils.createEmptyClass(TARGET_NAME);
		JvmClassInfo replacement = TestClassUtils.createClass(TARGET_NAME,
				node -> node.visitField(Opcodes.ACC_PUBLIC, "value", "I", null, null).visitEnd());
		BasicVersionedJvmClassBundle bundle = new BasicVersionedJvmClassBundle(17);
		bundle.put(target);

		bundle.put(replacement);

		assertEquals(17, VersionedClassProperty.get(bundle.get(TARGET_NAME)));
		assertEquals(17, VersionedClassProperty.get(replacement));
	}
}
