package software.coley.recaf.services.deobfuscation.transform.generic;

import jakarta.annotation.Nonnull;
import jakarta.annotation.Nullable;
import jakarta.enterprise.context.Dependent;
import jakarta.inject.Inject;
import org.objectweb.asm.ConstantDynamic;
import org.objectweb.asm.Handle;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.FieldNode;
import org.objectweb.asm.tree.InvokeDynamicInsnNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TypeAnnotationNode;
import software.coley.recaf.info.JvmClassInfo;
import software.coley.recaf.services.inheritance.InheritanceGraph;
import software.coley.recaf.services.inheritance.InheritanceGraphService;
import software.coley.recaf.services.transform.ClassTransformer;
import software.coley.recaf.services.transform.JvmClassTransformer;
import software.coley.recaf.services.transform.JvmTransformerContext;
import software.coley.recaf.services.transform.TransformationException;
import software.coley.recaf.services.transform.TransformationParameter;
import software.coley.recaf.util.NameTypePair;
import software.coley.recaf.workspace.model.Workspace;
import software.coley.recaf.workspace.model.bundle.JvmClassBundle;
import software.coley.recaf.workspace.model.resource.WorkspaceResource;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * A transformer that removes private and synthetic members that nothing in the workspace references.
 *
 * @author Matt Coley
 */
@Dependent
public class UnusedMemberRemovingTransformer implements JvmClassTransformer {
	public static final String IDENTIFIER = "cleanup.unusedmembers";
	public static final String KEY_RESPECT_REFLECTION = IDENTIFIER + ".respect-reflection";

	private static final Set<String> IMPLICIT_MEMBER_NAMES = Set.of(
			"readObject",
			"writeObject",
			"readResolve",
			"writeReplace",
			"readObjectNoData",
			"$deserializeLambda$",
			"serialVersionUID"
	);

	private static final boolean DEFAULT_RESPECT_REFLECTION = true;
	private static final TransformationParameter<Boolean> RESPECT_REFLECTION_PARAMETER =
			new TransformationParameter<>(KEY_RESPECT_REFLECTION, boolean.class, DEFAULT_RESPECT_REFLECTION);

	private final InheritanceGraphService graphService;
	private final Set<String> visitedThisPass = new HashSet<>();
	private InheritanceGraph inheritanceGraph;
	private Removals removals;

	@Inject
	public UnusedMemberRemovingTransformer(@Nonnull InheritanceGraphService graphService) {
		this.graphService = graphService;
	}

	@Override
	public void setup(@Nonnull JvmTransformerContext context, @Nonnull Workspace workspace) {
		inheritanceGraph = graphService.getOrCreateInheritanceGraph(workspace);
		visitedThisPass.clear();
		removals = null;
	}

	@Override
	public void transform(@Nonnull JvmTransformerContext context, @Nonnull Workspace workspace,
	                      @Nonnull WorkspaceResource resource, @Nonnull JvmClassBundle bundle,
	                      @Nonnull JvmClassInfo initialClassState) throws TransformationException {
		String className = initialClassState.getName();
		Removals removals = getRemovals(context, resource, className);
		if (removals.isEmpty())
			return;

		// Each class only removes its own members, so classes skipped by the feedback predicate stay untouched.
		ClassNode node = context.getNode(bundle, initialClassState);
		boolean methodsRemoved = node.methods.removeIf(method ->
				removals.methods().contains(new MemberKey(className, method.name, method.desc)));
		boolean fieldsRemoved = node.fields.removeIf(field ->
				removals.fields().contains(new MemberKey(className, field.name, field.desc)));
		if (methodsRemoved || fieldsRemoved)
			context.setNode(bundle, initialClassState, node);
	}

	/**
	 * @param context
	 * 		Transformation context to read current class states from.
	 * @param resource
	 * 		Resource to analyze.
	 * @param className
	 * 		Name of the class currently being transformed.
	 *
	 * @return Members to remove in the current pass.
	 */
	@Nonnull
	private synchronized Removals getRemovals(@Nonnull JvmTransformerContext context, @Nonnull WorkspaceResource resource,
	                                          @Nonnull String className) {
		// If we're seeing the same class again, then we are in a new pass and need to reset the analysis state.
		if (!visitedThisPass.add(className)) {
			visitedThisPass.clear();
			visitedThisPass.add(className);
			removals = null;
		}

		// If we haven't run the analysis yet, do so now.
		// The analysis is expensive, so we only want to do it once per pass.
		if (removals == null) {
			boolean respectReflection = context.getParameters().getBoolean(KEY_RESPECT_REFLECTION, DEFAULT_RESPECT_REFLECTION);

			List<ClassNode> nodes = new ArrayList<>();
			resource.jvmAllClassBundleStreamRecursive().forEach(bundle -> bundle.forEach(info -> nodes.add(context.getNode(bundle, info))));
			removals = new Analysis(inheritanceGraph, respectReflection, nodes).run();
		}
		return removals;
	}

