package software.coley.recaf.util.analysis;

import jakarta.annotation.Nonnull;
import jakarta.annotation.Nullable;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.MethodInsnNode;
import software.coley.recaf.util.analysis.lookup.BasicInvokeStaticLookup;
import software.coley.recaf.util.analysis.lookup.BasicInvokeVirtualLookup;
import software.coley.recaf.util.analysis.value.IntValue;
import software.coley.recaf.util.analysis.value.ObjectValue;
import software.coley.recaf.util.analysis.value.ReValue;
import software.coley.recaf.util.analysis.value.StringValue;
import software.coley.recaf.util.analysis.value.Values;

import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Random;
import java.util.TreeSet;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Tests for {@link BasicInvokeVirtualLookup} and {@link BasicInvokeStaticLookup}.
 */
class InvokeLookupTest {
	private static final BasicInvokeStaticLookup INVOKE_STATIC_LOOKUP = new BasicInvokeStaticLookup();
	private static final BasicInvokeVirtualLookup INVOKE_VIRTUAL_LOOKUP = new BasicInvokeVirtualLookup();

	// Number of random argument tuples tried per lookup entry, in addition to an all-first-samples tuple.
	private static final int RANDOM_TUPLES = 200;

	// Pools of sample values for each type. 
	private static final List<Object> STRINGS = List.of("", "hello", "Hello, World", "  padded  ", "123", "a,b,c", "ünï✓", "abc", "a", "-42", "3.5", "true", "CASE", "0x1F", "7", "11", "UTF-8", "ISO-8859-1");
	private static final List<Object> OBJECTS = java.util.Arrays.asList("obj", 5, 7L, 2.5d, 'c', (byte) 1, (short) 2, 1.5f, true, null);
	private static final List<Object> BOOLEANS = List.of(false, true);
	private static final List<Object> BYTES = List.of((byte) 0, (byte) 1, (byte) -1, Byte.MAX_VALUE, Byte.MIN_VALUE, (byte) 65);
	private static final List<Object> CHARS = List.of('a', 'Z', '0', ' ', '\0', 'é', '\uFFFF', '\uD83D', '_');
	private static final List<Object> SHORTS = List.of((short) 0, (short) 1, (short) -1, Short.MAX_VALUE, Short.MIN_VALUE, (short) 300);
	private static final List<Object> INTS = List.of(0, 1, -1, 2, 3, 10, Integer.MAX_VALUE, Integer.MIN_VALUE, 65, 255, 0x1234);
	private static final List<Object> LONGS = List.of(0L, 1L, -1L, 2L, 10L, Long.MAX_VALUE, Long.MIN_VALUE, 123456789012L);
	private static final List<Object> FLOATS = List.of(0f, -0f, 1.5f, -1.5f, 2.5f, Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY, Float.MAX_VALUE, Float.MIN_VALUE);
	private static final List<Object> DOUBLES = List.of(0d, -0d, 1.5d, -1.5d, 2.5d, Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY, Double.MAX_VALUE, Double.MIN_VALUE);
	private static final List<Object> CHARSETS = List.of(StandardCharsets.UTF_8, StandardCharsets.ISO_8859_1, StandardCharsets.US_ASCII, StandardCharsets.UTF_16);
	private static final List<Object> NUMBERS = List.of(5, 7L, 2.5d, 1.5f, (short) 3, (byte) -4, Integer.MIN_VALUE, Double.NaN);

	// Some entries take several interdependent arguments, such as a range and radix for parsing,
	// which random picks from the pools above are very unlikely to satisfy.
	private static final Map<String, List<Object[]>> EXTRA_TUPLES = Map.of(
			"java/lang/Integer.parseInt(Ljava/lang/CharSequence;III)I", List.of(new Object[]{"123", 0, 3, 10}, new Object[]{"x7f", 1, 3, 16}),
			"java/lang/Integer.parseUnsignedInt(Ljava/lang/CharSequence;III)I", List.of(new Object[]{"123", 0, 3, 10}, new Object[]{"x7f", 1, 3, 16}),
			"java/lang/Long.parseLong(Ljava/lang/CharSequence;III)J", List.of(new Object[]{"123", 0, 3, 10}, new Object[]{"x7f", 1, 3, 16}),
			"java/lang/Long.parseUnsignedLong(Ljava/lang/CharSequence;III)J", List.of(new Object[]{"123", 0, 3, 10}, new Object[]{"x7f", 1, 3, 16})
	);

	/** Marker for results that were not computed. */
	static final Object UNKNOWN = new Object() {
		@Override
		public String toString() {
			return "<unknown>";
		}
	};

