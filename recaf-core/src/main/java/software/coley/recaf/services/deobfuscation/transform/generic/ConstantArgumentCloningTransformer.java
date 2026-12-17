package software.coley.recaf.services.deobfuscation.transform.generic;

import jakarta.annotation.Nonnull;
import jakarta.annotation.Nullable;
import jakarta.enterprise.context.Dependent;
import jakarta.inject.Inject;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.VarInsnNode;
import org.objectweb.asm.tree.analysis.Frame;
import software.coley.recaf.info.JvmClassInfo;
import software.coley.recaf.services.inheritance.InheritanceGraph;
import software.coley.recaf.services.inheritance.InheritanceGraphService;
import software.coley.recaf.services.transform.ClassTransformer;
import software.coley.recaf.services.transform.JvmClassTransformer;
import software.coley.recaf.services.transform.JvmTransformerContext;
import software.coley.recaf.services.transform.TransformationException;
import software.coley.recaf.services.transform.TransformationParameter;
import software.coley.recaf.util.AsmInsnUtil;
import software.coley.recaf.util.NameDescOwner;
import software.coley.recaf.util.analysis.value.IntValue;
import software.coley.recaf.util.analysis.value.LongValue;
import software.coley.recaf.util.analysis.value.ReValue;
import software.coley.recaf.workspace.model.Workspace;
import software.coley.recaf.workspace.model.bundle.JvmClassBundle;
import software.coley.recaf.workspace.model.resource.WorkspaceResource;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * A transformer that clones methods that are called with constant arguments, and rewrites those calls to target the clones.
 *
 * @author Matt Coley
 */
@Dependent
public class ConstantArgumentCloningTransformer implements JvmClassTransformer {
	public static final String IDENTIFIER = "peephole.data.argclone";
	public static final String KEY_MAX_CALLEE_SIZE = IDENTIFIER + ".max-callee-size";
	public static final String KEY_MAX_CLONES_PER_CALLEE = IDENTIFIER + ".max-clones-per-callee";
	public static final String KEY_MAX_TOTAL_CLONES = IDENTIFIER + ".max-total-clones";
	private static final int MAX_CLASS_METHODS = 60_000;

	private static final int DEFAULT_MAX_CALLEE_SIZE = 800;
	private static final int DEFAULT_MAX_CLONES_PER_CALLEE = 32;
	private static final int DEFAULT_MAX_TOTAL_CLONES = 2000;
	private static final TransformationParameter<Integer> MAX_CALLEE_SIZE_PARAMETER =
			new TransformationParameter<>(KEY_MAX_CALLEE_SIZE, int.class, DEFAULT_MAX_CALLEE_SIZE);
	private static final TransformationParameter<Integer> MAX_CLONES_PER_CALLEE_PARAMETER =
			new TransformationParameter<>(KEY_MAX_CLONES_PER_CALLEE, int.class, DEFAULT_MAX_CLONES_PER_CALLEE);
	private static final TransformationParameter<Integer> MAX_TOTAL_CLONES_PARAMETER =
			new TransformationParameter<>(KEY_MAX_TOTAL_CLONES, int.class, DEFAULT_MAX_TOTAL_CLONES);

	// Clones made so far in this phase, by callee then by the constants they preset.
	// Repeated passes use these to reuse clones, avoid cloning a clone, and stay within the budgets.
	private final Map<NameDescOwner, Map<List<Preset>, String>> clones = new HashMap<>();
	private final Set<NameDescOwner> cloneMethods = new HashSet<>();
	private final InheritanceGraphService graphService;
	private InheritanceGraph inheritanceGraph;

	@Inject
	public ConstantArgumentCloningTransformer(@Nonnull InheritanceGraphService graphService) {
		this.graphService = graphService;
	}

	@Override
	public void setup(@Nonnull JvmTransformerContext context, @Nonnull Workspace workspace) {
		inheritanceGraph = graphService.getOrCreateInheritanceGraph(workspace);
		clones.clear();
		cloneMethods.clear();
	}

	@Override
	public void setupPass(@Nonnull JvmTransformerContext context, @Nonnull Workspace workspace,
	                      @Nonnull WorkspaceResource resource) {
		// A clone lands in the callee's class while its call is rewritten in the caller's class. Both must be
		// recorded together, which per-class calls running in parallel cannot do.
		new Pass(context, resource).run();
	}

	@Override
	public void transform(@Nonnull JvmTransformerContext context, @Nonnull Workspace workspace,
	                      @Nonnull WorkspaceResource resource, @Nonnull JvmClassBundle bundle,
	                      @Nonnull JvmClassInfo initialClassState) {
		// All work is done in beginPass.
	}

