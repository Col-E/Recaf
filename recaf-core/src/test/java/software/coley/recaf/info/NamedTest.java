package software.coley.recaf.info;

import jakarta.annotation.Nonnull;
import org.junit.jupiter.api.Test;
import software.coley.recaf.util.StringUtil;

import java.util.List;
import java.util.Objects;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests for {@link Named}.
 */
class NamedTest {
	// Slashes for structure, digits for natural ordering, mixed case for the case-insensitive fallback.
	private static final char[] ALPHABET = {'a', 'A', 'b', 'B', '0', '1', '9', '/', '/', '_', '.'};

	@Test
	void pathComparatorOrdersRootsThenSubdirectoriesThenFiles() {
		// Names without a directory come before names inside directories.
		assertTrue(Named.STRING_PATH_COMPARATOR.compare("Zed", "a/Foo") < 0);

		// Subdirectories come before the files of their parent directory.
		assertTrue(Named.STRING_PATH_COMPARATOR.compare("a/b/c/Foo", "a/b/Foo") < 0);
		assertTrue(Named.STRING_PATH_COMPARATOR.compare("a/b/Foo", "a/b/c/Foo") > 0);

		// Names sharing a directory are ordered naturally, case-insensitively first.
		assertTrue(Named.STRING_PATH_COMPARATOR.compare("a/File2", "a/file10") < 0);
		assertTrue(Named.STRING_PATH_COMPARATOR.compare("a/file", "a/File") > 0);
		assertEquals(0, Named.STRING_PATH_COMPARATOR.compare("a/File", "a/File"));
	}

	@Test
	void pathComparatorMatchesReferenceImplementation() {
		// The comparator has a shortcut for names in the same directory. For arbitrary names the ordering
		// must still be exactly what the straightforward implementation produces.
		Random random = new Random(25565);
		for (int i = 0; i < 200_000; i++) {
			String a = randomName(random);
			String b = random.nextBoolean() ? randomName(random) : sameDirectoryAs(random, a);
			int expected = Integer.signum(referencePathCompare(a, b));
			int actual = Integer.signum(Named.STRING_PATH_COMPARATOR.compare(a, b));
			assertEquals(expected, actual, "Ordering differs for '" + a + "' vs '" + b + "'");
			assertEquals(-actual, Integer.signum(Named.STRING_PATH_COMPARATOR.compare(b, a)),
					"Ordering not antisymmetric for '" + a + "' vs '" + b + "'");
		}
	}

	@Test
	void pathComparatorHandlesLongSharedDirectories() {
		// Long shared directories must still be ordered by the names after them.
		String directory = "a".repeat(60_000);
		List<String> ordered = List.of(directory + "/Class1", directory + "/class2", directory + "/Class10");
		for (int i = 0; i < ordered.size(); i++)
			for (int j = 0; j < ordered.size(); j++)
				assertEquals(Integer.signum(Integer.compare(i, j)),
						Integer.signum(Named.STRING_PATH_COMPARATOR.compare(ordered.get(i), ordered.get(j))));
	}

	@Nonnull
	private static String randomName(@Nonnull Random random) {
		int length = random.nextInt(13);
		StringBuilder sb = new StringBuilder(length);
		for (int i = 0; i < length; i++)
			sb.append(ALPHABET[random.nextInt(ALPHABET.length)]);
		return sb.toString();
	}

	@Nonnull
	private static String sameDirectoryAs(@Nonnull Random random, @Nonnull String name) {
		// Keep the directory of the given name but replace what comes after it.
		int slash = name.lastIndexOf('/');
		StringBuilder leaf = new StringBuilder();
		int length = random.nextInt(6);
		for (int i = 0; i < length; i++)
			leaf.append(ALPHABET[random.nextInt(ALPHABET.length)]);
		return name.substring(0, slash + 1) + leaf;
	}

	/**
	 * The path comparator as it was before the same-directory shortcut was added.
	 */
	@SuppressWarnings("StringEquality")
	private static int referencePathCompare(@Nonnull String a, @Nonnull String b) {
		String directoryPathA = StringUtil.cutOffAtLast(a, '/');
		String directoryPathB = StringUtil.cutOffAtLast(b, '/');
		if (!Objects.equals(directoryPathA, directoryPathB)) {
			if (directoryPathA == a && directoryPathB != b)
				return -1;
			if (directoryPathA != a && directoryPathB == b)
				return 1;
			if (directoryPathA.isEmpty())
				return -1;
			else if (directoryPathB.isEmpty())
				return 1;

			int sectionCountA = StringUtil.count('/', directoryPathA);
			int sectionCountB = StringUtil.count('/', directoryPathB);
			if (sectionCountA == sectionCountB) {
				int cmp = Named.STRING_COMPARATOR.compare(directoryPathA, directoryPathB);
				if (cmp != 0)
					return cmp;
			} else {
				if (directoryPathB.startsWith(directoryPathA))
					return 1;
				else if (directoryPathA.startsWith(directoryPathB))
					return -1;
			}
		}

		return Named.STRING_COMPARATOR.compare(a, b);
	}
}
