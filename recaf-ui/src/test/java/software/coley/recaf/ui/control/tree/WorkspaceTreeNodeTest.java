package software.coley.recaf.ui.control.tree;

import jakarta.annotation.Nonnull;
import javafx.collections.ObservableList;
import javafx.scene.control.TreeItem;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import software.coley.collections.Unchecked;
import software.coley.recaf.info.BasicFileInfo;
import software.coley.recaf.info.FileInfo;
import software.coley.recaf.info.JarFileInfo;
import software.coley.recaf.info.JvmClassInfo;
import software.coley.recaf.info.Named;
import software.coley.recaf.info.StubClassInfo;
import software.coley.recaf.info.StubFileInfo;
import software.coley.recaf.info.properties.BasicPropertyContainer;
import software.coley.recaf.path.BundlePathNode;
import software.coley.recaf.path.ClassPathNode;
import software.coley.recaf.path.DirectoryPathNode;
import software.coley.recaf.path.EmbeddedResourceContainerPathNode;
import software.coley.recaf.path.FilePathNode;
import software.coley.recaf.path.PathNode;
import software.coley.recaf.path.PathNodes;
import software.coley.recaf.path.ResourcePathNode;
import software.coley.recaf.path.WorkspacePathNode;
import software.coley.recaf.services.text.TextFormatConfig;
import software.coley.recaf.services.workspace.io.BasicClassPatcher;
import software.coley.recaf.services.workspace.io.BasicInfoImporter;
import software.coley.recaf.services.workspace.io.BasicResourceImporter;
import software.coley.recaf.services.workspace.io.InfoImporterConfig;
import software.coley.recaf.services.workspace.io.ResourceImporter;
import software.coley.recaf.services.workspace.io.ResourceImporterConfig;
import software.coley.recaf.test.TestClassUtils;
import software.coley.recaf.test.dummy.AccessibleFields;
import software.coley.recaf.test.dummy.HelloWorld;
import software.coley.recaf.test.dummy.StringConsumer;
import software.coley.recaf.test.dummy.VariedModifierFields;
import software.coley.recaf.ui.config.WorkspaceExplorerConfig;
import software.coley.recaf.util.io.ByteSource;
import software.coley.recaf.util.io.ByteSources;
import software.coley.recaf.util.io.ZipCreationUtils;
import software.coley.recaf.workspace.model.BasicWorkspace;
import software.coley.recaf.workspace.model.Workspace;
import software.coley.recaf.workspace.model.bundle.BasicFileBundle;
import software.coley.recaf.workspace.model.bundle.BasicJvmClassBundle;
import software.coley.recaf.workspace.model.bundle.FileBundle;
import software.coley.recaf.workspace.model.bundle.JvmClassBundle;
import software.coley.recaf.workspace.model.bundle.VersionedJvmClassBundle;
import software.coley.recaf.workspace.model.resource.BasicWorkspaceFileResource;
import software.coley.recaf.workspace.model.resource.WorkspaceFileResource;
import software.coley.recaf.workspace.model.resource.WorkspaceFileResourceBuilder;
import software.coley.recaf.workspace.model.resource.WorkspaceResource;
import software.coley.recaf.workspace.model.resource.WorkspaceResourceBuilder;

import java.io.IOException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Random;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;
import static software.coley.recaf.test.TestClassUtils.*;
import static software.coley.recaf.ui.control.tree.WorkspaceTreeNode.getOrInsertIntoTree;

/**
 * Tests for {@link WorkspaceTreeNode}.
 */
class WorkspaceTreeNodeTest {
	static ResourceImporter importer;
	// Workspace model for testing - Used by multiple tests, but some will make their own.
	static Workspace workspace;
	static WorkspaceResource primaryResource;
	static WorkspaceResource resourceWithEmbedded;
	static WorkspaceFileResource embeddedResource;
	static String embeddedResourcePath = "embedded.jar";
	static JvmClassBundle primaryJvmBundle;
	static JvmClassInfo classA;
	static JvmClassInfo classB;
	static JvmClassInfo classC;
	static JvmClassInfo classD;
	// Normal paths
	static ClassPathNode p1a;
	static ClassPathNode p1b;
	static ClassPathNode p1c;
	static ClassPathNode p1d;
	static DirectoryPathNode p2;
	static DirectoryPathNode p2b;
	static BundlePathNode p3c;
	static BundlePathNode p3f;
	static ResourcePathNode p4;
	static WorkspacePathNode p5;
	// Default package paths
	static FilePathNode default1;
	static DirectoryPathNode default2;
	// Obfuscated zero width paths
	static FilePathNode z1;
	static DirectoryPathNode z2;

	@BeforeAll
	static void setup() throws IOException {
		importer = new BasicResourceImporter(
				new BasicInfoImporter(new InfoImporterConfig(), new TextFormatConfig(), new BasicClassPatcher()),
				new ResourceImporterConfig()
		);

		BasicFileBundle fileBundle = new BasicFileBundle();

		primaryJvmBundle = fromClasses(
				classA = fromRuntimeClass(AccessibleFields.class),
				classB = fromRuntimeClass(HelloWorld.class),
				classC = fromRuntimeClass(StringConsumer.class),
				classD = fromRuntimeClass(VariedModifierFields.class));
		primaryResource = new WorkspaceResourceBuilder()
				.withJvmClassBundle(primaryJvmBundle)
				.withFileBundle(fileBundle)
				.build();

		workspace = new BasicWorkspace(primaryResource);

		String packageName = Objects.requireNonNull(classA.getPackageName());
		String parentPackageName = packageName.substring(0, packageName.lastIndexOf('/'));

		p5 = PathNodes.workspacePath(workspace);
		p4 = p5.child(primaryResource);
		p3c = p4.child(primaryJvmBundle);
		p3f = p4.child(fileBundle);
		p2 = p3c.child(packageName);
		p2b = p3c.child(parentPackageName);
		p1a = p2.child(classA);
		p1b = p2.child(classB);
		p1c = p2.child(classC);
		p1d = p2.child(classD);

		// Content available in the default package/root directory.
		default2 = p3f.child((String) null);
		default1 = default2.child(new BasicFileInfo("root.txt", new byte[0], new BasicPropertyContainer()));

		// The path will visually look like (root)//zero.txt in the workspace tree.
		// This is not ideal, but there's not really any great alternatives either.
		z2 = p3f.child("//");
		z1 = z2.child(new BasicFileInfo("///zero.txt", new byte[0], new BasicPropertyContainer()));

		// Embedded resource containing just 'root.txt'
		embeddedResource = new WorkspaceFileResourceBuilder(new BasicJvmClassBundle(), fromFiles(default1.getValue()))
				.withFileInfo(new StubFileInfo("embedded.jar")).build();
		resourceWithEmbedded = new WorkspaceResourceBuilder(new BasicJvmClassBundle(), new BasicFileBundle())
				.withEmbeddedResources(Map.of(embeddedResourcePath, embeddedResource))
				.build();
	}