	/**
	 * @param frame
	 * 		Frame before a call.
	 * @param desc
	 * 		Descriptor of the called method.
	 *
	 * @return The constant arguments, empty when there are none or the stack does not hold the arguments.
	 */
	@Nonnull
	private static List<Preset> readPresets(@Nonnull Frame<ReValue> frame, @Nonnull String desc) {
		Type[] types = Type.getArgumentTypes(desc);
		int stackSize = frame.getStackSize();
		if (stackSize < types.length)
			return List.of();

		// The frame holds one stack entry per value, including for 'long', unlike local variable slots.
		List<Preset> presets = new ArrayList<>();
		int slot = 0;
		for (int i = 0; i < types.length; i++) {
			Type type = types[i];
			ReValue value = frame.getStack(stackSize - types.length + i);
			if (isPresettable(type)) {
				if (type.getSort() == Type.LONG && value instanceof LongValue longValue && longValue.value().isPresent())
					presets.add(new Preset(slot, type, longValue.value().getAsLong()));
				else if (type.getSort() != Type.LONG && value instanceof IntValue intValue && intValue.value().isPresent())
					presets.add(new Preset(slot, type, intValue.value().getAsInt()));
			}
			slot += type.getSize();
		}
		return presets;
	}

	/**
	 * @param type
	 * 		Parameter type.
	 *
	 * @return {@code true} when the type is an integer kind that a constant can be preset for.
	 */
	private static boolean isPresettable(@Nonnull Type type) {
		return switch (type.getSort()) {
			case Type.BOOLEAN, Type.CHAR, Type.BYTE, Type.SHORT, Type.INT, Type.LONG -> true;
			default -> false;
		};
	}

	/**
	 * @param callee
	 * 		Method to copy.
	 * @param name
	 * 		Name of the copy.
	 * @param presets
	 * 		Parameters to preset.
	 *
	 * @return Copy of the method with the parameters set to their constants on entry.
	 */
	@Nonnull
	private static MethodNode copyWithPresets(@Nonnull MethodNode callee, @Nonnull String name, @Nonnull List<Preset> presets) {
		// Copying through the visitor remaps labels, try-catch blocks and local variables to the new instructions.
		String[] exceptions = callee.exceptions == null ? null : callee.exceptions.toArray(new String[0]);
		MethodNode clone = new MethodNode(callee.access | Opcodes.ACC_SYNTHETIC, name, callee.desc, callee.signature, exceptions);
		callee.accept(clone);

		// The copy is not part of the declared API, so it should not inherit what describes the original.
		clone.visibleAnnotations = null;
		clone.invisibleAnnotations = null;
		clone.visibleTypeAnnotations = null;
		clone.invisibleTypeAnnotations = null;
		clone.visibleParameterAnnotations = null;
		clone.invisibleParameterAnnotations = null;

		InsnList stores = new InsnList();
		for (Preset preset : presets) {
			stores.add(preset.type().getSort() == Type.LONG ?
					AsmInsnUtil.longToInsn(preset.value()) :
					AsmInsnUtil.intToInsn((int) preset.value()));
			stores.add(new VarInsnNode(preset.type().getOpcode(Opcodes.ISTORE), preset.slot()));
		}

		// Inserting at the very start keeps the presets ahead of any jump target at the head of the method.
		clone.instructions.insert(stores);
		clone.maxStack = Math.max(clone.maxStack, 2);
		return clone;
	}

	@Nonnull
	@Override
	public Set<Class<? extends ClassTransformer>> recommendedPredecessors() {
		// Arguments only become constants once earlier folding has computed them.
		return Set.of(OpaqueConstantFoldingTransformer.class, VariableFoldingTransformer.class);
	}

	@Nonnull
	@Override
	public Set<Class<? extends ClassTransformer>> recommendedSuccessors() {
		// Ideally, the clones can be used with call-result-inlining (now that the arguments are constant),
		// then they will become unused and can be removed. This is the intended use-case for this transformer.
		return Set.of(CallResultInliningTransformer.class, UnusedMemberRemovingTransformer.class);
	}

	@Nonnull
	@Override
	public String identifier() {
		return IDENTIFIER;
	}

	@Nonnull
	@Override
	public List<TransformationParameter<?>> getParameterDefinitions() {
		return List.of(MAX_CALLEE_SIZE_PARAMETER, MAX_CLONES_PER_CALLEE_PARAMETER, MAX_TOTAL_CLONES_PARAMETER);
	}

	@Nonnull
	@Override
	public String beforeExample() {
		return """
				static int decode(int x, int key) {
				  return x ^ (key << 2);
				}
				
				static int mix(int a, int b) {
				  return decode(a, 7) + decode(b, 9);
				}
				""";
	}

