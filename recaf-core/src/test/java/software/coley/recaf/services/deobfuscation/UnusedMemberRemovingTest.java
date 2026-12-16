package software.coley.recaf.services.deobfuscation;

import jakarta.annotation.Nonnull;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.Handle;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.InvokeDynamicInsnNode;
import org.objectweb.asm.tree.JumpInsnNode;
import org.objectweb.asm.tree.LabelNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import software.coley.recaf.info.JvmClassInfo;
import software.coley.recaf.info.member.FieldMember;
import software.coley.recaf.info.member.MethodMember;
import software.coley.recaf.services.deobfuscation.transform.generic.DeadCodeRemovingTransformer;
import software.coley.recaf.services.deobfuscation.transform.generic.UnusedMemberRemovingTransformer;
import software.coley.recaf.services.transform.JvmClassTransformer;
import software.coley.recaf.services.transform.JvmTransformResult;
import software.coley.recaf.services.transform.TransformationParameters;
import software.coley.recaf.util.Handles;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;
import static org.objectweb.asm.Opcodes.*;

/**
 * Tests for {@link UnusedMemberRemovingTransformer}.
 */
class UnusedMemberRemovingTest extends TransformerTestBase {
	private static final List<Class<? extends JvmClassTransformer>> TRANSFORMERS = List.of(UnusedMemberRemovingTransformer.class);

	@Test
	void removesUnreferencedPrivateMethodAndKeepsReferencedOne() {
		String asm = """
				.super java/lang/Object
				.class public Example {
				    .method public static entry ()V {
				        code: {
				        A:
				            invokestatic Example.used ()V
				            return
				        B:
				        }
				    }
				    .method private static used ()V {
				        code: {
				        A:
				            return
				        B:
				        }
				    }
				    .method private static orphan ()V {
				        code: {
				        A:
				            return
				        B:
				        }
				    }
				}
				""";
		validateAfterAssembly(asm, TRANSFORMERS, dis -> {
			// Remove the unreferenced method, but keep the referenced one.
			assertTrue(dis.contains(" used ()V"), "Referenced method was removed");
			assertFalse(dis.contains(" orphan ()V"), "Unreferenced method was kept");
		});
	}

	@Test
	void removesWholeDeadChainInOneRun() {
		String asm = """
				.super java/lang/Object
				.class public Example {
				    .method public static entry ()V {
				        code: {
				        A:
				            return
				        B:
				        }
				    }
				    .method private static a ()V {
				        code: {
				        A:
				            invokestatic Example.b ()V
				            return
				        B:
				        }
				    }
				    .method private static b ()V {
				        code: {
				        A:
				            invokestatic Example.c ()V
				            return
				        B:
				        }
				    }
				    .method private static c ()V {
				        code: {
				        A:
				            return
				        B:
				        }
				    }
				    .method private static loop ()V {
				        code: {
				        A:
				            invokestatic Example.loop ()V
				            return
				        B:
				        }
				    }
				}
				""";

		// We should be able to remove the whole chain of dead methods in one pass, even if they reference each other.
		validateAfterAssembly(asm, TRANSFORMERS, dis -> {
			assertTrue(dis.contains(" entry ()V"), "Entry point was removed");
			for (String dead : List.of("a", "b", "c", "loop"))
				assertFalse(dis.contains(" " + dead + " ()V"), "Dead method '" + dead + "' was kept");
		});
	}

	@Test
	void keepsMembersReachedThroughMethodHandles() {
		putClass("A", cls -> {
			method(cls, ACC_PUBLIC | ACC_STATIC, "entry", insns -> {
				// A lambda body is only referenced by the handle in the invokedynamic bootstrap arguments.
				Handle lambdaBody = new Handle(H_INVOKESTATIC, "A", "lambda$entry$0", "()V", false);
				insns.add(new InvokeDynamicInsnNode("run", "()Ljava/lang/Runnable;", Handles.META_FACTORY, Type.getMethodType("()V"), lambdaBody, Type.getMethodType("()V")));
				insns.add(new InsnNode(POP));

				// A constant method handle is the other way a member is named without a call instruction.
				insns.add(new LdcInsnNode(new Handle(H_INVOKESTATIC, "A", "viaLdc", "()V", false)));
				insns.add(new InsnNode(POP));
			});
			method(cls, ACC_PRIVATE | ACC_STATIC | ACC_SYNTHETIC, "lambda$entry$0", insns -> {});
			method(cls, ACC_PRIVATE | ACC_STATIC, "viaLdc", insns -> {});
			method(cls, ACC_PRIVATE | ACC_STATIC | ACC_SYNTHETIC, "lambda$entry$1", insns -> {});
		});

		transform(1);

		// Drop 'lambda$entry$1' since it is not referenced, but keep the other two.
		assertEquals(Set.of("entry", "lambda$entry$0", "viaLdc"), methods("A"));
	}

