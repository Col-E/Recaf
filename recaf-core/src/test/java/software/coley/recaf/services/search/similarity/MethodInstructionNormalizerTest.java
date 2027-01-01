package software.coley.recaf.services.search.similarity;

import jakarta.annotation.Nonnull;
import jakarta.annotation.Nullable;
import me.darknet.dex.file.instructions.Opcodes;
import me.darknet.dex.tree.definitions.code.Code;
import me.darknet.dex.tree.definitions.code.Handler;
import me.darknet.dex.tree.definitions.code.TryCatch;
import me.darknet.dex.tree.definitions.constant.Handle;
import me.darknet.dex.tree.definitions.instructions.ArrayInstruction;
import me.darknet.dex.tree.definitions.instructions.ArrayLengthInstruction;
import me.darknet.dex.tree.definitions.instructions.Binary2AddrInstruction;
import me.darknet.dex.tree.definitions.instructions.BinaryInstruction;
import me.darknet.dex.tree.definitions.instructions.BinaryLiteralInstruction;
import me.darknet.dex.tree.definitions.instructions.BranchInstruction;
import me.darknet.dex.tree.definitions.instructions.BranchZeroInstruction;
import me.darknet.dex.tree.definitions.instructions.CheckCastInstruction;
import me.darknet.dex.tree.definitions.instructions.CompareInstruction;
import me.darknet.dex.tree.definitions.instructions.ConstInstruction;
import me.darknet.dex.tree.definitions.instructions.ConstMethodHandleInstruction;
import me.darknet.dex.tree.definitions.instructions.ConstMethodTypeInstruction;
import me.darknet.dex.tree.definitions.instructions.ConstStringInstruction;
import me.darknet.dex.tree.definitions.instructions.ConstTypeInstruction;
import me.darknet.dex.tree.definitions.instructions.ConstWideInstruction;
import me.darknet.dex.tree.definitions.instructions.FillArrayDataInstruction;
import me.darknet.dex.tree.definitions.instructions.FilledNewArrayInstruction;
import me.darknet.dex.tree.definitions.instructions.GotoInstruction;
import me.darknet.dex.tree.definitions.instructions.InstanceFieldInstruction;
import me.darknet.dex.tree.definitions.instructions.InstanceOfInstruction;
import me.darknet.dex.tree.definitions.instructions.Instruction;
import me.darknet.dex.tree.definitions.instructions.Invoke;
import me.darknet.dex.tree.definitions.instructions.InvokeCustomInstruction;
import me.darknet.dex.tree.definitions.instructions.InvokeInstruction;
import me.darknet.dex.tree.definitions.instructions.Label;
import me.darknet.dex.tree.definitions.instructions.MonitorInstruction;
import me.darknet.dex.tree.definitions.instructions.MoveExceptionInstruction;
import me.darknet.dex.tree.definitions.instructions.MoveInstruction;
import me.darknet.dex.tree.definitions.instructions.MoveObjectInstruction;
import me.darknet.dex.tree.definitions.instructions.MoveResultInstruction;
import me.darknet.dex.tree.definitions.instructions.MoveWideInstruction;
import me.darknet.dex.tree.definitions.instructions.NewArrayInstruction;
import me.darknet.dex.tree.definitions.instructions.NewInstanceInstruction;
import me.darknet.dex.tree.definitions.instructions.NopInstruction;
import me.darknet.dex.tree.definitions.instructions.PackedSwitchInstruction;
import me.darknet.dex.tree.definitions.instructions.ReturnInstruction;
import me.darknet.dex.tree.definitions.instructions.SparseSwitchInstruction;
import me.darknet.dex.tree.definitions.instructions.StaticFieldInstruction;
import me.darknet.dex.tree.definitions.instructions.ThrowInstruction;
import me.darknet.dex.tree.definitions.instructions.UnaryInstruction;
import me.darknet.dex.tree.type.Types;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.objectweb.asm.ConstantDynamic;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.FrameNode;
import org.objectweb.asm.tree.IincInsnNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.IntInsnNode;
import org.objectweb.asm.tree.InvokeDynamicInsnNode;
import org.objectweb.asm.tree.JumpInsnNode;
import org.objectweb.asm.tree.LabelNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.LineNumberNode;
import org.objectweb.asm.tree.LookupSwitchInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.MultiANewArrayInsnNode;
import org.objectweb.asm.tree.TableSwitchInsnNode;
import org.objectweb.asm.tree.TryCatchBlockNode;
import org.objectweb.asm.tree.TypeInsnNode;
import org.objectweb.asm.tree.VarInsnNode;
import software.coley.recaf.util.collect.primitive.Object2IntMap;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.objectweb.asm.Opcodes.*;

/**
 * Tests for {@link MethodInstructionNormalizer}.
 */
class MethodInstructionNormalizerTest {
	private static final String STRING_TOKEN = "OBJECT:" + PackagePurpose.objectBucket("java/lang/String");
	private static final String LIST_TOKEN = "OBJECT:" + PackagePurpose.objectBucket("java/util/List");

	@ParameterizedTest(name = "{0}")
	@MethodSource("jvmTokens")
	void jvmInstructionsNormalizeToTokens(String name, AbstractInsnNode insn, @Nullable String expected) {
		MethodNode method = new MethodNode();
		method.instructions.add(insn);
		assertThat(MethodInstructionNormalizer.normalizeInstructions(method))
				.isEqualTo(expected == null ? List.of() : List.of(expected));
	}

	@Test
	void jvmMetadataAndLocalVariableAccessAreSkipped() {
		MethodNode method = new MethodNode();
		method.instructions.add(new LabelNode()); // skip
		method.instructions.add(new LineNumberNode(1, new LabelNode())); // skip
		method.instructions.add(new FrameNode(F_SAME, 0, null, 0, null)); // skip
		method.instructions.add(new VarInsnNode(ILOAD, 0)); // skip
		method.instructions.add(new InsnNode(ICONST_1));
		method.instructions.add(new VarInsnNode(ISTORE, 1)); // skip
		method.instructions.add(new InsnNode(RETURN));
		List<String> s = MethodInstructionNormalizer.normalizeInstructions(method);
		assertThat(s).containsExactly("CONST:INT", "RETURN");
	}

	@ParameterizedTest(name = "{0}")
	@MethodSource("dexTokens")
	void dexInstructionsNormalizeToTokens(String name, Instruction insn, @Nullable String expected) {
		Code code = new Code(0, 0, 8);
		code.addInstruction(insn);
		assertThat(MethodInstructionNormalizer.normalizeInstructions(code))
				.isEqualTo(expected == null ? List.of() : List.of(expected));
		assertThat(MethodInstructionNormalizer.hasExecutableInstructions(code))
				.isEqualTo(!(insn instanceof Label) && !(insn instanceof NopInstruction));
	}