	/** Marker for calls that threw. */
	static final Object THREW = new Object() {
		@Override
		public String toString() {
			return "<threw>";
		}
	};

	@Nested
	class Static {
		static List<String> registeredStaticKeys() throws ReflectiveOperationException {
			return registeredKeys(BasicInvokeStaticLookup.class);
		}

		@ParameterizedTest(name = "{0}")
		@MethodSource("registeredStaticKeys")
		void entryMatchesJdkBehavior(String key) throws ReflectiveOperationException {
			Method method = resolve(key);
			Class<?>[] parameters = method.getParameterTypes();
			MethodInsnNode insn = new MethodInsnNode(Opcodes.INVOKESTATIC,
					Type.getInternalName(ownerOf(key)),
					method.getName(), Type.getMethodDescriptor(method));

			List<Object[]> tuples = tuples(key, null, parameters);
			assertThat(tuples).as("Sample values for parameters of %s", key).isNotNull();

			List<String> mismatches = new ArrayList<>();
			int successes = 0;
			for (Object[] args : tuples) {
				Object expected = invokeReal(method, null, args);
				if (expected != THREW)
					successes++;

				List<ReValue> values = new ArrayList<>();
				for (int i = 0; i < args.length; i++)
					values.add(Values.toValue(args[i], parameters[i]));

				Object actual = toObject(INVOKE_STATIC_LOOKUP.get(insn, values), method.getReturnType());
				String mismatch = compare(expected, actual);
				if (mismatch != null)
					mismatches.add("args " + InvokeLookupTest.toString(args) + ": " + mismatch);
			}

			// If no input works for the base, the test doesn't prove anything.
			assertThat(successes).as("Samples that did not throw for %s", key).isPositive();

			// Otherwise, they should all match.
			assertThat(mismatches).as("Mismatches for %s", key).isEmpty();
		}

		@Test
		void hasLookupOnlyForRegisteredMethods() {
			assertThat(INVOKE_STATIC_LOOKUP.hasLookup(new MethodInsnNode(Opcodes.INVOKESTATIC, "java/lang/Math", "max", "(II)I"))).isTrue();

			// Wrong descriptor, wrong name, and wrong owner all miss.
			assertThat(INVOKE_STATIC_LOOKUP.hasLookup(new MethodInsnNode(Opcodes.INVOKESTATIC, "java/lang/Math", "max", "(JJ)I"))).isFalse();
			assertThat(INVOKE_STATIC_LOOKUP.hasLookup(new MethodInsnNode(Opcodes.INVOKESTATIC, "java/lang/Math", "nope", "(II)I"))).isFalse();
			assertThat(INVOKE_STATIC_LOOKUP.hasLookup(new MethodInsnNode(Opcodes.INVOKESTATIC, "java/lang/Nope", "max", "(II)I"))).isFalse();
		}

		@Test
		void unregisteredMethodYieldsUnknownValueOfReturnType() {
			// Unknown results should be typed so that analysis can continue with them.
			MethodInsnNode intResult = new MethodInsnNode(Opcodes.INVOKESTATIC, "some/Type", "foo", "(I)I");
			ReValue intValue = INVOKE_STATIC_LOOKUP.get(intResult, List.of(Values.toIntValue(1)));
			assertThat(intValue).isInstanceOf(IntValue.class);
			assertThat(intValue.hasKnownValue()).isFalse();

			MethodInsnNode stringResult = new MethodInsnNode(Opcodes.INVOKESTATIC, "some/Type", "foo", "()Ljava/lang/String;");
			ReValue stringValue = INVOKE_STATIC_LOOKUP.get(stringResult, List.of());
			assertThat(stringValue).isInstanceOf(StringValue.class);
			assertThat(stringValue.hasKnownValue()).isFalse();
		}

		@Test
		void throwingComputationYieldsUnknownValue() {
			// Integer division by zero throws in the JDK.
			// The lookups don't handle exceptions (EvaluatorModel would be used for that) and instead yield unknown values.
			MethodInsnNode floorDiv = new MethodInsnNode(Opcodes.INVOKESTATIC, "java/lang/Math", "floorDiv", "(II)I");
			ReValue result = INVOKE_STATIC_LOOKUP.get(floorDiv, List.of(Values.toIntValue(1), Values.toIntValue(0)));
			assertThat(result).isInstanceOf(IntValue.class);
			assertThat(result.hasKnownValue()).isFalse();
		}
	}

	@Nested
	class Virtual {
		static List<String> registeredVirtualKeys() throws ReflectiveOperationException {
			return registeredKeys(BasicInvokeVirtualLookup.class);
		}