	@Test
	void resolvesReferencesThroughTheDeclaringClass() {
		putClass("A", cls -> {
			method(cls, ACC_PRIVATE | ACC_STATIC, "hidden", insns -> {});
			method(cls, ACC_PRIVATE | ACC_STATIC, "other", insns -> {});
		});
		putClass("B", cls -> {
			// A nest mate calling a private member of another class names that class as the owner.
			method(cls, ACC_PUBLIC | ACC_STATIC, "entry", insns -> call(insns, "A", "hidden"));

			// This has the same name and descriptor as a member of 'A' but is a different method.
			method(cls, ACC_PRIVATE | ACC_STATIC, "other", insns -> {});
			method(cls, ACC_PUBLIC | ACC_STATIC, "callsOwnOther", insns -> call(insns, "B", "other"));
		});

		transform(1);

		// Drop 'other' from 'A' since it is not referenced, but keep the other members.
		assertEquals(Set.of("hidden"), methods("A"));
		assertEquals(Set.of("entry", "other", "callsOwnOther"), methods("B"));
	}

	@Test
	void keepsMembersReferencedThroughSubclassOwner() {
		putClass("A", cls -> method(cls, ACC_PRIVATE, "secret", insns -> {}));
		putClass("B", cls -> {
			cls.superName = "A";
			method(cls, ACC_PUBLIC, "entry", insns -> {
				insns.add(new InsnNode(ACONST_NULL));
				insns.add(new MethodInsnNode(INVOKEVIRTUAL, "B", "secret", "()V", false));
			});
		});

		transform(1);

		// Keep 'secret' since it is referenced by a subclass, even though the owner of the call is the subclass.
		assertEquals(Set.of("secret"), methods("A"));
	}

	@Test
	void removesSyntheticStaticMethodsOfAnyAccessButNotRealApi() {
		putClass("A", cls -> {
			// Synthetic static methods can get removed
			method(cls, ACC_PUBLIC | ACC_STATIC | ACC_SYNTHETIC, "staticSynthetic", insns -> {});
			method(cls, ACC_PROTECTED | ACC_STATIC | ACC_SYNTHETIC | ACC_BRIDGE, "staticBridge", insns -> {});
			method(cls, ACC_PUBLIC | ACC_STATIC, "staticApi", insns -> {});

			// Synthetic instance methods get kept since we don't currently have a way to prove they are unused (calls on potential subclasses, etc)
			method(cls, ACC_PUBLIC | ACC_SYNTHETIC, "instanceSynthetic", insns -> {});
			method(cls, ACC_PUBLIC | ACC_BRIDGE, "instanceBridge", insns -> {});
			method(cls, ACC_PUBLIC, "instance", insns -> {});
		});

		transform(1);

		assertEquals(Set.of("instanceBridge", "instance", "instanceSynthetic", "staticApi"), methods("A"));
	}

	@Test
	void keepsImplicitlyCalledAndAnnotatedMembers() {
		putClass("A", cls -> {
			method(cls, ACC_PRIVATE, "readObject", "(Ljava/io/ObjectInputStream;)V", insns -> {});
			method(cls, ACC_PRIVATE, "readResolve", "()Ljava/lang/Object;", insns -> {
				insns.add(new InsnNode(ACONST_NULL));
				insns.add(new InsnNode(ARETURN));
			});
			MethodNode annotated = method(cls, ACC_PRIVATE | ACC_STATIC, "annotated", insns -> {});
			annotated.invisibleAnnotations = List.of(new AnnotationNode("LKeepMe;"));
			method(cls, ACC_PRIVATE | ACC_STATIC, "plain", insns -> {});
			cls.fields.add(new FieldNode(ACC_PRIVATE | ACC_STATIC | ACC_FINAL, "serialVersionUID", "J", null, 1L));
		});

		transform(1);

		// Implicitly referenced fields & methods are kept.
		assertEquals(Set.of("readObject", "readResolve", "annotated"), methods("A"));
		assertEquals(Set.of("serialVersionUID"), fields("A"));
	}

	@Test
	void respectsReflectionNamesUnlessDisabled() {
		Consumer<ClassNode> build = cls -> {
			method(cls, ACC_PUBLIC | ACC_STATIC, "entry", insns -> {
				insns.add(new LdcInsnNode("hidden"));
				insns.add(new InsnNode(POP));
			});
			method(cls, ACC_PRIVATE | ACC_STATIC, "hidden", insns -> {});
		};
		putClass("A", build);

		// The name of the member is used as a string, which is how reflection would look it up.
		//
		// We don't do any actual reflection in the class, but trying to simulate if the code actually uses reflection
		// would be a huge PITA.
		transform(1);
		assertEquals(Set.of("entry", "hidden"), methods("A"));

		// We can of course disable the reflection name check, and then the hidden method is removed.
		clearClasses();
		putClass("A", build);
		transform(1, Map.of(UnusedMemberRemovingTransformer.KEY_RESPECT_REFLECTION, false));
		assertEquals(Set.of("entry"), methods("A"));
	}

