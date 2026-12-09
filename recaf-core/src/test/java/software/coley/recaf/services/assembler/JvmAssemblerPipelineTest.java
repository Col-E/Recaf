package software.coley.recaf.services.assembler;

import jakarta.annotation.Nonnull;
import me.darknet.assembler.ast.ASTElement;
import me.darknet.assembler.error.Outcome;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Label;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FrameNode;
import org.objectweb.asm.tree.MethodNode;
import software.coley.recaf.info.JvmClassInfo;
import software.coley.recaf.info.builder.JvmClassInfoBuilder;
import software.coley.recaf.path.ClassMemberPathNode;
import software.coley.recaf.path.ClassPathNode;
import software.coley.recaf.test.TestBase;
import software.coley.recaf.test.TestClassUtils;
import software.coley.recaf.workspace.model.Workspace;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.objectweb.asm.Opcodes.*;

/**
 * Tests for {@link JvmAssemblerPipeline}.
 */
class JvmAssemblerPipelineTest extends TestBase {
	private static final String CLASS_NAME = "test/Merger";
	private static final String MOB = "ext/Mob";
	private static final String PLAYER = "ext/Player";
	private static final String LIVING = "ext/Living";

	private static JvmClassInfo mergerClass;
	private static Workspace workspace;
	private static JvmAssemblerPipeline pipeline;

	@BeforeAll
	static void setup() {
		mergerClass = createMerger();
		workspace = TestClassUtils.fromBundle(TestClassUtils.fromClasses(mergerClass));
		workspaceManager.setCurrent(workspace);
		pipeline = recaf.get(AssemblerPipelineManager.class).newJvmAssemblerPipeline(workspace);
	}

	@AfterAll
	static void teardown() {
		workspaceManager.setCurrent(null);
	}

	@Test
	void disassembledClassAssemblesBackWithSameMembers() {
		Outcome<JvmClassInfo> outcome = assembleFullClass();

		// Members and their code should be unchanged by a round trip with no edits.
		assertTrue(outcome.hasValue(), "Assembly should succeed: " + outcome.diagnostics());
		assertFalse(outcome.hasErrors(), "Unexpected errors: " + outcome.diagnostics());
		JvmClassInfo assembled = outcome.requireValue();
		assertEquals(CLASS_NAME, assembled.getName());
		assertEquals(mergerClass.getMethods().stream().map(m -> m.getName() + m.getDescriptor()).sorted().toList(),
				assembled.getMethods().stream().map(m -> m.getName() + m.getDescriptor()).sorted().toList());
		assertEquals(opcodes(mergerClass, "other"), opcodes(assembled, "other"));
		assertEquals(opcodes(mergerClass, "merge"), opcodes(assembled, "merge"));
	}

	@Test
	void unknownInstructionIsReportedWithoutAssembling() {
		ClassPathNode path = workspace.findJvmClass(CLASS_NAME);
		assertNotNull(path);
		String source = pipeline.disassemble(path).requireValue()
				.replace("iconst_0", "not_an_instruction");
		var outcome = pipeline.assembleSource(source, "<test>", path);

		// Errors should be fed back to us.
		assertTrue(outcome.hasErrors(), "Expected errors for an unknown instruction");
		assertNull(outcome.value());
	}

	@Test
	void fullClassAssemblyUsesPhantomsToResolveFrameTypes() {
		// Full class assembly recomputes every frame, and the merge of the two external types is only resolvable
		// because the original class passes the merged value to a method taking 'Living'.
		JvmAssemblerPipelineConfig config = recaf.get(JvmAssemblerPipelineConfig.class);
		assertTrue(config.getGeneratePhantoms().getValue());
		Outcome<JvmClassInfo> outcome = assembleFullClass();

		assertTrue(outcome.hasValue(), "Assembly should succeed: " + outcome.diagnostics());
		assertTrue(outcome.warnings().isEmpty(), "Unexpected warnings: " + outcome.warnings());
		assertEquals(LIVING, mergeFrameType(outcome.requireValue(), "merge"));
	}

	@Test
	void fullClassAssemblyWarnsWhenPhantomsAreDisabled() {
		JvmAssemblerPipelineConfig config = recaf.get(JvmAssemblerPipelineConfig.class);
		config.getGeneratePhantoms().setValue(false);
		try {
			Outcome<JvmClassInfo> outcome = assembleFullClass();

			// The user should be told which types were missing, since the frame silently degrades to 'Object'.
			assertTrue(outcome.hasValue(), "Assembly should still succeed");
			assertTrue(outcome.warnings().stream().anyMatch(d -> d.message().contains(MOB)), "Missing warning for unresolved type: " + outcome.warnings());
			assertTrue(outcome.warnings().stream().anyMatch(d -> d.message().contains(PLAYER)), "Missing warning for unresolved type: " + outcome.warnings());
			assertEquals("java/lang/Object", mergeFrameType(outcome.requireValue(), "merge"));
		} finally {
			config.getGeneratePhantoms().setValue(true);
		}
	}