		@ParameterizedTest(name = "{0}")
		@MethodSource("registeredVirtualKeys")
		void entryMatchesJdkBehavior(String key) throws ReflectiveOperationException {
			Method method = resolve(key);
			Class<?> owner = ownerOf(key);
			Class<?>[] parameters = method.getParameterTypes();
			MethodInsnNode insn = new MethodInsnNode(owner.isInterface() ? Opcodes.INVOKEINTERFACE : Opcodes.INVOKEVIRTUAL,
					Type.getInternalName(owner), method.getName(), Type.getMethodDescriptor(method), owner.isInterface());

			List<Object> receivers = receiverSamples(owner);
			assertThat(receivers).as("Sample receivers of %s", owner).isNotNull();
			List<Object[]> tuples = tuples(key, receivers, parameters);
			assertThat(tuples).as("Sample values for parameters of %s", key).isNotNull();

			List<String> mismatches = new ArrayList<>();
			int successes = 0;
			for (Object[] tuple : tuples) {
				Object receiver = tuple[0];
				Object[] args = java.util.Arrays.copyOfRange(tuple, 1, tuple.length);
				Object expected = invokeReal(method, receiver, args);
				if (expected != THREW)
					successes++;

				ReValue context = Values.toValue(receiver, owner);
				List<ReValue> values = new ArrayList<>();
				for (int i = 0; i < args.length; i++)
					values.add(Values.toValue(args[i], parameters[i]));

				Object actual = toObject(INVOKE_VIRTUAL_LOOKUP.get(insn, context, values), method.getReturnType());
				String mismatch = compare(expected, actual);
				if (mismatch != null)
					mismatches.add("receiver "
							+ InvokeLookupTest.toString(receiver) + ", args "
							+ InvokeLookupTest.toString(args) + ": " + mismatch);
			}

			// If no input works for the base, the test doesn't prove anything.
			assertThat(successes).as("Samples that did not throw for %s", key).isPositive();

			// Otherwise, they should all match.
			assertThat(mismatches).as("Mismatches for %s", key).isEmpty();
		}