	@Test
	void testPathCreationOfFileInEmbeddedResource() {
		Workspace workspace = new BasicWorkspace(resourceWithEmbedded);
		WorkspacePathNode workspacePath = PathNodes.workspacePath(workspace);
		FilePathNode embeddedFilePath = workspacePath.child(resourceWithEmbedded)
				.embeddedChildContainer()
				.child(embeddedResource)
				.child(embeddedResource.getFileBundle())
				.child(default1.getValue());

		WorkspaceTreeNode root = new WorkspaceTreeNode(workspacePath);
		root.getOrCreateNodeByPath(embeddedFilePath);

		// workspace
		WorkspaceTreeNode child = root.getFirstChild();
		assertNotNull(child, "Workspace did not have child");

		// workspace > resourceWithEmbedded
		child = child.getFirstChild();
		assertNotNull(child, "Primary resource did not have child");

		// workspace > resourceWithEmbedded > embedded-container
		child = child.getFirstChild();
		assertNotNull(child, "Embedded container did not have child");

		// workspace > resourceWithEmbedded > embedded-container > embeddedResource
		child = child.getFirstChild();
		assertNotNull(child, "Embedded resource did not have child");

		// workspace > resourceWithEmbedded > embedded-container > embeddedResource > bundle
		child = child.getFirstChild();
		assertNotNull(child, "Embedded bundle did not have child");

		// workspace > resourceWithEmbedded > embedded-container > embeddedResource > bundle > directory
		child = child.getFirstChild();
		assertNotNull(child, "Embedded directory did not have child");

		// workspace > resourceWithEmbedded > embedded-container > embeddedResource > bundle > directory > file
		Object createdPathFile = child.getValue().getValue();
		FileInfo file = default1.getValue();
		assertEquals(file, createdPathFile, "File at end of path not the same");
	}

	@Test
	void embeddedFileCanBeFound() {
		// root:
		//  a.jar/a.txt
		WorkspaceFileResource aResource = embeddedResource("a.jar", "a.txt");
		FileBundle aBundle = aResource.getFileBundle();
		FileInfo aFile = aBundle.get("a.txt");
		Map<String, WorkspaceFileResource> embeddedResources = new LinkedHashMap<>();
		embeddedResources.put("a.jar", aResource);
		WorkspaceResource hostResource = new WorkspaceResourceBuilder()
				.withEmbeddedResources(embeddedResources)
				.build();
		Workspace workspace = new BasicWorkspace(hostResource);
		WorkspacePathNode rootPath = PathNodes.workspacePath(workspace);
		ResourcePathNode hostPath = rootPath.child(hostResource);
		WorkspaceRootTreeNode root = new WorkspaceRootTreeNode(new WorkspaceExplorerConfig(), rootPath);

		root.build();

		// The embedded resource should be resolvable from the host resource.
		assertSame(aResource, hostResource.resolveBundleContainer(aBundle));

		// Looking up the path to the embedded file should yield the same file object.
		FilePathNode path = PathNodes.filePath(workspace, aResource, aBundle, aFile);
		WorkspaceTreeNode lookupPath = root.getNodeByPath(path);
		assertNotNull(lookupPath, "Exact embedded-resource path should match the tree hierarchy");
		assertSame(aFile, lookupPath.getValue().getValue());
	}

	@Test
	void embeddedResourceOrderingFollowsPathNameInBulkBuild() {
		// root:
		//  a.jar/a.txt
		//  z.jar/z.txt
		WorkspaceFileResource zResource = embeddedResource("z.jar", "z.txt");
		WorkspaceFileResource aResource = embeddedResource("a.jar", "a.txt");
		Map<String, WorkspaceFileResource> embeddedResources = new LinkedHashMap<>();
		embeddedResources.put("z.jar", zResource);
		embeddedResources.put("a.jar", aResource);
		WorkspaceResource hostResource = new WorkspaceResourceBuilder()
				.withEmbeddedResources(embeddedResources)
				.build();
		Workspace workspace = new BasicWorkspace(hostResource);
		WorkspacePathNode rootPath = PathNodes.workspacePath(workspace);
		ResourcePathNode hostPath = rootPath.child(hostResource);
		WorkspaceRootTreeNode root = new WorkspaceRootTreeNode(new WorkspaceExplorerConfig(), rootPath);

		root.build();

		// Embedded resources are listed after the resource's direct bundles.
		WorkspaceTreeNode hostNode = root.getNodeByPath(hostPath);
		assertNotNull(hostNode, "Could not find host resource");
		List<TreeItem<PathNode<?>>> hostChildren = hostNode.getSourceChildren();
		assertFalse(hostChildren.isEmpty(), "Host resource had no children");
		assertTrue(hostChildren.getLast().getValue() instanceof EmbeddedResourceContainerPathNode,
				"Embedded resources should be listed after resource bundles");

		WorkspaceTreeNode containerNode = root.getNodeByPath(hostPath.embeddedChildContainer());
		assertNotNull(containerNode, "Could not find embedded resource container");

		// Resources should be sorted by their path name, regardless of insertion order.
		List<TreeItem<PathNode<?>>> children = containerNode.getSourceChildren();
		assertEquals(2, children.size(), "Expected two embedded resource nodes");
		assertSame(aResource, children.get(0).getValue().getValue(), "Embedded resources not sorted by path name");
		assertSame(zResource, children.get(1).getValue().getValue(), "Embedded resources not sorted by path name");
	}

	@Test
	void nestedEmbeddedResourcesAreFlattenedIntoSingleContainerInBulkBuild() {
		// Build a workspace with the following structure:
		//  host/
		//   deep.jar/
		//    internal.txt
		//	  super-deep.jar/
		//	    deep.txt
		WorkspaceFileResource deepResource = embeddedResource("jars/super-deep.jar", "deep.txt");
		BasicFileBundle internalFiles = new BasicFileBundle();
		internalFiles.put(new StubFileInfo("internal.txt"));
		WorkspaceFileResource internalResource = new WorkspaceFileResourceBuilder(new BasicJvmClassBundle(), internalFiles)
				.withFileInfo(new StubFileInfo("jars/deep.jar"))
				.withEmbeddedResources(Map.of("jars/super-deep.jar", embeddedResource("jars/super-deep.jar", "deep.txt")))
				.build();
		WorkspaceResource hostResource = new WorkspaceResourceBuilder()
				.withEmbeddedResources(Map.of("jars/deep.jar", internalResource))
				.build();
		Workspace workspace = new BasicWorkspace(hostResource);
		WorkspacePathNode rootPath = PathNodes.workspacePath(workspace);
		ResourcePathNode hostPath = rootPath.child(hostResource);

		// Build the tree model.
		WorkspaceRootTreeNode root = new WorkspaceRootTreeNode(new WorkspaceExplorerConfig(), rootPath);
		root.build();

		// We should be able to find the embedded resource container.
		WorkspaceTreeNode containerNode = root.getNodeByPath(hostPath.embeddedChildContainer());
		assertNotNull(containerNode, "Could not find embedded resource container");

		// The embedded container should have both (because we flatten embeddings):
		// - The direct embedded resource
		// - The nested embedded resource
		List<TreeItem<PathNode<?>>> children = containerNode.getSourceChildren();
		assertEquals(2, children.size(), "Expected direct and nested embedded resource nodes");
		List<?> childValues = children.stream()
				.map(TreeItem::getValue)
				.map(PathNode::getValue)
				.toList();
		assertTrue(childValues.contains(internalResource), "Direct embedded resource missing");
		assertTrue(childValues.contains(deepResource), "Nested embedded resource missing");
	}

	@Test
	void embeddedResourceCompareDoesNotUseResourceEquality() {
		WorkspaceFileResource aResource = equalityBombEmbeddedResource("a.jar", "a.txt");
		WorkspaceFileResource bResource = equalityBombEmbeddedResource("b.jar", "b.txt");
		Map<String, WorkspaceFileResource> embeddedResources = new LinkedHashMap<>();
		embeddedResources.put("a.jar", aResource);
		embeddedResources.put("b.jar", bResource);
		WorkspaceResource hostResource = new WorkspaceResourceBuilder()
				.withEmbeddedResources(embeddedResources)
				.build();
		Workspace workspace = new BasicWorkspace(hostResource);
		EmbeddedResourceContainerPathNode embeddedContainer = PathNodes.workspacePath(workspace)
				.child(hostResource)
				.embeddedChildContainer();

		// Local compare should bypass the equals()/hashCode() methods of the resources.
		// We don't want to check contents for sorting, just the path name.
		assertTrue(embeddedContainer.child(aResource).localCompare(embeddedContainer.child(bResource)) < 0);
		assertTrue(embeddedContainer.child(bResource).localCompare(embeddedContainer.child(aResource)) > 0);
	}