	@Test
	void jvmAndDexProduceTheSameTokensForEquivalentCode() {
		// Similarity between platforms depends on equivalent operations yielding the same tokens.
		MethodNode jvm = new MethodNode();
		jvm.instructions.add(new InsnNode(ICONST_1));
		jvm.instructions.add(new MethodInsnNode(INVOKESTATIC, "a/B", "m", "(I)Ljava/lang/String;"));
		jvm.instructions.add(new JumpInsnNode(IFNULL, new LabelNode()));
		jvm.instructions.add(new InsnNode(ARETURN));

		Code dex = new Code(0, 0, 4);
		Label target = new Label();
		dex.addInstruction(new ConstInstruction(0, 1));
		dex.addInstruction(new InvokeInstruction(Invoke.STATIC, Types.instanceTypeFromInternalName("a/B"), "m", Types.methodTypeFromDescriptor("(I)Ljava/lang/String;"), 0));
		dex.addInstruction(new MoveResultInstruction(Opcodes.MOVE_RESULT, 0, 1));
		dex.addInstruction(new BranchZeroInstruction(0, 1, target));
		dex.addInstruction(new ReturnInstruction(1));
		dex.addInstruction(target);

		// Both are just B.m(1) and then a null check on the result, so they should produce the same tokens.
		assertThat(MethodInstructionNormalizer.normalizeInstructions(dex))
				.isEqualTo(MethodInstructionNormalizer.normalizeInstructions(jvm));
	}

	@Test
	void jvmAndDexLocalArithmeticProduceTheSameTokens() {
		// 'i++' and 'i = (char) i', which loops are full of.
		MethodNode jvm = new MethodNode();
		jvm.instructions.add(new IincInsnNode(1, 1));
		jvm.instructions.add(new InsnNode(I2C));
		jvm.instructions.add(new InsnNode(I2L));
		jvm.instructions.add(new InsnNode(INEG));

		Code dex = new Code(0, 0, 4);
		dex.addInstruction(new BinaryLiteralInstruction(Opcodes.ADD_INT_LIT8, 1, 1, 1));
		dex.addInstruction(new UnaryInstruction(Opcodes.INT_TO_CHAR, 1, 1));
		dex.addInstruction(new UnaryInstruction(Opcodes.INT_TO_LONG, 1, 1));
		dex.addInstruction(new UnaryInstruction(Opcodes.NEG_INT, 1, 1));

		assertThat(MethodInstructionNormalizer.normalizeInstructions(dex))
				.isEqualTo(MethodInstructionNormalizer.normalizeInstructions(jvm));
	}

	@Test
	void jvmAndDexArrayCreationProduceTheSameTokens() {
		MethodNode jvm = new MethodNode();
		jvm.instructions.add(new IntInsnNode(NEWARRAY, T_CHAR));
		jvm.instructions.add(new TypeInsnNode(ANEWARRAY, "java/lang/String"));
		jvm.instructions.add(new TypeInsnNode(ANEWARRAY, "[I"));

		Code dex = new Code(0, 0, 4);
		dex.addInstruction(new NewArrayInstruction(0, 1, Types.arrayTypeFromDescriptor("[C")));
		dex.addInstruction(new NewArrayInstruction(0, 1, Types.arrayTypeFromDescriptor("[Ljava/lang/String;")));
		dex.addInstruction(new NewArrayInstruction(0, 1, Types.arrayTypeFromDescriptor("[[I")));

		assertThat(MethodInstructionNormalizer.normalizeInstructions(dex))
				.isEqualTo(MethodInstructionNormalizer.normalizeInstructions(jvm));
	}

	@Test
	void hasExecutableInstructionsIgnoresNullAndEmptyCode() {
		assertThat(MethodInstructionNormalizer.hasExecutableInstructions(null)).isFalse();
		assertThat(MethodInstructionNormalizer.hasExecutableInstructions(new Code(0, 0, 1))).isFalse();

		Code onlyMeta = new Code(0, 0, 1);
		onlyMeta.addInstruction(new Label());
		onlyMeta.addInstruction(new NopInstruction());
		assertThat(MethodInstructionNormalizer.hasExecutableInstructions(onlyMeta)).isFalse();
	}

	@Test
	void methodDescriptorTokensBucketArgumentCounts() {
		// Boundaries of each size bucket.
		assertThat(MethodInstructionNormalizer.methodDescriptorToken("()V")).isEqualTo("ARGS:0:RET:VOID");
		assertThat(MethodInstructionNormalizer.methodDescriptorToken("(I)V")).isEqualTo("ARGS:1:INT,RET:VOID");
		assertThat(MethodInstructionNormalizer.methodDescriptorToken("(IJ)D")).isEqualTo("ARGS:2-3:INT,LONG,RET:DOUBLE");
		for (int count : new int[]{2, 3})
			assertThat(MethodInstructionNormalizer.methodDescriptorToken(descriptorWithArgs(count))).startsWith("ARGS:2-3:");
		for (int count : new int[]{4, 7})
			assertThat(MethodInstructionNormalizer.methodDescriptorToken(descriptorWithArgs(count))).startsWith("ARGS:4-7:");
		for (int count : new int[]{8, 15})
			assertThat(MethodInstructionNormalizer.methodDescriptorToken(descriptorWithArgs(count))).startsWith("ARGS:8-15:");
		for (int count : new int[]{16, 31})
			assertThat(MethodInstructionNormalizer.methodDescriptorToken(descriptorWithArgs(count))).startsWith("ARGS:16-31:");
		for (int count : new int[]{32, 100})
			assertThat(MethodInstructionNormalizer.methodDescriptorToken(descriptorWithArgs(count))).startsWith("ARGS:32+:");
	}