	@Nonnull
	@Override
	public Set<Class<? extends ClassTransformer>> recommendedPredecessors() {
		// Members only become unreferenced once the code that called them has been folded or removed.
		return Set.of(CallResultInliningTransformer.class, OpaqueConstantFoldingTransformer.class,
				DeadCodeRemovingTransformer.class);
	}

	@Nonnull
	@Override
	public String identifier() {
		return IDENTIFIER;
	}

	@Nonnull
	@Override
	public List<TransformationParameter<?>> getParameterDefinitions() {
		return List.of(RESPECT_REFLECTION_PARAMETER);
	}

	@Nonnull
	@Override
	public String beforeExample() {
		return """
				private static int helper(int x) { return x * 31; } // Nothing calls this any more
				
				public static int mix(int a) {
				  return a * 31;
				}
				""";
	}

	@Nonnull
	@Override
	public String afterExample() {
		return """
				public static int mix(int a) {
				  return a * 31;
				}
				""";
	}

	/**
	 * One reachability run over a snapshot of the workspace.
	 */
	private static final class Analysis {
		private final InheritanceGraph graph;
		private final boolean respectReflection;
		private final List<ClassNode> nodes;

		// Candidates indexed by name and descriptor, since references name the member through some owner
		// that may only inherit the declaration.
		private final Map<NameTypePair, List<MemberKey>> methodCandidates = new HashMap<>();
		private final Map<NameTypePair, List<MemberKey>> fieldCandidates = new HashMap<>();

		// Class versions of the same name (multi-release jars) share keys, so one key can have several bodies.
		private final Map<MemberKey, List<MethodNode>> candidateBodies = new HashMap<>();
		private final Set<MemberKey> liveMethods = new HashSet<>();
		private final Set<MemberKey> liveFields = new HashSet<>();
		private final Deque<MethodNode> worklist = new ArrayDeque<>();

		private Analysis(@Nonnull InheritanceGraph graph, boolean respectReflection, @Nonnull List<ClassNode> nodes) {
			this.graph = graph;
			this.respectReflection = respectReflection;
			this.nodes = nodes;
		}

		/**
		 * @return Candidates that nothing live references.
		 */
		@Nonnull
		private Removals run() {
			Set<String> reflectiveNames = respectReflection ? collectStringConstants() : Set.of();
			collectCandidates(reflectiveNames);

			// Nothing to prove if no member is eligible for removal.
			if (methodCandidates.isEmpty() && fieldCandidates.isEmpty())
				return new Removals(Set.of(), Set.of());

			// Everything that is not a candidate is live, so scan those bodies first.
			for (ClassNode node : nodes) {
				if (node.outerMethod != null)
					markMethod(node.outerClass, node.outerMethod, node.outerMethodDesc);
				for (MethodNode method : node.methods)
					if (!isCandidateKey(methodCandidates, new MemberKey(node.name, method.name, method.desc)))
						scan(method);
			}

			// Candidates are scanned only once something live reaches them.
			while (!worklist.isEmpty())
				scan(worklist.poll());

			// Whatever was never reached is dead.
			return new Removals(unreached(methodCandidates, liveMethods), unreached(fieldCandidates, liveFields));
		}

		/**
		 * @param candidates
		 * 		Candidates to check.
		 * @param live
		 * 		Members that were reached.
		 *
		 * @return Candidates that were never reached.
		 */
		@Nonnull
		private static Set<MemberKey> unreached(@Nonnull Map<NameTypePair, List<MemberKey>> candidates, @Nonnull Set<MemberKey> live) {
			Set<MemberKey> dead = new HashSet<>();
			for (List<MemberKey> keys : candidates.values())
				for (MemberKey key : keys)
					if (!live.contains(key))
						dead.add(key);
			return dead;
		}