	@Test
	void nestedEmbeddedResourceCompareUsesRecursivePathLookup() {
		WorkspaceFileResource aResource = embeddedResource("2.jar", "a.txt");
		WorkspaceFileResource bResource = embeddedResource("3.jar", "b.txt");
		WorkspaceFileResource containerResource = new WorkspaceFileResourceBuilder(new BasicJvmClassBundle(), new BasicFileBundle())
				.withFileInfo(new StubFileInfo("1.jar"))
				.withEmbeddedResources(Map.of("2.jar", aResource, "3.jar", bResource))
				.build();
		WorkspaceResource hostResource = new WorkspaceResourceBuilder()
				.withEmbeddedResources(Map.of("1.jar", containerResource))
				.build();
		Workspace workspace = new BasicWorkspace(hostResource);
		EmbeddedResourceContainerPathNode embeddedContainer = PathNodes.workspacePath(workspace)
				.child(hostResource)
				.embeddedChildContainer();

		// Local compare should compare the path names of the resources, even if the resource objects themselves are not equal.
		// The idea is that the path name is what determines sorting, not the resource contents or identity.
		assertTrue(embeddedContainer.child(aResource).localCompare(embeddedContainer.child(bResource)) < 0);
		assertTrue(embeddedContainer.child(bResource).localCompare(embeddedContainer.child(aResource)) > 0);
	}

	@Test
	void testPackageDoesNotPreventRemovalOfPackageWithSamePrefix() {
		DirectoryPathNode firstDir = new DirectoryPathNode("co/fizz");
		DirectoryPathNode secondDir = new DirectoryPathNode("com/foo");
		ClassPathNode firstClass = firstDir.child(createEmptyClass(firstDir.getValue() + "/Buzz"));
		ClassPathNode secondClass = secondDir.child(createEmptyClass(secondDir.getValue() + "/Bar"));

		// Create the tree:
		//  root:
		//   co/
		//    fizz/
		//     Buzz
		//   com/
		//    foo/
		//     Bar
		WorkspaceTreeNode root = new WorkspaceTreeNode(p5);
		root.getOrCreateNodeByPath(firstClass);
		root.getOrCreateNodeByPath(secondClass);

		// Removal of 'com/foo/Bar' should not be blocked by existence of 'co/fizz/Buzz'
		// This ensures our package parent checks do not regress.
		assertTrue(root.removeNodeByPath(secondClass));
	}

	@Test
	void testGetAndRemoveWithDifferentNodesOfEqualValue() {
		ClassPathNode[] array = new ClassPathNode[]{p1a, p1b, p1c, p1d};

		// Create copies of the path nodes which we will use for the rest of the test.
		var p5 = PathNodes.workspacePath(workspace);
		var p4 = p5.child(primaryResource);
		var p3c = p4.child(primaryJvmBundle);
		var p2 = p3c.child(classA.getPackageName());
		var p1a = p2.child(classA);
		var p1b = p2.child(classB);
		var p1c = p2.child(classC);
		var p1d = p2.child(classD);

		// Test for each class path in the array.
		for (ClassPathNode classPath : array) {
			// Create a tree model which has each class (using the cloned path nodes). Looks like:
			//  workspace
			//   bundle
			//    dir
			//     classA
			//     classB
			//     classC
			//     classD
			WorkspaceTreeNode root = new WorkspaceTreeNode(p5);
			root.getOrCreateNodeByPath(p1a);
			root.getOrCreateNodeByPath(p1b);
			root.getOrCreateNodeByPath(p1c);
			root.getOrCreateNodeByPath(p1d);

			// Try doing operations with the ORIGINAL path node reference.
			assertNotNull(root.getNodeByPath(classPath), "Could not get info");
			assertTrue(root.removeNodeByPath(classPath));
			assertNull(root.getNodeByPath(classPath), "Info not removed");
		}
	}

	@Test
	void nameCaseSensitivity() {
		WorkspaceTreeNode root = new WorkspaceTreeNode(p5);
		WorkspaceTreeNode bundle = root.getOrCreateNodeByPath(p3c);

		// Add:
		// - a
		// - b
		// - c (missing)
		// - d
		// - e
		WorkspaceTreeNode a = root.getOrCreateNodeByPath(p3c.child("a"));
		WorkspaceTreeNode b = root.getOrCreateNodeByPath(p3c.child("b"));
		WorkspaceTreeNode d = root.getOrCreateNodeByPath(p3c.child("d"));
		WorkspaceTreeNode e = root.getOrCreateNodeByPath(p3c.child("e"));
		assertNotNull(a);
		assertNotNull(b);
		assertNotNull(d);
		assertNotNull(e);

		// Insert the missing "c" case
		WorkspaceTreeNode c = root.getOrCreateNodeByPath(p3c.child("c"));
		assertNotNull(c);

		// Assert sorted order
		List<TreeItem<PathNode<?>>> children = bundle.getSourceChildren();
		assertArrayEquals(new Object[]{a, b, c, d, e}, children.toArray());

		// Insert an upper-case "C" case, it should be before the lower "c"
		WorkspaceTreeNode cu = root.getOrCreateNodeByPath(p3c.child("C"));
		assertNotNull(cu);
		assertArrayEquals(new Object[]{a, b, cu, c, d, e}, children.toArray());
	}

	@Test
	void nameOverloadSensitivity() {
		WorkspaceTreeNode root = new WorkspaceTreeNode(p5);
		WorkspaceTreeNode bundle = root.getOrCreateNodeByPath(p3c);

		// Adding classes with different capitalization should yield different nodes.
		// Adding the same capitalization should yield the same node.
		WorkspaceTreeNode a1 = root.getOrCreateNodeByPath(p3c.child("aaa"));
		WorkspaceTreeNode a1_alt = root.getOrCreateNodeByPath(p3c.child("aaa"));
		WorkspaceTreeNode a2 = root.getOrCreateNodeByPath(p3c.child("aaA"));
		WorkspaceTreeNode a3 = root.getOrCreateNodeByPath(p3c.child("aAa"));
		WorkspaceTreeNode a4 = root.getOrCreateNodeByPath(p3c.child("Aaa"));
		WorkspaceTreeNode a5 = root.getOrCreateNodeByPath(p3c.child("AAA"));

		// Same node check
		assertSame(a1, a1_alt, "Same path yielded different node references");

		// Different node check
		List.of(a2, a3, a4, a5).forEach(n -> {
			assertNotNull(n, "Expected node to be created");
			assertNotSame(a1, n, "Different path yielded same node reference");
		});
	}

