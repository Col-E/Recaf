package software.coley.recaf.services.deobfuscation;

import jakarta.annotation.Nonnull;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.VarInsnNode;
import software.coley.recaf.services.deobfuscation.transform.generic.ConstantArgumentCloningTransformer;
import software.coley.recaf.services.deobfuscation.transform.generic.OpaqueConstantFoldingTransformer;
import software.coley.recaf.services.deobfuscation.transform.generic.UnusedMemberRemovingTransformer;
import software.coley.recaf.services.deobfuscation.transform.generic.VariableFoldingTransformer;
import software.coley.recaf.services.transform.JvmClassTransformer;
import software.coley.recaf.services.transform.JvmTransformResult;
import software.coley.recaf.services.transform.TransformationParameters;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;
import static org.objectweb.asm.Opcodes.*;

/**
 * Tests for {@link ConstantArgumentCloningTransformer}.
 */
class ConstantArgumentCloningTest extends TransformerTestBase {
	private static final List<Class<? extends JvmClassTransformer>> CLONING = List.of(ConstantArgumentCloningTransformer.class);
	private static final List<Class<? extends JvmClassTransformer>> CLONING_AND_FOLDING = List.of(
			ConstantArgumentCloningTransformer.class,
			VariableFoldingTransformer.class,
			OpaqueConstantFoldingTransformer.class);
	private static final int INPUT = 12345;

	/** {@code static int callee(int x, int key) { return x ^ (key << 2); }} */
	private static final String KEYED_XOR = """
			.method public static callee (II)I {
			    parameters: { x, key },
			    code: {
			    A:
			        iload x
			        iload key
			        iconst_2
			        ishl
			        ixor
			        ireturn
			    B:
			    }
			}
			""";

	@Test
	void clonesPerDistinctConstantAndFoldsThem() {
		String asm = example(KEYED_XOR, """
				.method public static run ()I {
				    code: {
				    A:
				        getstatic Example.input I
				        bipush 7
				        invokestatic Example.callee (II)I
				        getstatic Example.input I
				        bipush 9
				        invokestatic Example.callee (II)I
				        iadd
				        ireturn
				    B:
				    }
				}
				""");
		assemble(asm, true);
		Object before = invokeStatic(CLASS_NAME, "run", CLASS_NAME);

		// Folding runs after cloning in each pass, and clones from earlier passes must be reused rather than repeated.
		transform(CLONING_AND_FOLDING, 3, Map.of());

		// One clone per distinct constant, and the original is left alone for any other caller.
		List<String> clones = methodClones("callee");
		assertEquals(2, clones.size(), "Expected a clone per constant, got " + methods());
		assertEquals(5, methods().size(), "Expected <clinit>, run, callee and the two clones, got " + methods());
		assertTrue(hasOpcode("callee", ISHL), "The original must be untouched");
		for (String clone : clones) {
			assertFalse(hasOpcode(clone, ISHL), "The preset key should have been folded away in " + clone);
			assertNotEquals(0, method(clone).access & ACC_SYNTHETIC, "Clones are generated, not part of the declared API");
		}
		assertEquals(before, invokeStatic(CLASS_NAME, "run", CLASS_NAME));
	}

	@Test
	void sameConstantsShareOneClone() {
		String asm = example(KEYED_XOR, """
				.method public static run ()I {
				    code: {
				    A:
				        getstatic Example.input I
				        bipush 7
				        invokestatic Example.callee (II)I
				        getstatic Example.input I
				        bipush 7
				        invokestatic Example.callee (II)I
				        iadd
				        ireturn
				    B:
				    }
				}
				""");
		assemble(asm, true);

		transform(CLONING, 3, Map.of());

		assertEquals(1, methodClones("callee").size());
	}

	@Test
	void leavesCallsWithoutConstantArgumentsAlone() {
		String asm = example(KEYED_XOR, """
				.method public static run ()I {
				    code: {
				    A:
				        getstatic Example.input I
				        getstatic Example.input I
				        invokestatic Example.callee (II)I
				        ireturn
				    B:
				    }
				}
				""");

		validateNoTransformation(asm, CLONING);
	}

