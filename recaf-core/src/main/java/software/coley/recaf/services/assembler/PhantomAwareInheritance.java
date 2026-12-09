package software.coley.recaf.services.assembler;

import jakarta.annotation.Nonnull;
import jakarta.annotation.Nullable;
import me.darknet.assembler.compiler.InheritanceChecker;
import me.darknet.assembler.compiler.TypeAwareness;
import software.coley.recaf.info.ClassInfo;
import software.coley.recaf.path.ClassPathNode;
import software.coley.recaf.workspace.model.Workspace;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;

/**
 * {@link TypeAwareness} and {@link InheritanceChecker} that can dynamically generate phantoms
 * for types that are not in the workspace. Mitigates a number of issues with generation of stack map frames
 * when types are missing, without having to provide a full classpath to the assembler.
 *
 * @author Matt Coley
 */
public class PhantomAwareInheritance implements TypeAwareness, InheritanceChecker {
	private static final String OBJECT = "java/lang/Object";
	private final Workspace workspace;
	private final TypeAwareness baseAwareness;
	private final InheritanceChecker baseChecker;
	private final Supplier<Map<String, ? extends ClassInfo>> phantomSupplier;
	private Map<String, ? extends ClassInfo> phantoms;

	/**
	 * @param workspace
	 * 		Workspace to look up real classes in.
	 * @param baseAwareness
	 * 		Awareness of types in the workspace.
	 * @param baseChecker
	 * 		Hierarchy checks for types in the workspace.
	 * @param phantomSupplier
	 * 		Generator of phantoms, called at most once and only when a type is unknown to {@code baseAwareness}.
	 */
	PhantomAwareInheritance(@Nonnull Workspace workspace,
	                        @Nonnull TypeAwareness baseAwareness,
	                        @Nonnull InheritanceChecker baseChecker,
	                        @Nonnull Supplier<Map<String, ? extends ClassInfo>> phantomSupplier) {
		this.workspace = workspace;
		this.baseAwareness = baseAwareness;
		this.baseChecker = baseChecker;
		this.phantomSupplier = phantomSupplier;
	}

	@Override
	public boolean isAwareOf(String type) {
		return baseAwareness.isAwareOf(type) || phantoms().containsKey(type);
	}

	@Override
	public String notifyUnknownType(String type) {
		return baseAwareness.notifyUnknownType(type);
	}

	@Override
	public boolean isSubclassOf(String child, String parent) {
		// Without phantoms the workspace has the full picture.
		if (phantoms == null || phantoms.isEmpty())
			return baseChecker.isSubclassOf(child, parent);

		// Real classes can extend phantoms, so walk through both.
		Set<String> visited = new HashSet<>();
		Deque<String> pending = new ArrayDeque<>();
		pending.add(child);
		while (!pending.isEmpty()) {
			String next = pending.poll();
			if (next.equals(parent))
				return true;
			if (!visited.add(next))
				continue;
			ClassInfo info = lookup(next);
			if (info == null)
				continue;
			if (info.getSuperName() != null)
				pending.add(info.getSuperName());
			pending.addAll(info.getInterfaces());
		}
		return parent.equals(OBJECT);
	}

	@Override
	public String getCommonSuperclass(String type1, String type2) {
		// Without phantoms the workspace has the full picture.
		if (phantoms == null || phantoms.isEmpty())
			return baseChecker.getCommonSuperclass(type1, type2);

		// Real classes can extend phantoms, so walk the superclass chains through both.
		// Interfaces are not considered, as the verifier treats them like 'Object'.
		Set<String> firstChain = superclassChain(type1);
		for (String type : superclassChain(type2))
			if (firstChain.contains(type))
				return type;
		return OBJECT;
	}

	/**
	 * @param type
	 * 		Type to get superclasses of.
	 *
	 * @return The type, followed by each superclass that can be resolved, ending in {@code Object}.
	 */
	@Nonnull
	private Set<String> superclassChain(@Nonnull String type) {
		Set<String> chain = new LinkedHashSet<>();
		for (String next = type; next != null && chain.add(next); ) {
			ClassInfo info = lookup(next);
			next = info == null ? null : info.getSuperName();
		}
		chain.remove(OBJECT);
		chain.add(OBJECT);
		return chain;
	}

	@Nullable
	private ClassInfo lookup(@Nonnull String name) {
		ClassPathNode node = workspace.findClass(name);
		if (node != null)
			return node.getValue();
		return phantoms().get(name);
	}

	@Nonnull
	private Map<String, ? extends ClassInfo> phantoms() {
		if (phantoms == null)
			phantoms = phantomSupplier.get();
		return phantoms;
	}
}