	/**
	 * Similar to {@link #nameOverloadSensitivity()} and {@link #emptyDirDoesNotNamedPathSorting()} but also covers a case
	 * with old code in {@link WorkspaceRootTreeNode} where we pre-sorted items before insertion and then ignored the
	 * binary search's returned index to instead always append to the end of the list. This meant that items with
	 * different names could wind up in the wrong order if the pre-sort was wrong.
	 * <p>
	 * The pre-sorting was wrong specifically in the following case:
	 * <ul>
	 *     <li>com/example/treemap</li>
	 *     <li>com/example/treeview</li>
	 *     <li>com/example/tree</li>
	 * </ul>
	 * The pre-sort would put "tree" after "treemap" and "treeview", but the binary search would find that "tree"
	 * should be before both of them. So why was the pre-sort wrong? Because the named path comparator was getting confused
	 * when comparing full class names in the packages. If you look at the index 16 of the string
	 * (where the '/' would be after "tree") you have the comparator comparing "/" vs "m" or "v".
	 * <p>
	 * This has since been fixed in the named path comparator, and we no longer pre-sort before insertion.
	 * However, this test is still useful to ensure that the sorting logic does not regress.
	 */
	@Test
	void nameOrdering() {
		WorkspaceTreeNode root = new WorkspaceTreeNode(p5);
		Function<String, ClassPathNode> func = dir -> p3c.child(dir).child(new StubClassInfo(dir + "/Clazz"));
		String n0dir = "";
		String n1dir = "a";
		String n2dir = "aa";
		String n3dir = "aaa";
		ClassPathNode n0 = func.apply(n0dir);
		ClassPathNode n1 = func.apply(n1dir);
		ClassPathNode n1s = func.apply(n1dir + "/a");
		ClassPathNode n2 = func.apply(n2dir);
		ClassPathNode n2s = func.apply(n2dir + "/a");
		ClassPathNode n3 = func.apply(n3dir);
		ClassPathNode n3s = func.apply(n3dir + "/a");
		permutations(List.of(n0, n1, n1s, n2, n2s, n3, n3s)).forEach(ordered -> {
			// Clear children from prior permutation run.
			root.getSourceChildren().clear();

			// Insert in this order.
			for (ClassPathNode path : ordered) {
				WorkspaceTreeNode node = WorkspaceTreeNode.getOrInsertIntoTree(root, path);
				assertNotNull(node, "Node not created for path: " + path.getValue().getName());
			}

			// Assert sorted order.
			// Regardless of the permuted insertion order, the final tree order should always be the same.
			WorkspaceTreeNode bundle = root.getOrCreateNodeByPath(p3c);
			ObservableList<TreeItem<PathNode<?>>> children = bundle.getSourceChildren();
			assertEquals(4, children.size(), "Expected 4 directory children");
			assertEquals(n0dir, children.get(0).getValue().getValue());
			assertEquals(n1dir, children.get(1).getValue().getValue());
			assertEquals(n2dir, children.get(2).getValue().getValue());
			assertEquals(n3dir, children.get(3).getValue().getValue());
		});
	}

	/**
	 * While not an issue of name overloading in adjacent tree nodes, this test covers a case/regression where we
	 * saw multiple classes with the same name in different versioned paths not being all shown.
	 * This scenario has the effect of making all {@link VersionedJvmClassBundle} have map equality too which was
	 * another issue with an older version of the path node path containment/equality logic.
	 */
	@Test
	void multipleVersionedPaths() throws Exception {
		String classPath = HelloWorld.class.getName().replace(".", "/");
		String classPackage = classPath.substring(0, classPath.lastIndexOf('/'));
		byte[] classBytes = TestClassUtils.fromRuntimeClass(HelloWorld.class).getBytecode();

		// Create JAR with 'META-INF/versions/<dummyversion>/<dummypackage>/HelloWorld.class' for multiple versions.
		byte[] zipBytes = ZipCreationUtils.builder()
				.add(classPath + ".class", classBytes)
				.add(JarFileInfo.MULTI_RELEASE_PREFIX + "9/" + classPath + ".class", classBytes)
				.add(JarFileInfo.MULTI_RELEASE_PREFIX + "11/" + classPath + ".class", classBytes)
				.add(JarFileInfo.MULTI_RELEASE_PREFIX + "16/" + classPath + ".class", classBytes)
				.add(JarFileInfo.MULTI_RELEASE_PREFIX + "21/" + classPath + ".class", classBytes)
				.add(JarFileInfo.MULTI_RELEASE_PREFIX + "25/" + classPath + ".class", classBytes)
				.bytes();
		ByteSource zipSource = ByteSources.wrap(zipBytes);

		// Build the workspace and validate the versioned bundles exist.
		WorkspaceResource resource = importer.importResource(zipSource);
		BasicWorkspace workspace = new BasicWorkspace(resource);
		assertEquals(5, resource.getVersionedJvmClassBundles().size(), "Expected 5 versioned bundles: 9, 11, 16, 21, 25");

		// Build the tree model.
		WorkspacePathNode rootPath = PathNodes.workspacePath(workspace);
		WorkspaceRootTreeNode root = new WorkspaceRootTreeNode(new WorkspaceExplorerConfig(), rootPath);
		root.build();

		// Iterate over all versions, validate the path to the versioned class exists and that no duplicate tree paths exist.
		final int baseline = -1;
		int[] versions = new int[]{baseline, 9, 11, 16, 21, 25};
		Set<BundlePathNode> visitedNodes = Collections.newSetFromMap(new IdentityHashMap<>());
		for (int version : versions) {
			String versionName = version == baseline ? "baseline" : String.valueOf(version);
			ClassPathNode path = version == baseline ?
					workspace.findJvmClass(classPath) :
					workspace.findVersionedJvmClass(classPath, version);
			assertNotNull(path, "Could not find class path for version: " + versionName);
			WorkspaceTreeNode classNode = root.getNodeByPath(path);
			assertNotNull(classNode, "Could not find tree node for class path for version: " + versionName);
			BundlePathNode bundleNode = path.getParent().getParent();
			assertTrue(visitedNodes.add(bundleNode), "Duplicate bundle node found for version: " + versionName);
		}
		assertEquals(6, visitedNodes.size(), "Expected 6 unique bundle nodes for versions: baseline, 9, 11, 16, 21, 25");
	}

	@Test
	void dynamicallyAddedSupportingResourcesCreateDistinctResourceNodes() {
		// Ensure that when there are dynamically added supporting resources they properly get represented in the tree.
		WorkspaceResource primary = resourceWithFile("primary.txt");
		WorkspaceResource supportingA = resourceWithFile("support-a.txt");
		WorkspaceResource supportingB = resourceWithFile("support-b.txt");

		// Start with just the primary resource.
		BasicWorkspace workspace = new BasicWorkspace(primary, Collections.emptyList(), false);
		WorkspacePathNode rootPath = PathNodes.workspacePath(workspace);
		TestWorkspaceRootTreeNode root = new TestWorkspaceRootTreeNode(new WorkspaceExplorerConfig(), rootPath);

		// We should see the primary resource, but not the supporting resources.
		root.build();
		assertNotNull(root.getNodeByPath(rootPath.child(primary)), "Primary resource should be visible after build");

		// Add a supporting resources and validate they get their own nodes in the tree.
		workspace.addSupportingResource(supportingA);
		root.visitResourcePublic(supportingA);
		assertNotNull(root.getNodeByPath(rootPath.child(supportingA)), "First supporting resource should have its own node");

		// Add another supporting resource and validate it also gets its own node and that the prior nodes are not affected.
		workspace.addSupportingResource(supportingB);
		root.visitResourcePublic(supportingB);
		assertNotNull(root.getNodeByPath(rootPath.child(supportingB)), "Second supporting resource should have its own node");
		assertEquals(3, root.getSourceChildren().size(), "Expected distinct tree nodes for primary and both supporting resources");

		// Validate order of resources in the tree is as expected.
		List<TreeItem<PathNode<?>>> resourceNodes = root.getSourceChildren();
		assertSame(primary, resourceNodes.get(0).getValue().getValue(), "Primary resource should remain first");
		assertSame(supportingA, resourceNodes.get(1).getValue().getValue(), "First added resource should remain second");
		assertSame(supportingB, resourceNodes.get(2).getValue().getValue(), "Second added resource should remain third");
	}