	@Test
	void typeTokensDescribePrimitivesArraysAndObjects() {
		assertThat(MethodInstructionNormalizer.typeToken(Type.VOID_TYPE)).isEqualTo("VOID");
		assertThat(MethodInstructionNormalizer.typeToken(Type.BOOLEAN_TYPE)).isEqualTo("BOOLEAN");
		assertThat(MethodInstructionNormalizer.typeToken(Type.CHAR_TYPE)).isEqualTo("CHAR");
		assertThat(MethodInstructionNormalizer.typeToken(Type.BYTE_TYPE)).isEqualTo("BYTE");
		assertThat(MethodInstructionNormalizer.typeToken(Type.SHORT_TYPE)).isEqualTo("SHORT");
		assertThat(MethodInstructionNormalizer.typeToken(Type.INT_TYPE)).isEqualTo("INT");
		assertThat(MethodInstructionNormalizer.typeToken(Type.FLOAT_TYPE)).isEqualTo("FLOAT");
		assertThat(MethodInstructionNormalizer.typeToken(Type.LONG_TYPE)).isEqualTo("LONG");
		assertThat(MethodInstructionNormalizer.typeToken(Type.DOUBLE_TYPE)).isEqualTo("DOUBLE");

		// Arrays record their dimensions, and describe the element type.
		assertThat(MethodInstructionNormalizer.typeToken(Type.getType("[I"))).isEqualTo("ARRAY[1]:INT");
		assertThat(MethodInstructionNormalizer.typeToken(Type.getType("[[[Ljava/lang/String;"))).isEqualTo("ARRAY[3]:" + STRING_TOKEN);

		// Objects are grouped by what they are for, not by exact name, so renamed types still match.
		assertThat(MethodInstructionNormalizer.typeToken(Type.getObjectType("java/lang/String"))).isEqualTo(STRING_TOKEN);
		assertThat(MethodInstructionNormalizer.typeToken(Type.getObjectType("java/util/List"))).isEqualTo(LIST_TOKEN);
		assertThat(STRING_TOKEN).isNotEqualTo(LIST_TOKEN);
		assertThat(MethodInstructionNormalizer.typeToken(Type.getObjectType("com/example/obfuscated/a")))
				.isEqualTo(MethodInstructionNormalizer.typeToken(Type.getObjectType("org/other/b")));

		// Method types describe their signature.
		assertThat(MethodInstructionNormalizer.typeToken(Type.getMethodType("(I)V"))).isEqualTo("ARGS:1:INT,RET:VOID");
	}

	@Test
	void trigramsOfShortTokenListsAreTheListItself() {
		assertThat(MethodInstructionNormalizer.toTrigrams(List.of())).isEmpty();
		assertThat(MethodInstructionNormalizer.toTrigrams(List.of("A"))).containsExactly("A");
		assertThat(MethodInstructionNormalizer.toTrigrams(List.of("A", "B"))).containsExactly("A|B");
	}

	@Test
	void trigramsSlideOverTokens() {
		assertThat(MethodInstructionNormalizer.toTrigrams(List.of("A", "B", "C")))
				.containsExactly("A|B|C");
		assertThat(MethodInstructionNormalizer.toTrigrams(List.of("A", "B", "C", "D", "E")))
				.containsExactly("A|B|C", "B|C|D", "C|D|E");
	}

	@Test
	void multisetCountsOccurrences() {
		Object2IntMap<String> counts = MethodInstructionNormalizer.multiset(List.of("a", "b", "a", "a", "c", "b"));
		assertThat(counts.size()).isEqualTo(3);
		assertThat(counts.get("a")).isEqualTo(3);
		assertThat(counts.get("b")).isEqualTo(2);
		assertThat(counts.get("c")).isEqualTo(1);
		assertThat(MethodInstructionNormalizer.multiset(List.of()).size()).isZero();
	}

	@Test
	void jvmFlowVectorOfEmptyMethodIsZeroAndNotShared() {
		// Vector is: [blocks, edges, branches, switches, handlers, exits, cyclomatic complexity]
		MethodNode empty = new MethodNode();
		long[] first = MethodInstructionNormalizer.computeControlFlowVector(empty);
		assertThat(first).containsExactly(0, 0, 0, 0, 0, 0, 0);

		// Callers may modify the result, which must not leak into later results.
		first[0] = 99;
		assertThat(MethodInstructionNormalizer.computeControlFlowVector(empty)).containsExactly(0, 0, 0, 0, 0, 0, 0);
	}

	@Test
	void jvmStraightLineCodeIsOneBlockWithMinimalComplexity() {
		MethodNode method = method(insns -> {
			insns.add(new InsnNode(ICONST_1));
			insns.add(new InsnNode(POP));
			insns.add(new InsnNode(ICONST_2));
			insns.add(new InsnNode(POP));
			insns.add(new InsnNode(RETURN));
		});
		assertThat(MethodInstructionNormalizer.computeControlFlowVector(method)).containsExactly(1, 2, 0, 0, 0, 1, 1);
	}

	@Test
	void jvmBranchingRaisesComplexity() {
		// if (x) { a } else { b }
		MethodNode diamond = method(insns -> {
			LabelNode otherwise = new LabelNode();
			LabelNode end = new LabelNode();
			insns.add(new VarInsnNode(ILOAD, 0));
			insns.add(new JumpInsnNode(IFEQ, otherwise));
			insns.add(new InsnNode(ICONST_1));
			insns.add(new InsnNode(POP));
			insns.add(new JumpInsnNode(GOTO, end));
			insns.add(otherwise);
			insns.add(new InsnNode(ICONST_2));
			insns.add(new InsnNode(POP));
			insns.add(end);
			insns.add(new InsnNode(RETURN));
		});
		assertThat(MethodInstructionNormalizer.computeControlFlowVector(diamond)).containsExactly(4, 5, 1, 0, 0, 1, 2);

		// while (x) { x-- }
		MethodNode loop = method(insns -> {
			LabelNode head = new LabelNode();
			LabelNode end = new LabelNode();
			insns.add(head);
			insns.add(new VarInsnNode(ILOAD, 0));
			insns.add(new JumpInsnNode(IFEQ, end));
			insns.add(new IincInsnNode(0, -1));
			insns.add(new JumpInsnNode(GOTO, head));
			insns.add(end);
			insns.add(new InsnNode(RETURN));
		});
		assertThat(MethodInstructionNormalizer.computeControlFlowVector(loop)).containsExactly(3, 4, 1, 0, 0, 1, 2);
	}

	@Test
	void jvmFlowVectorIsUnaffectedByMetadata() {
		// Labels, line numbers, frames, etc. should not affect the flow vector.
		MethodNode plain = method(insns -> {
			LabelNode end = new LabelNode();
			insns.add(new VarInsnNode(ILOAD, 0));
			insns.add(new JumpInsnNode(IFEQ, end));
			insns.add(new InsnNode(ICONST_1));
			insns.add(new InsnNode(POP));
			insns.add(end);
			insns.add(new InsnNode(RETURN));
		});
		MethodNode padded = method(insns -> {
			LabelNode end = new LabelNode();
			LabelNode extra = new LabelNode();
			insns.add(extra);
			insns.add(new LineNumberNode(1, extra));
			insns.add(new VarInsnNode(ILOAD, 0));
			insns.add(new JumpInsnNode(IFEQ, end));
			insns.add(new LabelNode());
			insns.add(new LabelNode());
			insns.add(new InsnNode(ICONST_1));
			insns.add(new InsnNode(POP));
			insns.add(end);
			insns.add(new FrameNode(F_SAME, 0, null, 0, null));
			insns.add(new LineNumberNode(2, end));
			insns.add(new InsnNode(RETURN));
		});
		assertThat(MethodInstructionNormalizer.computeControlFlowVector(padded))
				.containsExactly(MethodInstructionNormalizer.computeControlFlowVector(plain));
	}