	@Test
	void removesUnreferencedFieldsOnly() {
		String asm = """
				.super java/lang/Object
				.class public Example {
				    .field private static unused I
				    .field private static read I
				    .field private static onlyInDeadMethod I
				    .field public static synthetic generated I
				    .field public static api I
				    .method public static entry ()V {
				        code: {
				        A:
				            getstatic Example.read I
				            pop
				            return
				        B:
				        }
				    }
				    .method private static dead ()V {
				        code: {
				        A:
				            getstatic Example.onlyInDeadMethod I
				            pop
				            return
				        B:
				        }
				    }
				}
				""";
		validateAfterAssembly(asm, TRANSFORMERS, dis -> {
			assertTrue(dis.contains(" read I"), "Referenced field was removed");
			assertTrue(dis.contains(" api I"), "Public field was removed");
			assertFalse(dis.contains(" unused I"), "Unreferenced field was kept");
			assertFalse(dis.contains(" generated I"), "Synthetic field was kept");
			assertFalse(dis.contains(" onlyInDeadMethod I"), "Field only used by a dead method was kept");
			assertFalse(dis.contains(" dead ()V"), "Dead method was kept");
		});
	}

	@Test
	void reportsNoWorkWhenNothingIsRemovable() {
		String asm = """
				.super java/lang/Object
				.class public Example {
				    .method public static entry ()V {
				        code: {
				        A:
				            invokestatic Example.used ()V
				            return
				        B:
				        }
				    }
				    .method private static used ()V {
				        code: {
				        A:
				            return
				        B:
				        }
				    }
				}
				""";
		validateNoTransformation(asm, TRANSFORMERS);
	}

	@Test
	void analyzesAgainOnLaterPassesAfterOtherTransformersChangedTheCode() {
		putClass("A", cls -> {
			method(cls, ACC_PUBLIC | ACC_STATIC, "entry", insns -> {
				// The only call to 'dead' sits in code that is unreachable once dead code is removed.
				LabelNode end = new LabelNode();
				insns.add(new JumpInsnNode(GOTO, end));
				call(insns, "A", "dead");
				insns.add(end);
			});
			method(cls, ACC_PRIVATE | ACC_STATIC, "dead", insns -> {});
		});
		putClass("B", cls -> method(cls, ACC_PUBLIC | ACC_STATIC, "other", insns -> {}));

		// Members are examined before the code is cleaned,
		// so only a second analysis can see the member is unused.
		JvmTransformResult result = assertDoesNotThrow(() -> newApplier(3)
				.transformJvm(List.of(UnusedMemberRemovingTransformer.class, DeadCodeRemovingTransformer.class)));
		assertTrue(result.getTransformerFailures().isEmpty());
		result.apply();

		assertEquals(Set.of("entry"), methods("A"));
		assertEquals(Set.of("other"), methods("B"));
	}

	private void transform(int passes) {
		transform(passes, Map.of());
	}

	private void transform(int passes, @Nonnull Map<String, Object> parameters) {
		JvmTransformResult result = assertDoesNotThrow(() ->
				newApplier(passes).transformJvm(TRANSFORMERS, new TransformationParameters(parameters)));
		assertTrue(result.getTransformerFailures().isEmpty(), "There were transformation failures");
		result.apply();
	}

	@Nonnull
	private Set<String> methods(@Nonnull String className) {
		JvmClassInfo cls = get(className);
		return cls.getMethods().stream().map(MethodMember::getName)
				.filter(name -> !name.equals("<init>")).collect(Collectors.toSet());
	}

	@Nonnull
	private Set<String> fields(@Nonnull String className) {
		return get(className).getFields().stream().map(FieldMember::getName).collect(Collectors.toSet());
	}

	@Nonnull
	private static MethodNode method(@Nonnull ClassNode cls, int access, @Nonnull String name, @Nonnull Consumer<InsnList> body) {
		return method(cls, access, name, "()V", body);
	}

	@Nonnull
	private static MethodNode method(@Nonnull ClassNode cls, int access, @Nonnull String name, @Nonnull String desc,
	                                 @Nonnull Consumer<InsnList> body) {
		MethodNode method = new MethodNode(access, name, desc, null, null);
		body.accept(method.instructions);
		if (desc.endsWith(")V"))
			method.instructions.add(new InsnNode(Opcodes.RETURN));
		method.maxStack = 4;
		method.maxLocals = 4;
		cls.methods.add(method);
		return method;
	}

	private static void call(@Nonnull InsnList insns, @Nonnull String owner, @Nonnull String name) {
		insns.add(new MethodInsnNode(INVOKESTATIC, owner, name, "()V", false));
	}
}