	/**
	 * The named path sorter was getting confused when checking "does 'a' have 'b' as a parent-directory" if either
	 * String was empty, which is the case for classes in the default package. This led to inconsistent return value
	 * from the {@link Comparator#compare(Object, Object)} implementation which broke the binary search used in
	 * {@link WorkspaceTreeNode}.
	 *
	 * @see Named#STRING_PATH_COMPARATOR
	 */
	@Test
	void emptyDirDoesNotNamedPathSorting() {
		WorkspaceTreeNode root = new WorkspaceTreeNode(p5);

		// No matter what insertion order, the tree should sort correctly.
		ClassPathNode childModule = p3c.child("").child(new StubClassInfo("module-info"));
		ClassPathNode childFoo = p3c.child("example").child(new StubClassInfo("example/Foo"));
		ClassPathNode childBar = p3c.child("example").child(new StubClassInfo("example/Bar"));
		permutations(List.of(childModule, childFoo, childBar)).forEach(ordered -> {
			// Clear children from prior permutation run.
			root.getSourceChildren().clear();

			// Insert in this order.
			WorkspaceTreeNode bundle = root.getOrCreateNodeByPath(p3c);
			for (ClassPathNode path : ordered) {
				WorkspaceTreeNode node = WorkspaceTreeNode.getOrInsertIntoTree(root, path);
				assertNotNull(node, "Node not created for path: " + path.getValue().getName());
			}

			// Fetch now that tree is built.
			WorkspaceTreeNode ex1 = WorkspaceTreeNode.getOrInsertIntoTree(root, childFoo);
			WorkspaceTreeNode ex2 = WorkspaceTreeNode.getOrInsertIntoTree(root, childBar);
			WorkspaceTreeNode exM = WorkspaceTreeNode.getOrInsertIntoTree(root, childModule);

			// The tree should have both example paths have the same parent "example" node.
			// The bundle should see two children, the empty directory, and the "example" directory.
			List<TreeItem<PathNode<?>>> children = bundle.getSourceChildren();
			assertNotEquals(exM.getParent(), ex1.getParent()); // default-package vs example package
			assertSame(ex1.getParent(), ex2.getParent()); // both in example package
			assertEquals(2, children.size()); // example/ and default-package/
		});
	}

	@Test
	void defaultPackage() {
		WorkspaceTreeNode root = new WorkspaceTreeNode(p5);
		root.getOrCreateNodeByPath(default1);

		// Remove the info
		assertNotNull(root.getNodeByPath(default1), "Could not get info");
		assertTrue(root.removeNodeByPath(default1));
		assertNull(root.getNodeByPath(default1), "Info not removed");

		// The directory should be removed since the tree was linear
		assertNull(root.getNodeByPath(default2), "Could not get directory of info");
		assertFalse(root.removeNodeByPath(default2));
		assertNull(root.getNodeByPath(default2), "Directory of info not removed");

		// There is no more content in the bundle, so it should be gone too
		assertNull(root.getNodeByPath(p3f), "Could not get file bundle");
	}

	@Test
	void longPackageNamesDoNotRetainQuadraticPrefixData() {
		// A package with the maximum number of allowed segments, where each is long enough that the cumulative
		// prefixes of every level would add up to megabytes if each directory node retained its full prefix.
		WorkspaceExplorerConfig config = new WorkspaceExplorerConfig();
		String segment = "a".repeat(600);
		String hostilePackage = String.join("/", Collections.nCopies(config.getMaxTreeDirectoryDepth(), segment));
		JvmClassInfo cls = createEmptyClass(hostilePackage + "/Hostile");
		Workspace workspace = fromBundle(fromClasses(cls));
		WorkspaceRootTreeNode root = new WorkspaceRootTreeNode(config, PathNodes.workspacePath(workspace));
		root.build();

		// The directory values should have been cut to the length limit, with the marker of the truncation.
		List<String> directories = new ArrayList<>();
		collectDirectoryValues(root, directories);
		assertFalse(directories.isEmpty(), "Class was not added to the tree");
		int maxLength = config.getMaxTreeDirectoryLength() + "...".length();
		long totalChars = 0;
		for (String directory : directories) {
			assertTrue(directory.length() <= maxLength, "Directory value exceeds length limit: " + directory.length());
			totalChars += directory.length();
		}

		// Each level may hold its full prefix, but no prefix can exceed the limit.
		assertTrue(totalChars <= (long) directories.size() * maxLength);
		assertTrue(directories.stream().anyMatch(d -> d.endsWith("...")), "Truncation marker missing");
	}

	@Test
	void packageNamesBeyondDepthLimitAreTruncated() {
		// One segment more than the maximum allowed. With the default limits this is also one character over
		// the length limit, and both cuts must agree on the result.
		WorkspaceExplorerConfig config = new WorkspaceExplorerConfig();
		int maxDepth = config.getMaxTreeDirectoryDepth();
		String packageName = String.join("/", Collections.nCopies(maxDepth + 1, "a"));
		Workspace workspace = fromBundle(fromClasses(createEmptyClass(packageName + "/Foo")));
		WorkspaceRootTreeNode root = new WorkspaceRootTreeNode(config, PathNodes.workspacePath(workspace));
		root.build();

		// The original package name we built from, which is beyond the depth limit, should not be present in the tree.
		List<String> directories = new ArrayList<>();
		collectDirectoryValues(root, directories);
		assertFalse(directories.contains(packageName), "Package beyond depth limit was kept in full");

		// Instead, the deepest directory we allow should be present, with a truncation marker.
		String expected = String.join("/", Collections.nCopies(maxDepth, "a")) + "...";
		assertTrue(directories.contains(expected), "Package beyond depth limit was not truncated");
	}

	@Test
	void packageNamesWithinLimitsAreNotModified() {
		WorkspaceExplorerConfig config = new WorkspaceExplorerConfig();
		String packageName = String.join("/", Collections.nCopies(config.getMaxTreeDirectoryDepth(), "a"));
		assertTrue(packageName.length() < config.getMaxTreeDirectoryLength());
		Workspace workspace = fromBundle(fromClasses(createEmptyClass(packageName + "/Foo")));
		WorkspaceRootTreeNode root = new WorkspaceRootTreeNode(config, PathNodes.workspacePath(workspace));
		root.build();

		// Same test as above, but within the limits, so the original package name should be present in the tree and not truncated.
		List<String> directories = new ArrayList<>();
		collectDirectoryValues(root, directories);
		assertTrue(directories.contains(packageName), "Package at depth limit was altered");
		assertTrue(directories.stream().noneMatch(d -> d.endsWith("...")), "Package at depth limit was truncated");
	}