	@Nonnull
	@Override
	public String afterExample() {
		return """
				static int decode(int x, int key) {
				  return x ^ (key << 2);
				}
				
				static int decode$c1(int x, int key) {
				  key = 7; // Clone where key is effectively constant
				  return x ^ (key << 2);
				}
				
				static int decode$c2(int x, int key) {
				  key = 9; // The other effective constant case
				  return x ^ (key << 2);
				}
				
				static int mix(int a, int b) {
				  return decode$c1(a, 7) + decode$c2(b, 9);
				}
				""";
	}

	/**
	 * A constant argument of one call.
	 *
	 * @param slot
	 * 		Local variable slot of the parameter, which is two wide for {@code long} unlike analysis frames.
	 * @param type
	 * 		Type of the parameter.
	 * @param value
	 * 		Value of the constant.
	 */
	private record Preset(int slot, @Nonnull Type type, long value) {}

	/**
	 * A class in the workspace, with its bundle and model.
	 *
	 * @param bundle
	 * 		Bundle containing the class.
	 * @param info
	 * 		The class's model in the workspace.
	 * @param node
	 * 		Current state of the class.
	 */
	private record ClassEntry(@Nonnull JvmClassBundle bundle, @Nonnull JvmClassInfo info, @Nonnull ClassNode node) {}

	/**
	 * A call that passes at least one constant to a method that can be cloned.
	 *
	 * @param caller
	 * 		Class that contains the call.
	 * @param call
	 * 		The call instruction.
	 * @param callee
	 * 		Method being called.
	 * @param presets
	 * 		Parameters that are constant at this call site.
	 */
	private record CallSite(@Nonnull ClassEntry caller, @Nonnull MethodInsnNode call, @Nonnull NameDescOwner callee,
	                        @Nonnull List<Preset> presets) {}

	/**
	 * One run over the workspace.
	 */
	private final class Pass {
		private final JvmTransformerContext context;
		private final WorkspaceResource resource;
		private final int maxCalleeSize;
		private final int maxClonesPerCallee;
		private final int maxTotalClones;
		private final Map<String, ClassEntry> classes = new LinkedHashMap<>();
		private final Map<NameDescOwner, MethodNode> methods = new HashMap<>();
		private final Set<ClassEntry> changed = Collections.newSetFromMap(new IdentityHashMap<>());

		private Pass(@Nonnull JvmTransformerContext context, @Nonnull WorkspaceResource resource) {
			this.context = context;
			this.resource = resource;
			maxCalleeSize = context.getParameters().getInt(KEY_MAX_CALLEE_SIZE, DEFAULT_MAX_CALLEE_SIZE);
			maxClonesPerCallee = context.getParameters().getInt(KEY_MAX_CLONES_PER_CALLEE, DEFAULT_MAX_CLONES_PER_CALLEE);
			maxTotalClones = context.getParameters().getInt(KEY_MAX_TOTAL_CLONES, DEFAULT_MAX_TOTAL_CLONES);
		}

		/**
		 * Clones every callee that has a call site with constant arguments, then retargets those calls.
		 */
		private void run() {
			index();
			Map<NameDescOwner, MethodNode> callees = findCallees();
			if (callees.isEmpty())
				return;

			// Retarget calls only after every clone exists, so each clone is copied from an original body.
			Map<MethodInsnNode, String> retargets = new LinkedHashMap<>();
			for (CallSite site : findCallSites(callees)) {
				String cloneName = cloneFor(site, callees.get(site.callee()));
				if (cloneName != null) {
					retargets.put(site.call(), cloneName);
					changed.add(site.caller());
				}
			}
			retargets.forEach((call, cloneName) -> call.name = cloneName);

			for (ClassEntry entry : changed)
				context.setNode(entry.bundle(), entry.info(), entry.node());
		}

		/**
		 * Indexes all classes and methods in the resource, skipping any that are ambiguous.
		 */
		private void index() {
			// A class is ambiguous when it is present in multiple bundles (multi-release jars, shadowed dependencies, etc).
			Set<String> ambiguous = new HashSet<>();
			resource.jvmAllClassBundleStreamRecursive().forEach(bundle -> bundle.forEach(info -> {
				if (classes.containsKey(info.getName()))
					ambiguous.add(info.getName());
				else
					classes.put(info.getName(), new ClassEntry(bundle, info, context.getNode(bundle, info)));
			}));
			ambiguous.forEach(classes::remove);

			for (ClassEntry entry : classes.values())
				for (MethodNode method : entry.node().methods)
					methods.put(NameDescOwner.of(entry.node().name, method), method);
		}