	@Test
	void editingOneMethodKeepsFramesOfUnmodifiedMethods() {
		// Only 'other' is re-assembled. The 'merge' method is unmodified, so its original frame must be copied as-is
		// instead of being recomputed, which would degrade the merged type to 'Object'.
		ClassPathNode path = workspace.findJvmClass(CLASS_NAME);
		assertNotNull(path);
		ClassMemberPathNode memberPath = path.child("other", "()I");
		assertNotNull(memberPath);
		String source = pipeline.disassemble(memberPath).requireValue()
				.replace("ICONST_0", "ICONST_1")
				.replace("iconst_0", "iconst_1");
		Outcome<JvmClassInfo> outcome = assemble(source, memberPath);

		assertTrue(outcome.hasValue(), "Assembly should succeed: " + outcome.diagnostics());
		JvmClassInfo assembled = outcome.requireValue();
		assertEquals(LIVING, mergeFrameType(assembled, "merge"));

		// The edit itself must have been applied, otherwise the frame check above proves nothing.
		assertEquals(List.of(ICONST_1, IRETURN), opcodes(assembled, "other"));
	}

	/**
	 * @param info
	 * 		Class that is being assembled.
	 * @param methodName
	 * 		Name of the method to find.
	 *
	 * @return Opcodes of the named method, excluding labels, frames and line numbers.
	 */
	@Nonnull
	private static List<Integer> opcodes(@Nonnull JvmClassInfo info, @Nonnull String methodName) {
		ClassNode node = new ClassNode();
		new ClassReader(info.getBytecode()).accept(node, 0);
		for (MethodNode method : node.methods) {
			if (!method.name.equals(methodName)) continue;
			List<Integer> opcodes = new ArrayList<>();
			for (AbstractInsnNode insn : method.instructions)
				if (insn.getOpcode() >= 0)
					opcodes.add(insn.getOpcode());
			return opcodes;
		}
		throw new AssertionError("No method named " + methodName);
	}

	/**
	 * @param info
	 * 		Assembled class of {@link #createMerger()}.
	 * @param methodName
	 * 		Name of the method to find a frame in.
	 *
	 * @return Last value on the stack of the first frame found in the method.
	 */
	@Nonnull
	private static String mergeFrameType(@Nonnull JvmClassInfo info, @Nonnull String methodName) {
		// The 'merge' method has a single frame with a single value on the stack,
		// which is the merged type of the two branches.
		ClassNode node = new ClassNode();
		new ClassReader(info.getBytecode()).accept(node, 0);
		for (MethodNode method : node.methods) {
			if (!method.name.equals(methodName)) continue;
			for (AbstractInsnNode insn : method.instructions) {
				if (insn instanceof FrameNode frame && frame.stack != null && !frame.stack.isEmpty())
					return (String) frame.stack.getLast();
			}
		}
		throw new AssertionError("No frame with a stack value in " + methodName);
	}

	/**
	 * @return Outcome of assembling the full class.
	 *
	 * @see #CLASS_NAME
	 */
	@Nonnull
	private static Outcome<JvmClassInfo> assembleFullClass() {
		ClassPathNode path = workspace.findJvmClass(CLASS_NAME);
		assertNotNull(path);
		return assemble(pipeline.disassemble(path).requireValue(), path);
	}

	/**
	 * @param source
	 * 		Source to assemble.
	 * @param path
	 * 		Path of the class being assembled.
	 *
	 * @return Outcome of assembling the source.
	 */
	@Nonnull
	private static Outcome<JvmClassInfo> assemble(@Nonnull String source, @Nonnull software.coley.recaf.path.PathNode<?> path) {
		List<ASTElement> elements = pipeline.fullParse(pipeline.tokenize(source, "<test>").requireValue()).requireValue();
		return pipeline.assembleAndWrap(elements, path);
	}

	@Nonnull
	private static JvmClassInfo createMerger() {
		//  public class Merger {
		//  	public static void merge(boolean flag) {
		//  		Sink.accept(flag ? new Mob() : new Player());
		//  	}
		//
		//  	public static int other() {
		//  		return 0;
		//  	}
		//  }
		ClassWriter cw = new ClassWriter(ClassWriter.COMPUTE_MAXS);
		cw.visit(V1_8, ACC_PUBLIC, CLASS_NAME, null, "java/lang/Object", null);

		MethodVisitor mv = cw.visitMethod(ACC_PUBLIC | ACC_STATIC, "merge", "(Z)V", null, null);
		Label elseLabel = new Label();
		Label join = new Label();
		mv.visitCode();
		mv.visitVarInsn(ILOAD, 0);
		mv.visitJumpInsn(IFEQ, elseLabel);
		mv.visitTypeInsn(NEW, MOB);
		mv.visitInsn(DUP);
		mv.visitMethodInsn(INVOKESPECIAL, MOB, "<init>", "()V", false);
		mv.visitJumpInsn(GOTO, join);
		mv.visitLabel(elseLabel);
		mv.visitFrame(F_SAME, 0, null, 0, null);
		mv.visitTypeInsn(NEW, PLAYER);
		mv.visitInsn(DUP);
		mv.visitMethodInsn(INVOKESPECIAL, PLAYER, "<init>", "()V", false);
		mv.visitLabel(join);
		mv.visitFrame(F_SAME1, 0, null, 1, new Object[]{LIVING});
		mv.visitMethodInsn(INVOKESTATIC, "ext/Sink", "accept", "(L" + LIVING + ";)V", false);
		mv.visitInsn(RETURN);
		mv.visitMaxs(2, 1);
		mv.visitEnd();

		mv = cw.visitMethod(ACC_PUBLIC | ACC_STATIC, "other", "()I", null, null);
		mv.visitCode();
		mv.visitInsn(ICONST_0);
		mv.visitInsn(IRETURN);
		mv.visitMaxs(1, 0);
		mv.visitEnd();

		cw.visitEnd();
		return new JvmClassInfoBuilder(cw.toByteArray()).build();
	}
}