	@Test
	void removeNodesByPathsPrunesOnlyEmptiedParents() {
		WorkspaceTreeNode root = new WorkspaceTreeNode(p5);
		ClassPathNode a1 = p3c.child("a").child(new StubClassInfo("a/One"));
		ClassPathNode a2 = p3c.child("a").child(new StubClassInfo("a/Two"));
		ClassPathNode b1 = p3c.child("b").child(new StubClassInfo("b/One"));
		ClassPathNode c1 = p3c.child("c").child(new StubClassInfo("c/One"));
		for (ClassPathNode path : List.of(a1, a2, b1, c1))
			root.getOrCreateNodeByPath(path);

		// Removing everything in two of the three packages should remove those packages, but not the third.
		assertEquals(3, root.removeNodesByPaths(List.of(a1, a2, b1)));
		assertNull(root.getNodeByPath(a1));
		assertNull(root.getNodeByPath(a2));
		assertNull(root.getNodeByPath(b1));
		assertNull(root.getNodeByPath(p3c.child("a")), "Emptied package was not removed");
		assertNull(root.getNodeByPath(p3c.child("b")), "Emptied package was not removed");
		assertNotNull(root.getNodeByPath(c1), "Unrelated class was removed");
		assertNotNull(root.getNodeByPath(p3c), "Bundle with remaining content was removed");

		// Removing the last class should leave nothing but the root.
		assertEquals(1, root.removeNodesByPaths(List.of(c1)));
		assertNull(root.getNodeByPath(p3c), "Emptied bundle was not removed");
		assertTrue(root.getSourceChildren().isEmpty());
	}

	@Test
	void removeNodesByPathsHandlesMissingAndNestedPaths() {
		WorkspaceTreeNode root = new WorkspaceTreeNode(p5);
		ClassPathNode present = p3c.child("a").child(new StubClassInfo("a/Present"));
		ClassPathNode missing = p3c.child("a").child(new StubClassInfo("a/Missing"));
		root.getOrCreateNodeByPath(present);

		// Paths with no node are ignored, and the root cannot be removed from itself.
		assertEquals(0, root.removeNodesByPaths(List.of(missing, p5)));
		assertNotNull(root.getNodeByPath(present));

		// A directory and something inside of it can be removed together, in any order.
		DirectoryPathNode dir = p3c.child("a");
		assertEquals(2, root.removeNodesByPaths(List.of(present, dir)));
		assertNull(root.getNodeByPath(present));
		assertNull(root.getNodeByPath(dir));
	}

	@Test
	void liveUpdatesScaleWithLargePackages() {
		// Many classes in a single package, as seen in some obfuscated inputs.
		int count = 30_000;
		WorkspaceTreeNode root = new WorkspaceTreeNode(p5);
		DirectoryPathNode dir = p3c.child("pkg");
		List<ClassPathNode> paths = new ArrayList<>(count);
		for (int i = 0; i < count; i++)
			paths.add(dir.child(new StubClassInfo("pkg/C" + i)));
		for (ClassPathNode path : paths)
			root.getOrCreateNodeByPath(path);

		// The tree should be able to find all of the nodes, and then remove them all, in a reasonable time.
		Collections.shuffle(paths, new Random(1));
		assertTimeoutPreemptively(Duration.ofSeconds(8), () -> {
			for (ClassPathNode path : paths)
				assertNotNull(root.getNodeByPath(path));
		});
		assertTimeoutPreemptively(Duration.ofSeconds(8), () -> assertEquals(count, root.removeNodesByPaths(paths)));
		assertTrue(root.getSourceChildren().isEmpty());
	}

	@Test
	void batchedChangesOnlyApplyTheLastChangeToEachItem() {
		WorkspaceRootTreeNode root = new WorkspaceRootTreeNode(new WorkspaceExplorerConfig(), p5);
		StubClassInfo addedThenRemoved = new StubClassInfo("pkg/AddedThenRemoved");
		StubClassInfo removedThenAdded = new StubClassInfo("pkg/RemovedThenAdded");
		StubClassInfo removedThenAddedLatest = new StubClassInfo("pkg/RemovedThenAdded");
		ClassPathNode removedThenAddedPath = p3c.child("pkg").child(removedThenAdded);
		root.getOrCreateNodeByPath(removedThenAddedPath);

		// The item added then removed should not be in the tree, nothing was ever really added.
		// The item removed then added should be in the tree, as the latest info.
		WorkspaceRootTreeNode.UpdateBatch batch = root.batch();
		batch.put(primaryResource, primaryJvmBundle, addedThenRemoved);
		batch.remove(primaryResource, primaryJvmBundle, addedThenRemoved);
		batch.remove(primaryResource, primaryJvmBundle, removedThenAdded);
		batch.put(primaryResource, primaryJvmBundle, removedThenAddedLatest);
		batch.flush();

		assertNull(root.getNodeByPath(p3c.child("pkg").child(addedThenRemoved)), "Item removed in the same batch was added");
		WorkspaceTreeNode node = root.getNodeByPath(removedThenAddedPath);
		assertNotNull(node, "Item added after removal in the same batch was removed");
		assertSame(removedThenAddedLatest, ((ClassPathNode) node.getValue()).getValue(), "Node does not hold latest info");
	}

	@Test
	void batchedUpdateKeepsExistingNodeAndRenameKeepsSharedPackage() {
		WorkspaceRootTreeNode root = new WorkspaceRootTreeNode(new WorkspaceExplorerConfig(), p5);
		StubClassInfo oldClass = new StubClassInfo("pkg/Old");
		StubClassInfo updatedOldClass = new StubClassInfo("pkg/Old");
		StubClassInfo renamedClass = new StubClassInfo("pkg/New");
		ClassPathNode oldPath = p3c.child("pkg").child(oldClass);
		WorkspaceTreeNode oldNode = root.getOrCreateNodeByPath(oldPath);
		WorkspaceTreeNode packageNode = oldNode.getSourceParentNode();

		// An update replaces the info but keeps the node, so things like selection and cell state are preserved.
		WorkspaceRootTreeNode.UpdateBatch batch = root.batch();
		batch.put(primaryResource, primaryJvmBundle, updatedOldClass);
		batch.flush();
		assertSame(oldNode, root.getNodeByPath(oldPath), "Updated item got a new node");
		assertSame(updatedOldClass, ((ClassPathNode) oldNode.getValue()).getValue(), "Updated item still holds old info");

		// A rename adds the new class and removes the old one, in the same package. The package should not be
		// removed for a moment in between, since that discards its expansion state.
		batch.put(primaryResource, primaryJvmBundle, renamedClass);
		batch.remove(primaryResource, primaryJvmBundle, updatedOldClass);
		batch.flush();
		assertNull(root.getNodeByPath(oldPath));
		WorkspaceTreeNode renamedNode = root.getNodeByPath(p3c.child("pkg").child(renamedClass));
		assertNotNull(renamedNode);
		assertSame(packageNode, renamedNode.getSourceParentNode(), "Package node was replaced");
	}

	@Test
	void batchedChangesToOtherWorkspacesAreIgnored() {
		WorkspaceRootTreeNode root = new WorkspaceRootTreeNode(new WorkspaceExplorerConfig(), p5);
		WorkspaceResource otherResource = new WorkspaceResourceBuilder().build();
		StubClassInfo cls = new StubClassInfo("pkg/Foo");

		WorkspaceRootTreeNode.UpdateBatch batch = root.batch();
		batch.put(otherResource, primaryJvmBundle, cls);
		batch.flush();

		assertTrue(root.getSourceChildren().isEmpty(), "Item from a resource outside the workspace was added");
	}

	@Test
	void zeroWidthDir() {
		WorkspaceTreeNode root = new WorkspaceTreeNode(p5);
		root.getOrCreateNodeByPath(z1);

		// Remove the info
		assertNotNull(root.getNodeByPath(z1), "Could not get info");
		assertTrue(root.removeNodeByPath(z1));
		assertNull(root.getNodeByPath(z1), "Info not removed");

		// The directory should be removed since the tree was linear
		assertNull(root.getNodeByPath(z2), "Could not get directory of info");
		assertFalse(root.removeNodeByPath(z2));
		assertNull(root.getNodeByPath(z2), "Directory of info not removed");

		// There is no more content in the bundle, so it should be gone too
		assertNull(root.getNodeByPath(p3f), "Could not get file bundle");
	}