		/**
		 * @return Methods that can be cloned, by key.
		 */
		@Nonnull
		private Map<NameDescOwner, MethodNode> findCallees() {
			Map<NameDescOwner, MethodNode> callees = new HashMap<>();
			methods.forEach((key, method) -> {
				// Only static non-abstract/native methods can be cloned.
				// An instance method needs a receiver, which is not easy to model for every call site.
				if ((method.access & Opcodes.ACC_STATIC) == 0 || method.instructions.size() == 0)
					return;

				// Don't want to clone giant junk methods.
				if (sizeOf(method) > maxCalleeSize)
					return;

				// Can't clone constructors or methods that are already clones.
				if (method.name.charAt(0) == '<' || cloneMethods.contains(key))
					return;

				for (Type type : Type.getArgumentTypes(method.desc)) {
					if (isPresettable(type)) {
						callees.put(key, method);
						return;
					}
				}
			});
			return callees;
		}

		/**
		 * @param callees
		 * 		Methods that can be cloned.
		 *
		 * @return Static calls to those methods that pass at least one constant.
		 */
		@Nonnull
		private List<CallSite> findCallSites(@Nonnull Map<NameDescOwner, MethodNode> callees) {
			List<CallSite> sites = new ArrayList<>();
			for (ClassEntry entry : classes.values()) {
				ClassNode node = entry.node();
				for (MethodNode method : node.methods) {
					// Analysis is the expensive part, so only analyze methods that call something clonable.
					if (!callsAny(method, callees))
						continue;

					// A method that cannot be analyzed has no known constants to offer.
					Frame<ReValue>[] frames;
					try {
						frames = context.analyze(inheritanceGraph, node, method);
					} catch (TransformationException ex) {
						continue;
					}

					// Collect all calls that pass at least one constant to a method that can be cloned.
					AbstractInsnNode[] instructions = method.instructions.toArray();
					for (int i = 0; i < instructions.length; i++) {
						if (!(instructions[i] instanceof MethodInsnNode call) || call.getOpcode() != Opcodes.INVOKESTATIC || frames[i] == null)
							continue;

						NameDescOwner callee = NameDescOwner.of(call);
						if (!callees.containsKey(callee))
							continue;

						List<Preset> presets = readPresets(frames[i], call.desc);
						if (!presets.isEmpty())
							sites.add(new CallSite(entry, call, callee, presets));
					}
				}
			}
			return sites;
		}

		/**
		 * @param site
		 * 		Call to give a clone.
		 * @param callee
		 * 		Method the call targets.
		 *
		 * @return Name of the clone the call should target, or {@code null} if the call should be left alone.
		 */
		@Nullable
		private String cloneFor(@Nonnull CallSite site, @Nonnull MethodNode callee) {
			NameDescOwner base = site.callee();
			ClassEntry owner = classes.get(base.owner());
			Map<List<Preset>, String> made = clones.getOrDefault(base, Map.of());
			String name = made.get(site.presets());
			if (name == null) {
				if (cloneMethods.size() >= maxTotalClones
						|| made.size() >= maxClonesPerCallee
						|| owner.node().methods.size() >= MAX_CLASS_METHODS)
					return null;

				// Names only need to be unique in the class, which may already hold clones from an earlier run.
				int index = made.size() + 1;
				do {
					name = base.name() + "$c" + index++;
				} while (methods.containsKey(new NameDescOwner(base.owner(), name, base.desc())));
			}

			// A clone made in an earlier pass is gone if its callers have since been folded away. Make it again.
			NameDescOwner key = new NameDescOwner(base.owner(), name, base.desc());
			if (!methods.containsKey(key)) {
				MethodNode clone = copyWithPresets(callee, name, site.presets());
				owner.node().methods.add(clone);
				methods.put(key, clone);
				clones.computeIfAbsent(base, k -> new HashMap<>()).put(site.presets(), name);
				cloneMethods.add(key);
				changed.add(owner);
			}
			return name;
		}

		/**
		 * @param method
		 * 		Method to scan.
		 * @param callees
		 * 		Methods that can be cloned.
		 *
		 * @return {@code true} when the method has a static call to any of the callees.
		 */
		private boolean callsAny(@Nonnull MethodNode method, @Nonnull Map<NameDescOwner, MethodNode> callees) {
			for (AbstractInsnNode insn : method.instructions)
				if (insn instanceof MethodInsnNode call
						&& call.getOpcode() == Opcodes.INVOKESTATIC
						&& callees.containsKey(NameDescOwner.of(call)))
					return true;
			return false;
		}

		/**
		 * @param method
		 * 		Method to check.
		 *
		 * @return Number of real instructions in the method.
		 */
		private static int sizeOf(@Nonnull MethodNode method) {
			int size = 0;
			for (AbstractInsnNode insn : method.instructions)
				if (insn.getOpcode() >= 0)
					size++;
			return size;
		}
	}
}
