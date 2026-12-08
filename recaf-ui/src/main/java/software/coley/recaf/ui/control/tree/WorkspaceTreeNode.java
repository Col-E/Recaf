package software.coley.recaf.ui.control.tree;

import jakarta.annotation.Nonnull;
import jakarta.annotation.Nullable;
import javafx.collections.ObservableList;
import javafx.scene.control.TreeItem;
import software.coley.collections.Unchecked;
import software.coley.recaf.path.BundlePathNode;
import software.coley.recaf.path.DirectoryPathNode;
import software.coley.recaf.path.PathNode;
import software.coley.recaf.util.StringUtil;

import java.util.Collection;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Tree item subtype for more convenience tree building operations.
 *
 * @author Matt Coley
 */
public class WorkspaceTreeNode extends FilterableTreeItem<PathNode<?>> implements Comparable<WorkspaceTreeNode> {
	/**
	 * Create new node with path value.
	 *
	 * @param path
	 * 		Path of represented item.
	 */
	public WorkspaceTreeNode(PathNode<?> path) {
		setValue(path);
	}

	/**
	 * Removes a tree node from the tree by its {@link PathNode} equality.
	 *
	 * @param path
	 * 		Path to remove from the tree.
	 *
	 * @return {@code true} when removal is a success.
	 * {@code false} if nothing was removed.
	 *
	 * @see #removeNodesByPaths(Collection)
	 */
	public synchronized boolean removeNodeByPath(@Nonnull PathNode<?> path) {
		return removeNodesByPaths(List.of(path)) > 0;
	}

	/**
	 * Removes tree nodes from the tree by their {@link PathNode} equality.
	 * Parents left without any children are removed as well.
	 *
	 * @param paths
	 * 		Paths to remove from the tree.
	 *
	 * @return Number of nodes removed for the given paths.
	 * Parents removed for being empty are not counted.
	 */
	public synchronized int removeNodesByPaths(@Nonnull Collection<? extends PathNode<?>> paths) {
		// Get the nodes by path from the root, ignoring the root itself since it has no parent to be removed from.
		WorkspaceTreeNode root = getRoot();
		Set<WorkspaceTreeNode> doomed = identitySet();
		for (PathNode<?> path : paths) {
			WorkspaceTreeNode node = root.getNodeByPath(path);
			if (node != null && node.getSourceParentNode() != null)
				doomed.add(node);
		}
		int removed = doomed.size();

		// Remove one level of the tree at a time, so each parent updates its children in a single operation
		// rather than once per child. Parents emptied by this are the next level to remove.
		while (!doomed.isEmpty()) {
			Map<WorkspaceTreeNode, Set<WorkspaceTreeNode>> childrenByParent = new IdentityHashMap<>();
			for (WorkspaceTreeNode node : doomed) {
				// Already detached when an ancestor was removed in the same operation.
				WorkspaceTreeNode parent = node.getSourceParentNode();
				if (parent != null)
					childrenByParent.computeIfAbsent(parent, p -> identitySet()).add(node);
			}

			doomed = identitySet();
			for (Map.Entry<WorkspaceTreeNode, Set<WorkspaceTreeNode>> entry : childrenByParent.entrySet()) {
				WorkspaceTreeNode parent = entry.getKey();
				parent.removeSourceChildren(entry.getValue());
				if (parent.isSourceLeaf() && parent.getSourceParentNode() != null)
					doomed.add(parent);
			}
		}
		return removed;
	}

	/**
	 * Gets or creates a tree node by the given {@link PathNode}.
	 *
	 * @param path
	 * 		Path associated with node to look for in tree.
	 *
	 * @return Node containing the path in the tree.
	 */
	@Nonnull
	public synchronized WorkspaceTreeNode getOrCreateNodeByPath(@Nonnull PathNode<?> path) {
		// Call from root node only.
		WorkspaceTreeNode root = getRoot();

		// Lookup and/or create nodes for path.
		return getOrInsertIntoTree(root, path);
	}