	@Test
	void jvmFlowVectorIsUnaffectedByInstructionsWithoutTokens() {
		// Loads, stores and stack shuffling exist for the JVM's stack machine, and have no counterpart in Dalvik.
		MethodNode plain = method(insns -> {
			LabelNode end = new LabelNode();
			insns.add(new JumpInsnNode(IFNULL, end));
			insns.add(new MethodInsnNode(INVOKESTATIC, "a/B", "m", "()V"));
			insns.add(end);
			insns.add(new InsnNode(RETURN));
		});
		MethodNode stackHeavy = method(insns -> {
			LabelNode end = new LabelNode();
			insns.add(new VarInsnNode(ALOAD, 0));
			insns.add(new InsnNode(DUP));
			insns.add(new VarInsnNode(ASTORE, 1));
			insns.add(new JumpInsnNode(IFNULL, end));
			insns.add(new InsnNode(NOP));
			insns.add(new VarInsnNode(ALOAD, 1));
			insns.add(new InsnNode(POP));
			insns.add(new MethodInsnNode(INVOKESTATIC, "a/B", "m", "()V"));
			insns.add(end);
			insns.add(new InsnNode(RETURN));
		});
		assertThat(MethodInstructionNormalizer.computeControlFlowVector(stackHeavy))
				.containsExactly(MethodInstructionNormalizer.computeControlFlowVector(plain));

		// Code with nothing meaningful in it has nothing to measure.
		MethodNode nothing = method(insns -> {
			insns.add(new VarInsnNode(ILOAD, 0));
			insns.add(new InsnNode(POP));
		});
		assertThat(MethodInstructionNormalizer.computeControlFlowVector(nothing)).containsExactly(0, 0, 0, 0, 0, 0, 0);
	}

	@Test
	void jvmUnreachableCodeIsNotCounted() {
		MethodNode method = method(insns -> {
			LabelNode end = new LabelNode();
			insns.add(new JumpInsnNode(GOTO, end));
			insns.add(new InsnNode(ICONST_1));
			insns.add(new JumpInsnNode(IFEQ, end));
			insns.add(new InsnNode(ATHROW));
			insns.add(end);
			insns.add(new InsnNode(RETURN));
		});

		// Only 'goto' and 'return' are reachable, which form a single block.
		assertThat(MethodInstructionNormalizer.computeControlFlowVector(method)).containsExactly(1, 1, 0, 0, 0, 1, 1);
	}

	@Test
	void jvmSwitchesCountOnceRegardlessOfTargets() {
		MethodNode table = method(insns -> {
			LabelNode a = new LabelNode();
			LabelNode b = new LabelNode();
			LabelNode dflt = new LabelNode();
			insns.add(new VarInsnNode(ILOAD, 0));
			insns.add(new TableSwitchInsnNode(0, 1, dflt, a, b));
			insns.add(a);
			insns.add(new InsnNode(RETURN));
			insns.add(b);
			insns.add(new InsnNode(RETURN));
			insns.add(dflt);
			insns.add(new InsnNode(RETURN));
		});
		long[] tableVector = MethodInstructionNormalizer.computeControlFlowVector(table);
		assertThat(tableVector[3]).isEqualTo(1);
		assertThat(tableVector[2]).as("Switches are not conditional branches").isZero();
		assertThat(tableVector[5]).as("Exits").isEqualTo(3);

		MethodNode lookup = method(insns -> {
			LabelNode a = new LabelNode();
			LabelNode b = new LabelNode();
			LabelNode dflt = new LabelNode();
			insns.add(new VarInsnNode(ILOAD, 0));
			insns.add(new LookupSwitchInsnNode(dflt, new int[]{10, 20}, new LabelNode[]{a, b}));
			insns.add(a);
			insns.add(new InsnNode(RETURN));
			insns.add(b);
			insns.add(new InsnNode(RETURN));
			insns.add(dflt);
			insns.add(new InsnNode(RETURN));
		});
		assertThat(MethodInstructionNormalizer.computeControlFlowVector(lookup)).containsExactly(tableVector);
	}

	@Test
	void jvmHandlersAreCountedOnceEvenWithManyProtectedRanges() {
		MethodNode method = method(insns -> {
			LabelNode start = new LabelNode();
			LabelNode end = new LabelNode();
			LabelNode handler = new LabelNode();
			insns.add(start);
			insns.add(new MethodInsnNode(INVOKESTATIC, "a/B", "m", "()V"));
			insns.add(end);
			insns.add(new InsnNode(RETURN));
			insns.add(handler);
			insns.add(new InsnNode(POP));
			insns.add(new InsnNode(RETURN));
		});
		LabelNode start = (LabelNode) method.instructions.getFirst();
		LabelNode end = (LabelNode) method.instructions.get(2);
		LabelNode handler = (LabelNode) method.instructions.get(4);
		method.tryCatchBlocks.add(new TryCatchBlockNode(start, end, handler, "java/io/IOException"));
		method.tryCatchBlocks.add(new TryCatchBlockNode(start, end, handler, "java/lang/RuntimeException"));

		long[] vector = MethodInstructionNormalizer.computeControlFlowVector(method);
		assertThat(vector[4]).as("Handlers").isEqualTo(1);
		assertThat(vector[5]).as("Exits from both the normal path and the handler").isEqualTo(2);
	}

	@Test
	void dexFlowVectorOfEmptyCodeIsZero() {
		Code empty = new Code(0, 0, 1);
		long[] first = MethodInstructionNormalizer.computeControlFlowVector(empty);
		assertThat(first).containsExactly(0, 0, 0, 0, 0, 0, 0);
	}

	@Test
	void dexStraightLineCodeIsOneBlockWithMinimalComplexity() {
		Code code = code(instructions -> {
			instructions.add(new ConstInstruction(0, 1));
			instructions.add(new ConstInstruction(1, 2));
			instructions.add(new BinaryInstruction(Opcodes.ADD_INT, 0, 0, 1));
			instructions.add(new ReturnInstruction(0));
		});
		assertThat(MethodInstructionNormalizer.computeControlFlowVector(code)).containsExactly(1, 3, 0, 0, 0, 1, 1);
	}