		/**
		 * Gathers candidates, leaving out any that need to be treated as live for a reason other than a bytecode reference.
		 *
		 * @param reflectiveNames
		 * 		Strings found in the workspace.
		 * 		A member named by one of them may be looked up reflectively.
		 */
		private void collectCandidates(@Nonnull Set<String> reflectiveNames) {
			// A key shared with a non-candidate in another version of the class must stay.
			Set<MemberKey> blockedMethods = new HashSet<>();
			Set<MemberKey> blockedFields = new HashSet<>();
			for (ClassNode node : nodes) {
				for (MethodNode method : node.methods) {
					MemberKey key = new MemberKey(node.name, method.name, method.desc);
					if (!isCandidate(method) || reflectiveNames.contains(method.name)) {
						blockedMethods.add(key);
						continue;
					}
					methodCandidates.computeIfAbsent(new NameTypePair(method.name, method.desc), k -> new ArrayList<>()).add(key);
					candidateBodies.computeIfAbsent(key, k -> new ArrayList<>()).add(method);
				}
				for (FieldNode field : node.fields) {
					MemberKey key = new MemberKey(node.name, field.name, field.desc);
					if (!isCandidate(field) || reflectiveNames.contains(field.name))
						blockedFields.add(key);
					else
						fieldCandidates.computeIfAbsent(new NameTypePair(field.name, field.desc), k -> new ArrayList<>()).add(key);
				}
			}
			dropBlocked(methodCandidates, blockedMethods);
			dropBlocked(fieldCandidates, blockedFields);
		}

		/**
		 * @param member
		 * 		Method to check.
		 *
		 * @return {@code true} when the method may be removed if nothing references it.
		 */
		private static boolean isCandidate(@Nonnull MethodNode member) {
			int access = member.access;
			if ((access & (Opcodes.ACC_ABSTRACT | Opcodes.ACC_NATIVE)) != 0)
				return false;

			// Skip constructors, static initializers, other known implicit methods.
			if (member.name.charAt(0) == '<' || IMPLICIT_MEMBER_NAMES.contains(member.name))
				return false;

			// Private and static methods cannot override anything, so no inherited contract can reach them.
			boolean isPrivate = (access & Opcodes.ACC_PRIVATE) != 0;
			boolean isSyntheticStatic = (access & Opcodes.ACC_SYNTHETIC) != 0 && (access & Opcodes.ACC_STATIC) != 0;
			if (!isPrivate && !isSyntheticStatic)
				return false;

			// TODO: Maybe keep a catalog of known annotations used by different frameworks that should mark
			//  a method as live, even if nothing in the workspace references it. For now, we just keep
			//  any annotation as live which is rather naive.
			return !hasAnnotations(member.visibleAnnotations, member.invisibleAnnotations,
					member.visibleTypeAnnotations, member.invisibleTypeAnnotations)
					&& !hasParameterAnnotations(member.visibleParameterAnnotations)
					&& !hasParameterAnnotations(member.invisibleParameterAnnotations);
		}

		/**
		 * @param member
		 * 		Field to check.
		 *
		 * @return {@code true} when the field may be removed if nothing references it.
		 */
		private static boolean isCandidate(@Nonnull FieldNode member) {
			int access = member.access;
			if ((access & (Opcodes.ACC_PRIVATE | Opcodes.ACC_SYNTHETIC)) == 0)
				return false;
			if (IMPLICIT_MEMBER_NAMES.contains(member.name))
				return false;
			return !hasAnnotations(member.visibleAnnotations, member.invisibleAnnotations,
					member.visibleTypeAnnotations, member.invisibleTypeAnnotations);
		}

		private static boolean hasAnnotations(@Nullable List<AnnotationNode> visible,
		                                      @Nullable List<AnnotationNode> invisible,
		                                      @Nullable List<TypeAnnotationNode> visibleType,
		                                      @Nullable List<TypeAnnotationNode> invisibleType) {
			return isPopulated(visible) || isPopulated(invisible) || isPopulated(visibleType) || isPopulated(invisibleType);
		}

		private static boolean hasParameterAnnotations(@Nullable List<AnnotationNode>[] perParameter) {
			return perParameter != null && Arrays.stream(perParameter).anyMatch(Analysis::isPopulated);
		}

		private static boolean isPopulated(@Nullable Collection<?> collection) {
			return collection != null && !collection.isEmpty();
		}

		private static void dropBlocked(@Nonnull Map<NameTypePair, List<MemberKey>> candidates, @Nonnull Set<MemberKey> blocked) {
			candidates.values().forEach(keys -> keys.removeIf(blocked::contains));
			candidates.values().removeIf(List::isEmpty);
		}

		private static boolean isCandidateKey(@Nonnull Map<NameTypePair, List<MemberKey>> candidates, @Nonnull MemberKey key) {
			List<MemberKey> keys = candidates.get(new NameTypePair(key.name(), key.desc()));
			return keys != null && keys.contains(key);
		}

		/**
		 * @return Strings found in the workspace.
		 */
		@Nonnull
		private Set<String> collectStringConstants() {
			Set<String> strings = new HashSet<>();
			for (ClassNode node : nodes)
				for (MethodNode method : node.methods)
					for (AbstractInsnNode insn : method.instructions) {
						if (insn instanceof LdcInsnNode ldc)
							collectStrings(ldc.cst, strings);
						else if (insn instanceof InvokeDynamicInsnNode indy)
							for (Object arg : indy.bsmArgs)
								collectStrings(arg, strings);
					}
			return strings;
		}