	/**
	 * Searches for a {@link WorkspaceTreeNode} item in the tree model, matching the given path.
	 * The search is done from the root of the tree, regardless of which node it is called on.
	 *
	 * @param path
	 * 		Path associated with node to look for in tree.
	 *
	 * @return Node containing the path in the tree, or {@code null} if there is no such node.
	 */
	@Nullable
	public synchronized WorkspaceTreeNode getNodeByPath(@Nonnull PathNode<?> path) {
		WorkspaceTreeNode node = locate(getRoot(), path, false);
		return node != null && path.equals(node.getValue()) ? node : null;
	}

	/**
	 * @return First child tree node. {@code null} if no child is found.
	 */
	@Nullable
	public synchronized WorkspaceTreeNode getFirstChild() {
		// Get first child, regardless of the current filter.
		var children = getSourceChildren();
		return children.isEmpty()
				? null : children.getFirst() instanceof WorkspaceTreeNode node
				? node : null;
	}

	/**
	 * @return The root of this tree node's parent hierarchy.
	 */
	@Nonnull
	public WorkspaceTreeNode getRoot() {
		WorkspaceTreeNode root = this;
		while (true) {
			WorkspaceTreeNode parentNode = root.getSourceParentNode();
			if (parentNode == null)
				break;
			root = parentNode;
		}
		return root;
	}

	/**
	 * @param path
	 * 		Path to check against.
	 *
	 * @return {@code true} when the current node's path matches.
	 */
	public boolean matches(@Nonnull PathNode<?> path) {
		return path.equals(getValue());
	}

	/**
	 * @return {@link #getSourceParent()} but cast to {@link WorkspaceTreeNode}.
	 */
	@Nullable
	public WorkspaceTreeNode getSourceParentNode() {
		return (WorkspaceTreeNode) getSourceParent();
	}

	@Override
	public int compareTo(@Nonnull WorkspaceTreeNode o) {
		return getValue().compareTo(o.getValue());
	}

	@Override
	public String toString() {
		return getClass().getSimpleName() + "[" + getValue().toString() + "]";
	}

	/**
	 * A debugging util to inspect the state of the tree without having to dig through
	 * the actual references in the debugger.
	 *
	 * @return String representation of this tree and all of its descendants.
	 */
	@Nonnull
	public String printTree() {
		StringBuilder sb = new StringBuilder(toString());
		for (TreeItem<PathNode<?>> child : getSourceChildren()) {
			if (child instanceof WorkspaceTreeNode childNode) {
				String childTree = childNode.printTree();
				for (String childTreeEntry : StringUtil.fastSplit(childTree, false, '\n')) {
					sb.append("\n    ").append(childTreeEntry);
				}
			}
		}
		return sb.toString();
	}

	/**
	 * Get/insert a {@link WorkspaceTreeNode} holding the given {@link PathNode} from/to the tree model.
	 *
	 * @param node
	 * 		Tree node to insert into.
	 * @param path
	 * 		Path to insert, relative to the given node.
	 *
	 * @return Inserted node.
	 */
	@Nonnull
	public static WorkspaceTreeNode getOrInsertIntoTree(@Nonnull WorkspaceTreeNode node, @Nonnull PathNode<?> path) {
		WorkspaceTreeNode result = locate(node, path, true);
		assert result != null : "Insertion must always yield a node";
		return result;
	}