	@Test
	void dexBranchingMatchesEquivalentJvmCode() {
		// Both kinds of conditional jump count as branches, whether comparing two registers or against zero.
		Code compareRegisters = dexDiamond(end -> new BranchInstruction(0, 0, 1, end));
		Code compareZero = dexDiamond(end -> new BranchZeroInstruction(0, 0, end));
		assertThat(MethodInstructionNormalizer.computeControlFlowVector(compareRegisters)).containsExactly(4, 5, 1, 0, 0, 1, 2);
		assertThat(MethodInstructionNormalizer.computeControlFlowVector(compareZero)).containsExactly(4, 5, 1, 0, 0, 1, 2);

		// Same shape as the JVM diamond in the test above, so they should look the same.
		MethodNode jvm = method(insns -> {
			LabelNode otherwise = new LabelNode();
			LabelNode end = new LabelNode();
			insns.add(new VarInsnNode(ILOAD, 0));
			insns.add(new JumpInsnNode(IFEQ, otherwise));
			insns.add(new InsnNode(ICONST_1));
			insns.add(new InsnNode(POP));
			insns.add(new JumpInsnNode(GOTO, end));
			insns.add(otherwise);
			insns.add(new InsnNode(ICONST_2));
			insns.add(new InsnNode(POP));
			insns.add(end);
			insns.add(new InsnNode(RETURN));
		});
		assertThat(MethodInstructionNormalizer.computeControlFlowVector(compareZero))
				.containsExactly(MethodInstructionNormalizer.computeControlFlowVector(jvm));
	}

	@Test
	void dexFlowVectorIsUnaffectedByLabelsAndNops() {
		Code plain = code(instructions -> {
			Label end = new Label();
			instructions.add(new BranchZeroInstruction(0, 0, end));
			instructions.add(new ConstInstruction(0, 1));
			instructions.add(end);
			instructions.add(new ReturnInstruction());
		});
		Code padded = code(instructions -> {
			Label end = new Label();
			instructions.add(new Label());
			instructions.add(new BranchZeroInstruction(0, 0, end));
			instructions.add(new NopInstruction());
			instructions.add(new Label());
			instructions.add(new ConstInstruction(0, 1));
			instructions.add(end);
			instructions.add(new NopInstruction());
			instructions.add(new ReturnInstruction());
		});
		assertThat(MethodInstructionNormalizer.computeControlFlowVector(padded))
				.containsExactly(MethodInstructionNormalizer.computeControlFlowVector(plain));
	}

	@Test
	void dexFlowVectorIsUnaffectedByMoves() {
		Code plain = code(instructions -> {
			Label end = new Label();
			instructions.add(new InvokeInstruction(Invoke.STATIC, Types.OBJECT, "m", Types.methodTypeFromDescriptor("()I")));
			instructions.add(new BranchZeroInstruction(0, 0, end));
			instructions.add(new ConstInstruction(1, 1));
			instructions.add(end);
			instructions.add(new ReturnInstruction());
		});
		Code withMoves = code(instructions -> {
			Label end = new Label();
			instructions.add(new InvokeInstruction(Invoke.STATIC, Types.OBJECT, "m", Types.methodTypeFromDescriptor("()I")));
			instructions.add(new MoveResultInstruction(Opcodes.MOVE_RESULT, 0, 0));
			instructions.add(new MoveInstruction(Opcodes.MOVE, 2, 0));
			instructions.add(new BranchZeroInstruction(0, 0, end));
			instructions.add(new ConstInstruction(1, 1));
			instructions.add(new MoveInstruction(Opcodes.MOVE, 3, 1));
			instructions.add(end);
			instructions.add(new ReturnInstruction());
		});
		assertThat(MethodInstructionNormalizer.computeControlFlowVector(withMoves))
				.containsExactly(MethodInstructionNormalizer.computeControlFlowVector(plain));
	}

	@Test
	void dexSwitchesAndThrowsAreCounted() {
		Code packed = code(instructions -> {
			Label a = new Label();
			Label dflt = new Label();
			instructions.add(new PackedSwitchInstruction(0, 0, List.of(a)));
			instructions.add(new GotoInstruction(Opcodes.GOTO, dflt));
			instructions.add(a);
			instructions.add(new ReturnInstruction());
			instructions.add(dflt);
			instructions.add(new ThrowInstruction(0));
		});
		long[] vector = MethodInstructionNormalizer.computeControlFlowVector(packed);
		assertThat(vector[3]).as("Switches").isEqualTo(1);
		assertThat(vector[2]).as("Branches").isZero();
		assertThat(vector[5]).as("Return and throw are both exits").isEqualTo(2);

		Code sparse = code(instructions -> {
			Label a = new Label();
			Label dflt = new Label();
			instructions.add(new SparseSwitchInstruction(0, Map.of(10, a)));
			instructions.add(new GotoInstruction(Opcodes.GOTO, dflt));
			instructions.add(a);
			instructions.add(new ReturnInstruction());
			instructions.add(dflt);
			instructions.add(new ThrowInstruction(0));
		});
		assertThat(MethodInstructionNormalizer.computeControlFlowVector(sparse)).containsExactly(vector);
	}

	@Test
	void dexHandlersAreCountedOnceEvenWithManyProtectedRanges() {
		Label begin = new Label();
		Label end = new Label();
		Label handler = new Label();
		Code code = code(instructions -> {
			instructions.add(begin);
			instructions.add(new ConstInstruction(0, 1));
			instructions.add(end);
			instructions.add(new ReturnInstruction());
			instructions.add(handler);
			instructions.add(new MoveExceptionInstruction(0));
			instructions.add(new ReturnInstruction());
		});
		code.addTryCatch(new TryCatch(begin, end, List.of(
				new Handler(handler, Types.instanceTypeFromInternalName("java/io/IOException")),
				new Handler(handler, null))));

		long[] vector = MethodInstructionNormalizer.computeControlFlowVector(code);
		assertThat(vector[4]).as("Handlers").isEqualTo(1);
		assertThat(vector[5]).as("Exits from both the normal path and the handler").isEqualTo(2);
	}

	@Test
	void dexHandlerLabelsOutsideTheCodeAreIgnored() {
		Label begin = new Label();
		Label end = new Label();
		Code code = code(instructions -> {
			instructions.add(begin);
			instructions.add(new ConstInstruction(0, 1));
			instructions.add(end);
			instructions.add(new ReturnInstruction());
		});
		code.addTryCatch(new TryCatch(begin, end, List.of(new Handler(new Label(), null)))); // Handler label is outside the code, so it should be ignored.
		assertThat(MethodInstructionNormalizer.computeControlFlowVector(code)[4]).isZero();
	}