		/**
		 * @param constant
		 * 		Constant to check.
		 * @param strings
		 * 		Collected strings.
		 */
		private static void collectStrings(@Nullable Object constant, @Nonnull Set<String> strings) {
			if (constant instanceof String string)
				strings.add(string);
			else if (constant instanceof ConstantDynamic dynamic)
				for (int i = 0; i < dynamic.getBootstrapMethodArgumentCount(); i++)
					collectStrings(dynamic.getBootstrapMethodArgument(i), strings);
		}

		/**
		 * Marks every member the method body references.
		 *
		 * @param method
		 * 		Method to scan.
		 */
		private void scan(@Nonnull MethodNode method) {
			for (AbstractInsnNode insn : method.instructions) {
				switch (insn) {
					case MethodInsnNode call -> markMethod(call.owner, call.name, call.desc);
					case FieldInsnNode field -> markField(field.owner, field.name, field.desc);
					case LdcInsnNode ldc -> markConstant(ldc.cst);
					case InvokeDynamicInsnNode indy -> {
						markHandle(indy.bsm);
						for (Object arg : indy.bsmArgs)
							markConstant(arg);
					}
					default -> {}
				}
			}
		}

		/**
		 * Marks a constant and any members it references.
		 *
		 * @param constant
		 * 		Constant to mark.
		 */
		private void markConstant(@Nullable Object constant) {
			if (constant instanceof Handle handle) {
				markHandle(handle);
			} else if (constant instanceof ConstantDynamic dynamic) {
				markHandle(dynamic.getBootstrapMethod());
				for (int i = 0; i < dynamic.getBootstrapMethodArgumentCount(); i++)
					markConstant(dynamic.getBootstrapMethodArgument(i));
			}
		}

		/**
		 * Marks a handle and any members it references.
		 *
		 * @param handle
		 * 		Handle to mark.
		 */
		private void markHandle(@Nonnull Handle handle) {
			if (handle.getTag() <= Opcodes.H_PUTSTATIC)
				markField(handle.getOwner(), handle.getName(), handle.getDesc());
			else
				markMethod(handle.getOwner(), handle.getName(), handle.getDesc());
		}

		/**
		 * Marks a method as live, and adds its body to the worklist.
		 *
		 * @param owner
		 * 		Name of the class declaring the method.
		 * @param name
		 * 		Method name.
		 * @param desc
		 * 		Method descriptor.
		 */
		private void markMethod(@Nonnull String owner, @Nonnull String name, @Nonnull String desc) {
			List<MemberKey> keys = methodCandidates.get(new NameTypePair(name, desc));
			if (keys == null)
				return;
			for (MemberKey key : keys) {
				if (isDeclaredOrInherited(key.owner(), owner) && liveMethods.add(key))
					worklist.addAll(candidateBodies.get(key));
			}
		}

		/**
		 * Marks a field as live.
		 *
		 * @param owner
		 * 		Name of the class declaring the field.
		 * @param name
		 * 		Field name.
		 * @param desc
		 * 		Field descriptor.
		 */
		private void markField(@Nonnull String owner, @Nonnull String name, @Nonnull String desc) {
			List<MemberKey> keys = fieldCandidates.get(new NameTypePair(name, desc));
			if (keys == null)
				return;
			for (MemberKey key : keys)
				if (isDeclaredOrInherited(key.owner(), owner))
					liveFields.add(key);
		}

		/**
		 * @param declaringClass
		 * 		Class declaring a member.
		 * @param referencedOwner
		 * 		Owner named by a reference to a member.
		 *
		 * @return {@code true} when the reference resolves to the declaring class's member.
		 */
		private boolean isDeclaredOrInherited(@Nonnull String declaringClass, @Nonnull String referencedOwner) {
			return declaringClass.equals(referencedOwner)
					|| (referencedOwner.charAt(0) != '[' && graph.isAssignableFrom(declaringClass, referencedOwner));
		}
	}

	/**
	 * @param owner
	 * 		Name of the declaring class.
	 * @param name
	 * 		Member name.
	 * @param desc
	 * 		Member descriptor.
	 */
	private record MemberKey(@Nonnull String owner, @Nonnull String name, @Nonnull String desc) {}

	/**
	 * @param methods
	 * 		Methods to remove.
	 * @param fields
	 * 		Fields to remove.
	 */
	private record Removals(@Nonnull Set<MemberKey> methods, @Nonnull Set<MemberKey> fields) {
		private boolean isEmpty() {
			return methods.isEmpty() && fields.isEmpty();
		}
	}
}