	@Test
	void removeOneOfTwoChildrenDoesNotPruneWholeTree() {
		WorkspaceTreeNode root = new WorkspaceTreeNode(p5);
		root.getOrCreateNodeByPath(p1a);
		root.getOrCreateNodeByPath(p1b);

		// Remove the info
		assertNotNull(root.getNodeByPath(p1a), "Could not get info");
		assertTrue(root.removeNodeByPath(p1a));
		assertNull(root.getNodeByPath(p1a), "Info not removed");

		// The package should be not be removed since the tree still has one class remaining
		assertNotNull(root.getNodeByPath(p2), "Could not get package of info");
		assertTrue(root.removeNodeByPath(p1b), "Info not removed");

		// Now the package should be removed
		assertNull(root.getNodeByPath(p2), "Package of info not removed");
		assertNull(root.getNodeByPath(p2b), "Parent of that package should not have been removed");

		// There is no more content in the bundle, so it should be gone too
		assertNull(root.getNodeByPath(p3c), "Could not get jvm class bundle");
		assertFalse(root.removeNodeByPath(p3c));
		assertNull(root.getNodeByPath(p3c), "Jvm class bundle not removed");
		assertNull(root.getNodeByPath(p2b), "Child of jvm class bundle still accessible after bundle removal");
	}

	@Test
	void removeNodeByPath() {
		WorkspaceTreeNode root = new WorkspaceTreeNode(p5);
		root.getOrCreateNodeByPath(p1a);

		// Remove the info
		assertNotNull(root.getNodeByPath(p1a), "Could not get info");
		assertTrue(root.removeNodeByPath(p1a));
		assertNull(root.getNodeByPath(p1a), "Info not removed");

		// The package should be removed since the tree was linear
		assertNull(root.getNodeByPath(p2), "Could not get package of info");
		assertFalse(root.removeNodeByPath(p2));
		assertNull(root.getNodeByPath(p2), "Package of info not removed");
		assertNull(root.getNodeByPath(p2b), "Parent of that package should not have been removed");

		// There is no more content in the bundle, so it should be gone too
		assertNull(root.getNodeByPath(p3c), "Could not get jvm class bundle");
		assertFalse(root.removeNodeByPath(p3c));
		assertNull(root.getNodeByPath(p3c), "Jvm class bundle not removed");
		assertNull(root.getNodeByPath(p2b), "Child of jvm class bundle still accessible after bundle removal");
	}

	@Test
	void getNodeByPath() {
		WorkspaceTreeNode root = new WorkspaceTreeNode(p5);
		root.getOrCreateNodeByPath(p1a);

		// Get each node, should exist.
		assertNotNull(root.getNodeByPath(p1a), "Could not get info");
		assertNotNull(root.getNodeByPath(p2), "Could not get package of info");
		assertNotNull(root.getNodeByPath(p2b), "Could not get parent package of info");
		assertNotNull(root.getNodeByPath(p3c), "Could not get bundle");
		assertNotNull(root.getNodeByPath(p4), "Could not get resource");
	}

	@Test
	void getOrCreateNodeByPath() {
		WorkspaceTreeNode root = new WorkspaceTreeNode(p5);

		// Get or create the deepest path should create all other parent paths.
		WorkspaceTreeNode result = root.getOrCreateNodeByPath(p1a);
		assertNotNull(result, "No result of get or create operation");
		assertEquals(result, root.getNodeByPath(p1a), "Could not get info");
		assertNotNull(root.getNodeByPath(p2), "Could not get package of info");
		assertNotNull(root.getNodeByPath(p2b), "Could not get parent package of info");
		assertNotNull(root.getNodeByPath(p3c), "Could not get bundle");
		assertNotNull(root.getNodeByPath(p4), "Could not get resource");

		// Try inserting with just the info missing.
		assertTrue(root.removeNodeByPath(p1a));
		result = root.getOrCreateNodeByPath(p1a);
		assertEquals(result, root.getNodeByPath(p1a), "Could not get info");

		// Try inserting with parent package missing.
		assertTrue(root.removeNodeByPath(p2b));
		result = root.getOrCreateNodeByPath(p1a);
		assertEquals(result, root.getNodeByPath(p1a), "Could not get info");

		// If we do repeated calls, the reference should always be the same since it acts as a getter.
		assertSame(result, root.getOrCreateNodeByPath(p1a));
		assertSame(root.getOrCreateNodeByPath(p3c), root.getOrCreateNodeByPath(p3c));
	}

	@Test
	@SuppressWarnings("deprecation")
	void matches() {
		WorkspaceTreeNode root = new WorkspaceTreeNode(p5);
		root.getOrCreateNodeByPath(p1a);

		// Get child-most item following the "top" of the tree.
		// Should yield the class info node.
		WorkspaceTreeNode child = root;
		while (!child.getChildren().isEmpty())
			child = (WorkspaceTreeNode) child.getChildren().getFirst();

		// Validate it is the node for the class info.
		assertTrue(child.matches(p1a));

		// Now do the same, but following the "source" tree.
		while (!child.getSourceChildren().isEmpty())
			child = (WorkspaceTreeNode) child.getSourceChildren().getFirst();

		// Validate it is the node for the class info.
		assertTrue(child.matches(p1a));
	}

	@Nonnull
	private static <T> Stream<List<T>> permutations(@Nonnull Collection<T> input) {
		if (input.size() == 1)
			return Stream.of(new ArrayList<>(input));
		return input.stream()
				.flatMap(first -> permutations(input.stream()
						.filter(a -> !a.equals(first))
						.toList())
						.map(ArrayList::new)
						.peek(l -> l.addFirst(first)));
	}

	@Nonnull
	private static WorkspaceFileResource embeddedResource(@Nonnull String sourceName, @Nonnull String fileName) {
		BasicFileBundle fileBundle = new BasicFileBundle();
		fileBundle.put(new StubFileInfo(fileName));
		return new WorkspaceFileResourceBuilder(new BasicJvmClassBundle(), fileBundle)
				.withFileInfo(new StubFileInfo(sourceName))
				.build();
	}

	@Nonnull
	private static WorkspaceFileResource equalityBombEmbeddedResource(@Nonnull String sourceName, @Nonnull String fileName) {
		BasicFileBundle fileBundle = new BasicFileBundle();
		fileBundle.put(new StubFileInfo(fileName));
		return new EqualityBombWorkspaceFileResource(new WorkspaceFileResourceBuilder(new BasicJvmClassBundle(), fileBundle)
				.withFileInfo(new StubFileInfo(sourceName)));
	}

	@Nonnull
	private static WorkspaceResource resourceWithFile(@Nonnull String fileName) {
		BasicFileBundle fileBundle = new BasicFileBundle();
		fileBundle.put(new StubFileInfo(fileName));
		return new WorkspaceResourceBuilder(new BasicJvmClassBundle(), fileBundle).build();
	}

	private static void collectDirectoryValues(@Nonnull WorkspaceTreeNode node, @Nonnull List<String> directories) {
		if (node.getValue() instanceof DirectoryPathNode directoryPath)
			directories.add(directoryPath.getValue());
		for (TreeItem<PathNode<?>> child : node.getSourceChildren())
			if (child instanceof WorkspaceTreeNode childNode)
				collectDirectoryValues(childNode, directories);
	}