		@Test
		void hasLookupOnlyForRegisteredMethods() {
			assertThat(INVOKE_VIRTUAL_LOOKUP.hasLookup(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, "java/lang/String", "length", "()I"))).isTrue();
			assertThat(INVOKE_VIRTUAL_LOOKUP.hasLookup(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, "java/lang/String", "length", "()J"))).isFalse();
			assertThat(INVOKE_VIRTUAL_LOOKUP.hasLookup(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, "java/lang/String", "nope", "()I"))).isFalse();
			assertThat(INVOKE_VIRTUAL_LOOKUP.hasLookup(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, "java/lang/Nope", "length", "()I"))).isFalse();
		}

		@Test
		void unregisteredMethodYieldsUnknownValueOfReturnType() {
			ReValue context = Values.toStringValue("text");
			ReValue intValue = INVOKE_VIRTUAL_LOOKUP.get(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, "some/Type", "foo", "()I"), context, List.of());
			assertThat(intValue).isInstanceOf(IntValue.class);
			assertThat(intValue.hasKnownValue()).isFalse();

			ReValue stringValue = INVOKE_VIRTUAL_LOOKUP.get(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, "some/Type", "foo", "()Ljava/lang/String;"), context, List.of());
			assertThat(stringValue).isInstanceOf(StringValue.class);
			assertThat(stringValue.hasKnownValue()).isFalse();
		}

		@Test
		void throwingComputationYieldsUnknownValue() {
			// 'charAt' out of range throws in the JDK.
			// The lookups don't handle exceptions (EvaluatorModel would be used for that) and instead yield unknown values.
			MethodInsnNode charAt = new MethodInsnNode(Opcodes.INVOKEVIRTUAL, "java/lang/String", "charAt", "(I)C");
			ReValue result = INVOKE_VIRTUAL_LOOKUP.get(charAt, Values.toStringValue("abc"), List.of(Values.toIntValue(10)));
			assertThat(result).isInstanceOf(IntValue.class);
			assertThat(result.hasKnownValue()).isFalse();
		}

	}

	/**
	 * @param lookupType
	 * 		Lookup implementation class.
	 *
	 * @return Keys of all entries registered in the lookup, as {@code owner.nameDescriptor}.
	 */
	@Nonnull
	@SuppressWarnings("unchecked")
	static List<String> registeredKeys(@Nonnull Class<?> lookupType) throws ReflectiveOperationException {
		// The table is private and populated statically, and reading it is the only way to be sure we cover every entry.
		Field field = lookupType.getDeclaredField("METHODS");
		field.setAccessible(true);
		return new ArrayList<>(new TreeSet<>(((Map<String, ?>) field.get(null)).keySet()));
	}

	/**
	 * @param key
	 * 		Lookup key.
	 *
	 * @return Class the key names as the owner of the method.
	 */
	@Nonnull
	static Class<?> ownerOf(@Nonnull String key) throws ClassNotFoundException {
		int descStart = key.indexOf('(');
		return Class.forName(key.substring(0, key.lastIndexOf('.', descStart)).replace('/', '.'));
	}

	/**
	 * @param key
	 * 		Lookup key.
	 *
	 * @return The JDK method the key refers to.
	 */
	@Nonnull
	static Method resolve(@Nonnull String key) throws ReflectiveOperationException {
		int descStart = key.indexOf('(');
		int nameStart = key.lastIndexOf('.', descStart);
		String name = key.substring(nameStart + 1, descStart);
		String desc = key.substring(descStart);
		for (Method method : ownerOf(key).getMethods()) {
			if (method.getName().equals(name) && Type.getMethodDescriptor(method).equals(desc))
				return method;
		}
		throw new NoSuchMethodException(key);
	}

	/**
	 * @param type
	 * 		Type to get sample values of.
	 *
	 * @return Sample java values for the type, or {@code null} when the type is not supported.
	 */
	@Nullable
	static List<Object> samples(@Nonnull Class<?> type) {
		if (type == boolean.class || type == Boolean.class) return BOOLEANS;
		if (type == byte.class || type == Byte.class) return BYTES;
		if (type == char.class || type == Character.class) return CHARS;
		if (type == short.class || type == Short.class) return SHORTS;
		if (type == int.class || type == Integer.class) return INTS;
		if (type == long.class || type == Long.class) return LONGS;
		if (type == float.class || type == Float.class) return FLOATS;
		if (type == double.class || type == Double.class) return DOUBLES;
		if (type == String.class || type == CharSequence.class) return STRINGS;
		if (type == Number.class) return NUMBERS;
		if (type == Charset.class) return CHARSETS;
		if (type == Object.class) return OBJECTS;
		if (type == boolean[].class) return List.of(new boolean[0], new boolean[]{true}, new boolean[]{true, false, true});
		if (type == byte[].class) return List.of(new byte[0], new byte[]{1}, new byte[]{3, -1, 2}, new byte[]{1, 2, 3, 4, 5});
		if (type == char[].class) return List.of(new char[0], new char[]{'a'}, new char[]{'c', 'a', 'b'}, "hello".toCharArray());
		if (type == short[].class) return List.of(new short[0], new short[]{1}, new short[]{3, -1, 2});
		if (type == int[].class) return List.of(new int[0], new int[]{1}, new int[]{3, -1, 2}, new int[]{5, 5, 1, 9});
		if (type == long[].class) return List.of(new long[0], new long[]{1}, new long[]{3, -1, 2});
		if (type == float[].class) return List.of(new float[0], new float[]{1.5f}, new float[]{3, -1, 2.5f});
		if (type == double[].class) return List.of(new double[0], new double[]{1.5}, new double[]{3, -1, 2.5});
		if (type == String[].class) return List.of(new String[0], new String[]{"a"}, new String[]{"b", "a", "c"});
		if (type == CharSequence[].class) return List.of(new CharSequence[0], new CharSequence[]{"a"}, new CharSequence[]{"b", "a", "c"});
		if (type == Object[].class) return List.of(new Object[0], new Object[]{"a"}, new Object[]{"b", 1, "c"});
		return null;
	}

	/**
	 * @param contextSamples
	 * 		Sample values for the receiver, if the method is not static.
	 * @param parameters
	 * 		Parameter types.
	 * @param key
	 * 		Lookup key, used to seed the random tuples and to find any hand-picked tuples.
	 *
	 * @return List of {@code [context?, args...]} tuples, or {@code null} when some type has no samples.
	 */
	@Nullable
	static List<Object[]> tuples(@Nonnull String key, @Nullable List<Object> contextSamples, @Nonnull Class<?>[] parameters) {
		List<List<Object>> pools = new ArrayList<>();
		if (contextSamples != null)
			pools.add(contextSamples);
		for (Class<?> parameter : parameters) {
			List<Object> samples = samples(parameter);
			if (samples == null)
				return null;
			pools.add(samples);
		}

		// Always try the first samples, then a reproducible random walk over the rest.
		List<Object[]> tuples = new ArrayList<>();
		Random random = new Random(key.hashCode());
		int count = pools.isEmpty() ? 1 : RANDOM_TUPLES + 1;
		for (int t = 0; t < count; t++) {
			Object[] tuple = new Object[pools.size()];
			for (int i = 0; i < tuple.length; i++) {
				List<Object> pool = pools.get(i);
				tuple[i] = pool.get(t == 0 ? 0 : random.nextInt(pool.size()));
			}

			// Lengths like 'Integer.MAX_VALUE' make methods such as 'Arrays.copyOf' try to allocate gigabytes... Lets not.
			if (!requestsHugeArray(parameters, tuple, contextSamples != null ? 1 : 0))
				tuples.add(tuple);
		}
		tuples.addAll(EXTRA_TUPLES.getOrDefault(key, List.of()));
		return tuples;
	}

	/**
	 * @param owner
	 * 		Type that declares a virtual method.
	 *
	 * @return Sample receiver values, or {@code null} if the type is not supported.
	 */
	@Nullable
	static List<Object> receiverSamples(@Nonnull Class<?> owner) {
		return samples(owner);
	}

	/**
	 * @param value
	 * 		Result of a lookup.
	 * @param type
	 * 		Return type of the modeled method.
	 *
	 * @return Java value of the result, or {@link #UNKNOWN} when the value is not fully known.
	 */
	@Nullable
	public static Object toObject(@Nonnull ReValue value, @Nonnull Class<?> type) {
		if (type.isPrimitive()) {
			if (!value.hasKnownValue())
				return UNKNOWN;
			return Values.asTypedObject(value, type);
		}
		if (!(value instanceof ObjectValue object))
			throw new IllegalStateException("Result " + value + " does not match " + type);
		if (object.isNull())
			return null;
		if (!value.hasKnownValue())
			return UNKNOWN;
		return Values.asTypedObject(value, type);
	}

	/**
	 * @param method
	 * 		Method to invoke.
	 * @param receiver
	 * 		Receiver, or {@code null} for static methods.
	 * @param args
	 * 		Arguments. Arrays are copied first, since some methods modify them.
	 *
	 * @return Return value of the method, or {@link #THREW} if it threw.
	 */
	@Nullable
	static Object invokeReal(@Nonnull Method method, @Nullable Object receiver, @Nonnull Object[] args) throws IllegalAccessException {
		Object[] copy = Arrays.stream(args)
				.map(InvokeLookupTest::copyIfArray)
				.toArray();
		try {
			return method.invoke(receiver, copy);
		} catch (InvocationTargetException ex) {
			return THREW;
		}
	}

	/**
	 * @param expected
	 * 		Result from the real method.
	 * @param actual
	 * 		Result from the lookup.
	 *
	 * @return {@code null} when the lookup agrees with the real method, otherwise a description of the mismatch.
	 */
	@Nullable
	static String compare(@Nullable Object expected, @Nullable Object actual) {
		// When the real method throws, the lookup is expected to decline rather than invent a value.
		if (expected == THREW)
			return actual == UNKNOWN ? null : "real method threw but lookup gave " + toString(actual);
		if (!Objects.deepEquals(expected, actual))
			return "expected " + toString(expected) + " but lookup gave " + toString(actual);
		return null;
	}

	/**
	 * @param value
	 * 		Some value.
	 *
	 * @return Readable form of the value.
	 */
	@Nonnull
	static String toString(@Nullable Object value) {
		if (value == null)
			return "null";
		String text = Arrays.deepToString(new Object[]{value});
		return text.substring(1, text.length() - 1) + " (" + value.getClass().getSimpleName() + ")";
	}

	private static boolean requestsHugeArray(@Nonnull Class<?>[] parameters, @Nonnull Object[] tuple, int offset) {
		boolean hasArray = Arrays.stream(parameters).anyMatch(Class::isArray);
		if (!hasArray)
			return false;
		for (int i = offset; i < tuple.length; i++) {
			if (tuple[i] instanceof Integer n && Math.abs((long) n) > (1 << 20))
				return true;
			if (tuple[i] instanceof Long n && Math.abs(n) > (1 << 20))
				return true;
		}
		return false;
	}

	@Nullable
	private static Object copyIfArray(@Nullable Object value) {
		if (value instanceof boolean[] a) return a.clone();
		if (value instanceof byte[] a) return a.clone();
		if (value instanceof char[] a) return a.clone();
		if (value instanceof short[] a) return a.clone();
		if (value instanceof int[] a) return a.clone();
		if (value instanceof long[] a) return a.clone();
		if (value instanceof float[] a) return a.clone();
		if (value instanceof double[] a) return a.clone();
		if (value instanceof Object[] a) return a.clone();
		return value;
	}
}