	/**
	 * @param branch
	 * 		Function to produce a branch instruction that jumps to the given label.
	 *
	 * @return Dex code modeling a diamond control flow structure, where the branch instruction is provided by the caller.
	 */
	@Nonnull
	private static Code dexDiamond(@Nonnull Function<Label, Instruction> branch) {
		return code(instructions -> {
			Label otherwise = new Label();
			Label end = new Label();
			instructions.add(branch.apply(otherwise));
			instructions.add(new ConstInstruction(2, 1));
			instructions.add(new MoveInstruction(Opcodes.MOVE, 3, 2));
			instructions.add(new GotoInstruction(Opcodes.GOTO, end));
			instructions.add(otherwise);
			instructions.add(new ConstInstruction(2, 2));
			instructions.add(new MoveInstruction(Opcodes.MOVE, 3, 2));
			instructions.add(end);
			instructions.add(new ReturnInstruction());
		});
	}

	/**
	 * @param builder
	 * 		Consumer to build the method's instruction list.
	 *
	 * @return Generated static method node with the provided instructions.
	 */
	@Nonnull
	private static MethodNode method(@Nonnull Consumer<InsnList> builder) {
		MethodNode method = new MethodNode(ACC_STATIC, "m", "(I)V", null, null);
		builder.accept(method.instructions);
		return method;
	}

	/**
	 * @param builder
	 * 		Consumer to build the code's instruction list.
	 *
	 * @return Generated dex code with the provided instructions.
	 */
	@Nonnull
	private static Code code(@Nonnull Consumer<List<Instruction>> builder) {
		List<Instruction> instructions = new ArrayList<>();
		builder.accept(instructions);
		Code code = new Code(0, 0, 8);
		instructions.forEach(code::addInstruction);
		return code;
	}

	@Nonnull
	private static String descriptorWithArgs(int count) {
		return "(" + "I".repeat(count) + ")V";
	}

	static Stream<Arguments> jvmTokens() {
		return Stream.of(
				// Constants
				Arguments.of("aconst_null", new InsnNode(ACONST_NULL), "CONST:NULL"),
				Arguments.of("iconst_m1", new InsnNode(ICONST_M1), "CONST:INT"),
				Arguments.of("iconst_5", new InsnNode(ICONST_5), "CONST:INT"),
				Arguments.of("lconst_1", new InsnNode(LCONST_1), "CONST:LONG"),
				Arguments.of("fconst_2", new InsnNode(FCONST_2), "CONST:FLOAT"),
				Arguments.of("dconst_1", new InsnNode(DCONST_1), "CONST:DOUBLE"),
				Arguments.of("bipush", new IntInsnNode(BIPUSH, 5), "CONST:INT"),
				Arguments.of("sipush", new IntInsnNode(SIPUSH, 500), "CONST:INT"),
				Arguments.of("ldc string", new LdcInsnNode("text"), "CONST:STRING"),
				Arguments.of("ldc int", new LdcInsnNode(1), "CONST:INT"),
				Arguments.of("ldc short", new LdcInsnNode((short) 1), "CONST:INT"),
				Arguments.of("ldc byte", new LdcInsnNode((byte) 1), "CONST:INT"),
				Arguments.of("ldc boolean", new LdcInsnNode(true), "CONST:INT"),
				Arguments.of("ldc char", new LdcInsnNode('c'), "CONST:INT"),
				Arguments.of("ldc long", new LdcInsnNode(1L), "CONST:LONG"),
				Arguments.of("ldc float", new LdcInsnNode(1f), "CONST:FLOAT"),
				Arguments.of("ldc double", new LdcInsnNode(1d), "CONST:DOUBLE"),
				Arguments.of("ldc null", new LdcInsnNode(null), "CONST:NULL"),
				Arguments.of("ldc class", new LdcInsnNode(Type.getObjectType("java/lang/String")), "CONST:TYPE:" + STRING_TOKEN),
				Arguments.of("ldc handle", new LdcInsnNode(new org.objectweb.asm.Handle(H_INVOKESTATIC, "a/B", "m", "(I)V", false)),
						"CONST:HANDLE:ARGS:1:INT,RET:VOID"),
				Arguments.of("ldc dynamic", new LdcInsnNode(new ConstantDynamic("n", "I",
						new org.objectweb.asm.Handle(H_INVOKESTATIC, "a/B", "bsm", "()I", false))), "CONST:CONSTANTDYNAMIC"),

				// Arrays
				Arguments.of("iaload", new InsnNode(IALOAD), "ARRAY_GET"),
				Arguments.of("aaload", new InsnNode(AALOAD), "ARRAY_GET"),
				Arguments.of("iastore", new InsnNode(IASTORE), "ARRAY_PUT"),
				Arguments.of("castore", new InsnNode(CASTORE), "ARRAY_PUT"),
				Arguments.of("arraylength", new InsnNode(ARRAYLENGTH), "ARRAY_LENGTH"),
				Arguments.of("newarray", new IntInsnNode(NEWARRAY, T_INT), "ARRAY_NEW:INT"),
				Arguments.of("anewarray", new TypeInsnNode(ANEWARRAY, "java/lang/String"), "ARRAY_NEW:" + STRING_TOKEN),
				Arguments.of("multianewarray", new MultiANewArrayInsnNode("[[I", 2), "ARRAY_NEW_MULTI:2:ARRAY[2]:INT"),

				// Operations
				Arguments.of("iadd", new InsnNode(IADD), "ARITH"),
				Arguments.of("dmul", new InsnNode(DMUL), "ARITH"),
				Arguments.of("lxor", new InsnNode(LXOR), "ARITH"),
				Arguments.of("iushr", new InsnNode(IUSHR), "ARITH"),
				Arguments.of("iinc", new IincInsnNode(0, 1), "ARITH:INT"),
				Arguments.of("ineg", new InsnNode(INEG), "UNARY"),
				Arguments.of("dneg", new InsnNode(DNEG), "UNARY"),
				Arguments.of("i2l", new InsnNode(I2L), "CONVERT"),
				Arguments.of("d2f", new InsnNode(D2F), "CONVERT"),
				Arguments.of("i2s", new InsnNode(I2S), "CONVERT"),
				Arguments.of("lcmp", new InsnNode(LCMP), "COMPARE"),
				Arguments.of("dcmpg", new InsnNode(DCMPG), "COMPARE"),

				// Flow
				Arguments.of("ifeq", new JumpInsnNode(IFEQ, new LabelNode()), "BRANCH"),
				Arguments.of("if_icmplt", new JumpInsnNode(IF_ICMPLT, new LabelNode()), "BRANCH"),
				Arguments.of("ifnull", new JumpInsnNode(IFNULL, new LabelNode()), "BRANCH"),
				Arguments.of("goto", new JumpInsnNode(GOTO, new LabelNode()), "GOTO"),
				Arguments.of("jsr", new JumpInsnNode(JSR, new LabelNode()), "GOTO"),
				Arguments.of("return", new InsnNode(RETURN), "RETURN"),
				Arguments.of("ireturn", new InsnNode(IRETURN), "RETURN"),
				Arguments.of("areturn", new InsnNode(ARETURN), "RETURN"),
				Arguments.of("athrow", new InsnNode(ATHROW), "THROW"),
				Arguments.of("monitorenter", new InsnNode(MONITORENTER), "MONITOR_ENTER"),
				Arguments.of("monitorexit", new InsnNode(MONITOREXIT), "MONITOR_EXIT"),
				Arguments.of("tableswitch 0", new TableSwitchInsnNode(0, -1, new LabelNode()), "SWITCH:0"),
				Arguments.of("tableswitch 2", new TableSwitchInsnNode(0, 1, new LabelNode(), new LabelNode(), new LabelNode()), "SWITCH:2-3"),
				Arguments.of("lookupswitch 1", new LookupSwitchInsnNode(new LabelNode(), new int[]{1}, new LabelNode[]{new LabelNode()}), "SWITCH:1"),

				// Types, fields and invokes
				Arguments.of("new", new TypeInsnNode(NEW, "java/lang/String"), "NEW:" + STRING_TOKEN),
				Arguments.of("checkcast", new TypeInsnNode(CHECKCAST, "java/util/List"), "CAST:" + LIST_TOKEN),
				Arguments.of("instanceof", new TypeInsnNode(INSTANCEOF, "java/util/List"), "INSTANCEOF:" + LIST_TOKEN),
				Arguments.of("getstatic", new FieldInsnNode(GETSTATIC, "a/B", "f", "I"), "FIELD_GET:INT"),
				Arguments.of("getfield", new FieldInsnNode(GETFIELD, "a/B", "f", "Ljava/lang/String;"), "FIELD_GET:" + STRING_TOKEN),
				Arguments.of("putstatic", new FieldInsnNode(PUTSTATIC, "a/B", "f", "J"), "FIELD_PUT:LONG"),
				Arguments.of("putfield", new FieldInsnNode(PUTFIELD, "a/B", "f", "[I"), "FIELD_PUT:ARRAY[1]:INT"),
				Arguments.of("invokestatic", new MethodInsnNode(INVOKESTATIC, "a/B", "m", "(IJ)Ljava/lang/String;"),
						"INVOKE:ARGS:2-3:INT,LONG,RET:" + STRING_TOKEN),
				Arguments.of("invokevirtual no args", new MethodInsnNode(INVOKEVIRTUAL, "a/B", "m", "()V"), "INVOKE:ARGS:0:RET:VOID"),
				Arguments.of("invokedynamic", new InvokeDynamicInsnNode("run", "(I)Ljava/lang/Runnable;",
								new org.objectweb.asm.Handle(H_INVOKESTATIC, "a/B", "bsm", "()V", false)),
						"INVOKE_DYNAMIC:ARGS:1:INT,RET:OBJECT:" + PackagePurpose.objectBucket("java/lang/Runnable")),

				// Stack shuffling and local variable access carries no meaning by itself
				Arguments.of("nop", new InsnNode(NOP), null),
				Arguments.of("pop", new InsnNode(POP), null),
				Arguments.of("pop2", new InsnNode(POP2), null),
				Arguments.of("dup", new InsnNode(DUP), null),
				Arguments.of("dup2_x1", new InsnNode(DUP2_X1), null),
				Arguments.of("swap", new InsnNode(SWAP), null),
				Arguments.of("iload", new VarInsnNode(ILOAD, 1), null),
				Arguments.of("astore", new VarInsnNode(ASTORE, 1), null)
		);
	}