	/**
	 * A resource that throws an exception if its equality or hash code is checked.
	 */
	private static class EqualityBombWorkspaceFileResource extends BasicWorkspaceFileResource {
		private EqualityBombWorkspaceFileResource(@Nonnull WorkspaceFileResourceBuilder builder) {
			super(builder);
		}

		@Override
		public boolean equals(Object o) {
			throw new AssertionError("Embedded resource comparison should not use equals");
		}

		@Override
		public int hashCode() {
			throw new AssertionError("Embedded resource comparison should not use hashCode");
		}
	}

	private static class TestWorkspaceRootTreeNode extends WorkspaceRootTreeNode {
		private TestWorkspaceRootTreeNode(@Nonnull WorkspaceExplorerConfig explorerConfig, @Nonnull WorkspacePathNode rootPath) {
			super(explorerConfig, rootPath);
		}

		private void visitResourcePublic(@Nonnull WorkspaceResource resource) {
			visitResource(resource);
		}
	}

	@Nested
	@SuppressWarnings("deprecation") // Intentionally testing filtered API which is marked deprecated to discourage use.
	class Filtered {
		@Test
		void insertWhileFilteredStillUpdatesChildren() {
			// Create workspace root, but apply a filter so that nothing is shown
			WorkspaceTreeNode workspaceNode = new WorkspaceTreeNode(p5);
			workspaceNode.predicateProperty().set(p -> false);

			// Insert the class, which should generate all paths between the class and the workspace node.
			WorkspaceTreeNode classNode = getOrInsertIntoTree(workspaceNode, p1a);
			assertNotNull(classNode, "Class not yielded by original assert");

			// Validate the filtered view is still empty, but the unfiltered model has children
			WorkspaceTreeNode node = workspaceNode;
			for (int d = 0; d < 5; d++) {
				assertTrue(node.getChildren().isEmpty(), "Filtered children list is not empty: depth=" + d);
				assertFalse(node.getSourceChildren().isEmpty(), "Unfiltered children list was empty: depth=" + d);
				node = Unchecked.cast(workspaceNode.getSourceChildren().getFirst());
			}
		}

		@Test
		void removeWhileFilteredStillUpdatesChildren() {
			// Create workspace root and insert the class, which should generate all paths between the class and the workspace node.
			WorkspaceTreeNode workspaceNode = new WorkspaceTreeNode(p5);
			WorkspaceTreeNode classNode = getOrInsertIntoTree(workspaceNode, p1a);
			assertNotNull(classNode, "Class not yielded by original assert");
			assertNotNull(workspaceNode.getNodeByPath(p1a), "Could not get class after setup");

			// Apply a filter so that nothing is shown.
			// We should still be able to access items via path-lookup though.
			workspaceNode.predicateProperty().set(p -> false);
			assertNotNull(workspaceNode.getNodeByPath(p1a), "Could not get class after filtering");

			// Validate the filtered view is still empty, but the unfiltered model has children
			assertTrue(workspaceNode.removeNodeByPath(p1a), "Class could not be removed");
			assertNull(workspaceNode.getNodeByPath(p1a), "Class accessible after removed");
		}

		@Test
		void removeWhileFilteredDoesNotEliminateOtherClasses() {
			// Create workspace root and insert the class, which should generate all paths between the class and the workspace node.
			WorkspaceTreeNode workspaceNode = new WorkspaceTreeNode(p5);
			WorkspaceTreeNode classNodeA = getOrInsertIntoTree(workspaceNode, p1a);
			WorkspaceTreeNode classNodeB = getOrInsertIntoTree(workspaceNode, p1b);
			WorkspaceTreeNode classNodeC = getOrInsertIntoTree(workspaceNode, p1c);
			assertNotNull(classNodeA, "Class not yielded by original assert");
			assertNotNull(classNodeB, "Class not yielded by original assert");
			assertNotNull(classNodeC, "Class not yielded by original assert");
			assertNotNull(workspaceNode.getNodeByPath(p1a), "Could not get class after setup");
			assertNotNull(workspaceNode.getNodeByPath(p1b), "Could not get class after setup");
			assertNotNull(workspaceNode.getNodeByPath(p1c), "Could not get class after setup");

			// Apply a filter so that nothing is shown.
			workspaceNode.predicateProperty().set(p -> false);

			// Remove 'Class A' and verify 'Class B' and 'Class C' are still accessible
			assertTrue(workspaceNode.removeNodeByPath(p1a), "Could not remove class after filtering");
			assertNull(workspaceNode.getNodeByPath(p1a), "Class A accessible after removed");
			assertNotNull(workspaceNode.getNodeByPath(p1b), "Class B not accessible after adjacent leaf removed");
			assertNotNull(workspaceNode.getNodeByPath(p1c), "Class C not accessible after adjacent leaf removed");
		}
	}

	@Nested
	class Insertion {
		@Test
		void insertClassGeneratesIntermediatesToWorkspaceNode() {
			WorkspaceTreeNode workspaceNode = new WorkspaceTreeNode(p5);

			// Insert the class, which should generate all paths between the class and the workspace node.
			WorkspaceTreeNode classNode = getOrInsertIntoTree(workspaceNode, p1a);
			assertNotNull(classNode, "Class not yielded by original assert");

			// Assert all package entries exist for: software.coley.recaf.test.dummy
			WorkspaceTreeNode packageDummy = classNode.getSourceParentNode();
			assertNotNull(packageDummy, "Missing node for package: 'software.coley.recaf.test.dummy'");
			WorkspaceTreeNode packageTest = packageDummy.getSourceParentNode();
			assertNotNull(packageTest, "Missing node for package: 'software.coley.recaf.test'");
			WorkspaceTreeNode packageRecaf = packageTest.getSourceParentNode();
			assertNotNull(packageRecaf, "Missing node for package: 'software.coley.recaf'");
			WorkspaceTreeNode packageColey = packageRecaf.getSourceParentNode();
			assertNotNull(packageColey, "Missing node for package: 'software.coley'");
			WorkspaceTreeNode packageSoftware = packageColey.getSourceParentNode();
			assertNotNull(packageSoftware, "Missing node for package: 'software'");

			// Bundle parent
			WorkspaceTreeNode bundleNode = packageSoftware.getSourceParentNode();
			assertNotNull(bundleNode, "Missing bundle node");
			assertTrue(bundleNode.getValue() instanceof BundlePathNode);

			// Resource parent
			WorkspaceTreeNode resourceNode = bundleNode.getSourceParentNode();
			assertNotNull(resourceNode, "Missing resource node");
			assertTrue(resourceNode.getValue() instanceof ResourcePathNode);

			// Workspace parent should be the same as the original item we had.
			WorkspaceTreeNode workspaceNode2 = resourceNode.getSourceParentNode();
			assertSame(workspaceNode, workspaceNode2);
		}

		@Test
		void duplicateInsertYieldsExistingNode() {
			// Create workspace root
			WorkspaceTreeNode workspaceNode = new WorkspaceTreeNode(p5);

			// Insert operation
			WorkspaceTreeNode classNode1 = getOrInsertIntoTree(workspaceNode, p1a);
			WorkspaceTreeNode classNode2 = getOrInsertIntoTree(workspaceNode, p1a);
			assertSame(classNode1, classNode2);
		}

		@Test
		void duplicateInsertYieldsExistingNodeOnRoot() {
			// Create workspace root
			WorkspaceTreeNode workspaceNode = new WorkspaceTreeNode(p5);

			// Insert operation, insert root value should yield self.
			WorkspaceTreeNode workspaceNode2 = getOrInsertIntoTree(workspaceNode, p5);
			assertSame(workspaceNode2, workspaceNode);
		}
	}
}