	@Test
	void presetsWideParametersIntoTheRightSlots() {
		// Parameters are (int a, long b, int c, long d), so the local slots are 0, 1-2, 3 and 4-5.
		String asm = example("""
				.method public static callee (IJIJ)J {
				    parameters: { a, b, c, d },
				    code: {
				    A:
				        iload a
				        i2l
				        lload b
				        ldc 3L
				        lmul
				        ladd
				        iload c
				        i2l
				        ladd
				        lload d
				        ladd
				        lreturn
				    B:
				    }
				}
				""", """
				.method public static run ()J {
				    code: {
				    A:
				        getstatic Example.input I
				        ldc 5L
				        bipush 9
				        ldc 11L
				        invokestatic Example.callee (IJIJ)J
				        lreturn
				    B:
				    }
				}
				""");
		assemble(asm, true);
		assertEquals(INPUT + 15 + 9 + 11L, invokeStatic(CLASS_NAME, "run", CLASS_NAME));

		// Only the first argument is unknown.
		// The others are constants, with a narrow one between the two wide ones.
		transform(CLONING, 1, Map.of());

		// Analysis frames hold one entry per value, while locals hold two slots per long.
		// Mixing them up reads the wrong arguments or writes the presets to the wrong slots.
		List<String> clones = methodClones("callee");
		assertEquals(1, clones.size());
		List<Integer> storeSlots = new ArrayList<>();
		for (AbstractInsnNode insn : method(clones.getFirst()).instructions)
			if (insn.getOpcode() == LSTORE || insn.getOpcode() == ISTORE)
				storeSlots.add(((VarInsnNode) insn).var);
		assertEquals(List.of(1, 3, 4), storeSlots);
		assertEquals(INPUT + 15 + 9 + 11L, invokeStatic(CLASS_NAME, "run", CLASS_NAME));
	}

	@Test
	void keysThatDifferOnlyInIgnoredBitsGetTheirOwnClones() {
		// The callee only uses 'key << 2', so these two keys behave the same, and agreeing on one value is not possible.
		String asm = example(KEYED_XOR, """
				.method public static run ()I {
				    code: {
				    A:
				        getstatic Example.input I
				        bipush 7
				        invokestatic Example.callee (II)I
				        getstatic Example.input I
				        ldc 1073741831
				        invokestatic Example.callee (II)I
				        iadd
				        ireturn
				    B:
				    }
				}
				""");
		assemble(asm, true);
		Object before = invokeStatic(CLASS_NAME, "run", CLASS_NAME);

		transform(CLONING_AND_FOLDING, 3, Map.of());

		assertEquals(2, methodClones("callee").size());
		assertEquals(before, invokeStatic(CLASS_NAME, "run", CLASS_NAME));
	}

	@Test
	void recursionPassingTheSameConstantReusesItsClone() {
		assemble(recursion(), true);
		Object before = invokeStatic(CLASS_NAME, "run", CLASS_NAME);

		// 'run' passes 3 and the recursive call passes 5, and each of those gets one clone however many passes run.
		transform(CLONING, 6, Map.of());

		assertEquals(2, methodClones("callee").size());
		assertEquals(before, invokeStatic(CLASS_NAME, "run", CLASS_NAME));
	}

	@Test
	void stopsAtClonesPerCalleeLimit() {
		assemble(recursion(), true);
		Object before = invokeStatic(CLASS_NAME, "run", CLASS_NAME);

		transform(CLONING, 6, Map.of(ConstantArgumentCloningTransformer.KEY_MAX_CLONES_PER_CALLEE, 1));

		// Calls that cannot get a clone keep calling the original.
		assertEquals(1, methodClones("callee").size());
		assertEquals(before, invokeStatic(CLASS_NAME, "run", CLASS_NAME));
	}

	@Test
	void stopsAtTotalClonesLimit() {
		assemble(recursion(), true);

		transform(CLONING, 6, Map.of(ConstantArgumentCloningTransformer.KEY_MAX_TOTAL_CLONES, 0));

		assertEquals(0, methodClones("callee").size());
	}

	@Test
	void doesNotCloneMethodsOverTheSizeLimit() {
		String asm = example(KEYED_XOR, """
				.method public static run ()I {
				    code: {
				    A:
				        getstatic Example.input I
				        bipush 7
				        invokestatic Example.callee (II)I
				        ireturn
				    B:
				    }
				}
				""");
		assemble(asm, true);

		// The callee has 6 instructions, which is over the limit given here.
		JvmTransformResult result = assertDoesNotThrow(() -> newApplier().transformJvm(CLONING,
				new TransformationParameters(Map.of(ConstantArgumentCloningTransformer.KEY_MAX_CALLEE_SIZE, 3))));

		assertTrue(result.getTransformerFailures().isEmpty());
		assertTrue(result.getTransformedClasses().isEmpty());
	}

	@Test
	void doesNotCloneInstanceMethods() {
		// The argument is constant, but overriding makes the target of a virtual call unknowable.
		String asm = example("""
				.method public instance (I)I {
				    parameters: { x },
				    code: {
				    A:
				        iload x
				        ireturn
				    B:
				    }
				}
				""", """
				.method public static run (LExample;)I {
				    parameters: { self },
				    code: {
				    A:
				        aload self
				        bipush 5
				        invokevirtual Example.instance (I)I
				        ireturn
				    B:
				    }
				}
				""");

		validateNoTransformation(asm, CLONING);
	}