	static Stream<Arguments> dexTokens() {
		Label label = new Label();
		var object = Types.instanceTypeFromInternalName("java/lang/String");
		var list = Types.instanceTypeFromInternalName("java/util/List");
		var method = Types.methodTypeFromDescriptor("(IJ)Ljava/lang/String;");
		Handle methodHandle = new Handle(Handle.KIND_INVOKE_STATIC, object, "m", Types.methodTypeFromDescriptor("(I)V"));
		Handle fieldHandle = new Handle(Handle.KIND_STATIC_GET, object, "f", Types.INT);
		return Stream.of(
				// Constants
				Arguments.of("const", new ConstInstruction(0, 1), "CONST:INT"),
				Arguments.of("const-wide", new ConstWideInstruction(Opcodes.CONST_WIDE, 0, 1L), "CONST:LONG"),
				Arguments.of("const-string", new ConstStringInstruction(0, "text"), "CONST:STRING"),
				Arguments.of("const-class", new ConstTypeInstruction(0, object), "CONST:TYPE:" + STRING_TOKEN),
				Arguments.of("const-method-type", new ConstMethodTypeInstruction(0, Types.methodTypeFromDescriptor("(I)V")),
						"CONST:METHOD:ARGS:1:INT,RET:VOID"),
				Arguments.of("const-method-handle invoke", new ConstMethodHandleInstruction(0, methodHandle),
						"CONST:HANDLE:ARGS:1:INT,RET:VOID"),
				Arguments.of("const-method-handle field", new ConstMethodHandleInstruction(0, fieldHandle), "CONST:HANDLE"),

				// Arrays
				Arguments.of("aget", new ArrayInstruction(0, 0, 1, 2), "ARRAY_GET"),
				Arguments.of("aput", new ArrayInstruction(Opcodes.APUT - Opcodes.AGET, 0, 1, 2), "ARRAY_PUT"),
				Arguments.of("aput-byte", new ArrayInstruction(Opcodes.APUT_BYTE - Opcodes.AGET, 0, 1, 2), "ARRAY_PUT"),
				Arguments.of("array-length", new ArrayLengthInstruction(0, 1), "ARRAY_LENGTH"),
				// The type operand of array creation is the array type, not the element type.
				Arguments.of("new-array", new NewArrayInstruction(0, 1, Types.arrayTypeFromDescriptor("[I")), "ARRAY_NEW:INT"),
				Arguments.of("new-array multi", new NewArrayInstruction(0, 1, Types.arrayTypeFromDescriptor("[[I")), "ARRAY_NEW:ARRAY[1]:INT"),
				Arguments.of("new-array objects", new NewArrayInstruction(0, 1, Types.arrayTypeFromDescriptor("[Ljava/lang/String;")),
						"ARRAY_NEW:" + STRING_TOKEN),
				Arguments.of("filled-new-array", new FilledNewArrayInstruction(Types.arrayTypeFromDescriptor("[Ljava/lang/String;"), 0, 1),
						"ARRAY_NEW_FILLED:" + STRING_TOKEN),
				Arguments.of("fill-array-data 1", new FillArrayDataInstruction(0, new byte[4], 4), "ARRAY_FILL:1"),
				Arguments.of("fill-array-data 8", new FillArrayDataInstruction(0, new byte[8], 1), "ARRAY_FILL:8-15"),
				Arguments.of("fill-array-data empty", new FillArrayDataInstruction(0, new byte[0], 0), "ARRAY_FILL:1"),

				// Operations
				Arguments.of("neg-int", new UnaryInstruction(Opcodes.NEG_INT, 0, 1), "UNARY"),
				Arguments.of("not-long", new UnaryInstruction(Opcodes.NOT_LONG, 0, 1), "UNARY"),
				Arguments.of("neg-double", new UnaryInstruction(Opcodes.NEG_DOUBLE, 0, 1), "UNARY"),
				Arguments.of("int-to-long", new UnaryInstruction(Opcodes.INT_TO_LONG, 0, 1), "CONVERT"),
				Arguments.of("double-to-float", new UnaryInstruction(Opcodes.DOUBLE_TO_FLOAT, 0, 1), "CONVERT"),
				Arguments.of("int-to-short", new UnaryInstruction(Opcodes.INT_TO_SHORT, 0, 1), "CONVERT"),
				Arguments.of("add-int", new BinaryInstruction(Opcodes.ADD_INT, 0, 1, 2), "ARITH"),
				Arguments.of("add-int/2addr", new Binary2AddrInstruction(Opcodes.ADD_INT_2ADDR, 0, 1), "ARITH"),
				Arguments.of("add-int/lit8", new BinaryLiteralInstruction(Opcodes.ADD_INT_LIT8, 0, 1, 2), "ARITH"),
				Arguments.of("add-int/lit8 in place", new BinaryLiteralInstruction(Opcodes.ADD_INT_LIT8, 1, 1, 1), "ARITH:INT"),
				Arguments.of("add-int/lit16 in place", new BinaryLiteralInstruction(Opcodes.ADD_INT_LIT16, 1, 1, 300), "ARITH:INT"),
				Arguments.of("mul-int/lit8 in place", new BinaryLiteralInstruction(Opcodes.MUL_INT_LIT8, 1, 1, 2), "ARITH"),
				Arguments.of("cmpl-float", new CompareInstruction(Opcodes.CMPL_FLOAT, 0, 1, 2), "COMPARE"),

				// Flow
				Arguments.of("if-eq", new BranchInstruction(0, 0, 1, label), "BRANCH"),
				Arguments.of("if-eqz", new BranchZeroInstruction(0, 0, label), "BRANCH"),
				Arguments.of("if-nez", new BranchZeroInstruction(1, 0, label), "BRANCH"),
				Arguments.of("goto", new GotoInstruction(Opcodes.GOTO, label), "GOTO"),
				Arguments.of("return-void", new ReturnInstruction(), "RETURN"),
				Arguments.of("return", new ReturnInstruction(0), "RETURN"),
				Arguments.of("throw", new ThrowInstruction(0), "THROW"),
				Arguments.of("monitor-enter", new MonitorInstruction(0, false), "MONITOR_ENTER"),
				Arguments.of("monitor-exit", new MonitorInstruction(0, true), "MONITOR_EXIT"),
				Arguments.of("packed-switch", new PackedSwitchInstruction(0, 0, List.of(label, label, label)), "SWITCH:2-3"),
				Arguments.of("packed-switch empty", new PackedSwitchInstruction(0, 0, List.of()), "SWITCH:0"),
				Arguments.of("sparse-switch", new SparseSwitchInstruction(0, Map.of(1, label)), "SWITCH:1"),

				// Types, fields and invokes
				Arguments.of("new-instance", new NewInstanceInstruction(0, object), "NEW:" + STRING_TOKEN),
				Arguments.of("check-cast", new CheckCastInstruction(0, list), "CAST:" + LIST_TOKEN),
				Arguments.of("instance-of", new InstanceOfInstruction(0, 1, list), "INSTANCEOF:" + LIST_TOKEN),
				Arguments.of("iget", new InstanceFieldInstruction(0, 0, 1, object, "f", Types.INT), "FIELD_GET:INT"),
				Arguments.of("iput", new InstanceFieldInstruction(Opcodes.IPUT - Opcodes.IGET, 0, 1, object, "f", Types.INT), "FIELD_PUT:INT"),
				Arguments.of("sget", new StaticFieldInstruction(0, 0, object, "f", object), "FIELD_GET:" + STRING_TOKEN),
				Arguments.of("sput", new StaticFieldInstruction(Opcodes.SPUT - Opcodes.SGET, 0, object, "f", object), "FIELD_PUT:" + STRING_TOKEN),
				Arguments.of("invoke-static", new InvokeInstruction(Invoke.STATIC, object, "m", method, 0, 1),
						"INVOKE:ARGS:2-3:INT,LONG,RET:" + STRING_TOKEN),
				Arguments.of("invoke-custom", new InvokeCustomInstruction(methodHandle, "run", Types.methodTypeFromDescriptor("(I)V"), List.of(), 0),
						"INVOKE_DYNAMIC:ARGS:1:INT,RET:VOID"),

				// Register shuffling and metadata carry no meaning by themselves
				Arguments.of("move", new MoveInstruction(Opcodes.MOVE, 0, 1), null),
				Arguments.of("move-object", new MoveObjectInstruction(Opcodes.MOVE_OBJECT, 0, 1), null),
				Arguments.of("move-wide", new MoveWideInstruction(Opcodes.MOVE_WIDE, 0, 1), null),
				Arguments.of("move-result", new MoveResultInstruction(Opcodes.MOVE_RESULT, 0, 1), null),
				Arguments.of("move-exception", new MoveExceptionInstruction(0), null),
				Arguments.of("nop", new NopInstruction(), null),
				Arguments.of("label", new Label(), null)
		);
	}
}