	/**
	 * Walks the tree model along the given path, using the sorted order of each node's children.
	 *
	 * @param node
	 * 		Tree node to start from.
	 * @param path
	 * 		Path to find, relative to the given node.
	 * @param create
	 * 		Flag to insert nodes for the parts of the path that are missing.
	 *
	 * @return Node containing the path, or {@code null} if not {@code create} and no such node exists.
	 */
	@Nullable
	private static WorkspaceTreeNode locate(@Nonnull WorkspaceTreeNode node, @Nonnull PathNode<?> path, boolean create) {
		// Edge case handling for directory nodes.
		if (path instanceof DirectoryPathNode directoryPath) {
			// If we have parent links in our path, insert those first.
			// We should generate up to whatever context our parent is.
			BundlePathNode parent = directoryPath.getParent();
			if (parent != null) {
				node = locate(node, parent, create);
				if (node == null)
					return null;
			}

			// Work off of the first node that does NOT contain a directory value.
			// This should result in the node pointing to a bundle.
			while (node.getValue() instanceof DirectoryPathNode) {
				node = (WorkspaceTreeNode) node.getSourceParent();
				if (node == null)
					throw new IllegalStateException("Directory path node had no parent in workspace tree");
			}

			// Insert the directory path, separated by '/'.
			// Update 'node' as we build/fetch the directory path items.
			// We use '-1' as a limit in split to allow empty directories to be split properly:
			//  '//' --> ['', '', '']
			String fullDirectory = directoryPath.getValue();
			String[] directoryParts = fullDirectory.split("/", -1);

			StringBuilder directoryBuilder = new StringBuilder();
			for (String directoryPart : directoryParts) {
				// Build up directory path.
				directoryBuilder.append(directoryPart).append('/');
				String directoryName = directoryBuilder.substring(0, directoryBuilder.length() - 1);
				DirectoryPathNode localPathNode = directoryPath.withDirectory(directoryName);

				// Get existing tree node, or create child if non-existent
				WorkspaceTreeNode childNode;
				ObservableList<WorkspaceTreeNode> children = Unchecked.cast(node.getSourceChildren());
				int index = binaryUnboxingSearch(children, localPathNode);
				if (index >= 0)
					childNode = children.get(index);
				else if (!create)
					return null;
				else {
					childNode = new WorkspaceTreeNode(localPathNode);
					node.addPreSortedChild(childNode, -(index + 1));
				}

				// Prepare for next directory path entry.
				node = childNode;
			}
			return node;
		}

		// If we have parent links in our path, insert those first.
		// We should generate up to whatever context our parent is.
		PathNode<?> parent = path.getParent();
		if (parent != null) {
			node = locate(node, parent, create);
			if (node == null)
				return null;
		} else if (path.typeIdMatch(node.getValue())) {
			// We are the root link in the path. This check ensures that as the root type we do not
			// insert a new tree-node of the same value, to the children list of the root tree node.
			return node;
		}

		// Check if already inserted.
		ObservableList<WorkspaceTreeNode> children = Unchecked.cast(node.getSourceChildren());
		int index = binaryUnboxingSearch(children, path);
		if (index >= 0)
			return children.get(index);
		if (!create)
			return null;
		WorkspaceTreeNode inserted = new WorkspaceTreeNode(path);

		// Not already inserted, create a new node and insert it.
		node.addPreSortedChild(inserted, -(index + 1));

		return inserted;
	}

	/**
	 * Binary search but using {@link PathNode#localCompare(software.coley.recaf.path.PathNode)}
	 * rather than the standard {@link java.lang.Comparable#compareTo(java.lang.Object)}.
	 */
	private static int binaryUnboxingSearch(@Nonnull List<WorkspaceTreeNode> items, @Nonnull PathNode<?> target) {
		int first = 0;
		int last = items.size() - 1;
		while (first <= last) {
			int middle = (first + last) >>> 1;
			PathNode<?> item = items.get(middle).getValue();
			int compResult = item.getClass() == target.getClass() ?
					item.localCompare(target) :
					item.compareTo(target);
			if (compResult < 0)
				first = middle + 1;
			else if (compResult > 0)
				last = middle - 1;
			else
				return middle;
		}
		return -(first + 1);
	}

	@Nonnull
	private static Set<WorkspaceTreeNode> identitySet() {
		return Collections.newSetFromMap(new IdentityHashMap<>());
	}
}