	@Test
	void copiesExceptionHandlersIntoEveryClone() {
		// safeDiv(a, b) = a / b, or -1 when the division throws
		String asm = example("""
				.method public static safeDiv (II)I {
				    parameters: { a, b },
				    exceptions: { { TRY, END, HANDLER, Ljava/lang/ArithmeticException; } },
				    code: {
				    TRY:
				        iload a
				        iload b
				        idiv
				    END:
				        ireturn
				    HANDLER:
				        pop
				        iconst_m1
				        ireturn
				    FINISH:
				    }
				}
				""", """
				.method public static run ()I {
				    code: {
				    A:
				        getstatic Example.input I
				        iconst_0
				        invokestatic Example.safeDiv (II)I
				        getstatic Example.input I
				        iconst_2
				        invokestatic Example.safeDiv (II)I
				        iadd
				        ireturn
				    B:
				    }
				}
				""");
		assemble(asm, true);
		Object before = invokeStatic(CLASS_NAME, "run", CLASS_NAME);

		transform(CLONING, 1, Map.of());

		// Two clones copied from one body must not share labels, or the second would jump into the first.
		List<String> clones = methodClones("safeDiv");
		assertEquals(2, clones.size());
		for (String clone : clones)
			assertEquals(1, method(clone).tryCatchBlocks.size());
		assertEquals(before, invokeStatic(CLASS_NAME, "run", CLASS_NAME));
	}

	@Test
	void leavesOnlyClonesOncePrivateOriginalsArePruned() {
		String asm = example(KEYED_XOR.replace("public static", "private static"), """
				.method public static run ()I {
				    code: {
				    A:
				        getstatic Example.input I
				        bipush 7
				        invokestatic Example.callee (II)I
				        ireturn
				    B:
				    }
				}
				""");
		assemble(asm, true);
		Object before = invokeStatic(CLASS_NAME, "run", CLASS_NAME);

		// The clone is only reachable once the call is rewritten, and the original is only removable after that.
		transform(List.of(ConstantArgumentCloningTransformer.class, UnusedMemberRemovingTransformer.class), 2, Map.of());

		assertFalse(methods().contains("callee"), "The orphaned original should be removed");
		assertEquals(1, methodClones("callee").size());
		assertEquals(before, invokeStatic(CLASS_NAME, "run", CLASS_NAME));
	}

	/**
	 * @return Class with a recursive {@code callee(n, k)} returning {@code n < 2 ? k : callee(n - 1, 5)},
	 * called by {@code run} with a small non-constant {@code n} and {@code k = 3}.
	 */
	@Nonnull
	private static String recursion() {
		return example("""
				.method public static callee (II)I {
				    parameters: { n, k },
				    code: {
				    A:
				        iload n
				        iconst_2
				        if_icmpge RECURSE
				        iload k
				        ireturn
				    RECURSE:
				        iload n
				        iconst_1
				        isub
				        iconst_5
				        invokestatic Example.callee (II)I
				        ireturn
				    B:
				    }
				}
				""", """
				.method public static run ()I {
				    code: {
				    A:
				        getstatic Example.input I
				        bipush 15
				        iand
				        iconst_3
				        invokestatic Example.callee (II)I
				        ireturn
				    B:
				    }
				}
				""");
	}

	/**
	 * @param members
	 * 		Methods to add to the class.
	 *
	 * @return Class with a static {@code input} field, set to a value no test passes as a constant.
	 */
	@Nonnull
	private static String example(@Nonnull String... members) {
		return """
				.super java/lang/Object
				.class public Example {
				    .field static input I
				    .method static <clinit> ()V {
				        code: {
				        A:
				            sipush %d
				            putstatic Example.input I
				            return
				        B:
				        }
				    }
				%s
				}
				""".formatted(INPUT, String.join("\n", members));
	}

	private void transform(@Nonnull List<Class<? extends JvmClassTransformer>> transformers, int passes,
	                       @Nonnull Map<String, Object> parameters) {
		JvmTransformResult result = assertDoesNotThrow(() ->
				newApplier(passes).transformJvm(transformers, new TransformationParameters(parameters)));
		assertTrue(result.getTransformerFailures().isEmpty(), "There were transformation failures");
		result.apply();
	}

	@Nonnull
	private Set<String> methods() {
		return node().methods.stream()
				.map(m -> m.name)
				.collect(Collectors.toSet());
	}

	@Nonnull
	private List<String> methodClones(@Nonnull String base) {
		// Regex match cloned method name patterns
		return node().methods.stream().map(m -> m.name)
				.filter(name -> name.matches(Pattern.quote(base) + "\\$c[0-9]+"))
				.sorted()
				.toList();
	}

	@Nonnull
	private MethodNode method(@Nonnull String name) {
		return node().methods.stream()
				.filter(m -> m.name.equals(name))
				.findFirst().orElseThrow();
	}

	private boolean hasOpcode(@Nonnull String method, int opcode) {
		for (AbstractInsnNode insn : method(method).instructions)
			if (insn.getOpcode() == opcode)
				return true;
		return false;
	}

	@Nonnull
	private ClassNode node() {
		ClassNode node = new ClassNode();
		new ClassReader(get(CLASS_NAME).getBytecode()).accept(node, 0);
		return node;
	}
}
