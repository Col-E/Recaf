package software.coley.recaf.util.analysis;

import jakarta.annotation.Nonnull;
import jakarta.annotation.Nullable;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.ArgumentMatchers;
import org.mockito.Mockito;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import software.coley.recaf.services.inheritance.InheritanceGraph;
import software.coley.recaf.util.analysis.eval.InstanceFactory;
import software.coley.recaf.util.analysis.eval.InstanceMapper;
import software.coley.recaf.util.analysis.eval.InstancedObjectValue;
import software.coley.recaf.util.analysis.eval.MethodInvokeHandler;
import software.coley.recaf.util.analysis.eval.MethodInvokeStaticHandler;
import software.coley.recaf.util.analysis.value.ObjectValue;
import software.coley.recaf.util.analysis.value.ReValue;
import software.coley.recaf.util.analysis.value.Values;

import javax.crypto.Cipher;
import javax.crypto.CipherInputStream;
import javax.crypto.CipherOutputStream;
import javax.crypto.KeyGenerator;
import javax.crypto.Mac;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.PBEKeySpec;
import javax.crypto.spec.SecretKeySpec;
import java.io.BufferedInputStream;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Array;
import java.lang.reflect.Constructor;
import java.lang.reflect.Executable;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.nio.Buffer;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.CharBuffer;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.security.Key;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.AbstractMap;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Random;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Supplier;
import java.util.zip.Inflater;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Tests for {@link InstanceFactory}.
 */
class InstanceFactoryTest {
	private static final InstanceFactory FACTORY = new InstanceFactory();

	// Number of random argument tuples tried per registration, in addition to an all-first-samples tuple.
	private static final int TUPLES = 100;

	// Contents of streams and buffers used as receivers and arguments.
	private static final byte[] RAMP = ramp();
	private static final byte[] KEY_BYTES = {1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16};
	private static final byte[] PAYLOAD = payload();
	private static final byte[] UTF_PAYLOAD = utfPayload();

	// Pool of sample strings.
	private static final List<String> STRINGS = List.of("", "hello", "Hello, World", "  padded  ", "a,b,c,a", "ünï✓", "a", "z", "-42", "UTF-8",
			"SHA-256", "AES", "HmacSHA256", "PBKDF2WithHmacSHA1", "AES/CBC/PKCS5Padding", "SHA1PRNG");

	// Suppliers of fresh receivers by owner type, and of fresh arguments by parameter type.
	private static final Map<String, List<Supplier<Object>>> RECEIVERS = new HashMap<>();
	private static final Map<Class<?>, List<Supplier<Object>>> SAMPLES = new HashMap<>();

	static {
		registerReceivers();
		registerSamples();
	}

	@Nested
	class MethodHandlers {
		static List<String> registeredHandlerKeys() throws ReflectiveOperationException {
			return registeredKeys("methodHandlers");
		}

		@ParameterizedTest(name = "{0}")
		@MethodSource("registeredHandlerKeys")
		void handlerMatchesHostMethod(String key) throws ReflectiveOperationException {
			Method method = resolve(key);
			MethodInvokeHandler<?> handler = registeredEntry("methodHandlers", key);
			Class<?> owner = ownerOf(key);
			Class<?>[] parameters = method.getParameterTypes();

			List<Supplier<Object>> receivers = receivers(owner);
			assertThat(receivers).as("Sample receivers of %s", owner).isNotNull();
			List<List<Supplier<Object>>> tuples = tuples(parameters, key.hashCode(), Map.of());
			assertThat(tuples).as("Sample values for parameters of %s", key).isNotNull();

			// Values that the host generates randomly cannot be compared.
			boolean nondeterministic = owner.getName().equals("java.security.SecureRandom")
					|| owner.getName().equals("javax.crypto.KeyGenerator");

			List<String> mismatches = new ArrayList<>();
			int successes = 0;
			for (Supplier<Object> receiver : receivers) {
				for (List<Supplier<Object>> tuple : tuples) {
					Object[] hostArguments = tuple.stream().map(Supplier::get).toArray();
					Object[] handlerArguments = tuple.stream().map(Supplier::get).toArray();
					Outcome expected = invokeHost(method, receiver.get(), hostArguments);
					Outcome actual = invokeHandler(handler, method, receiver.get(), handlerArguments);
					if (expected.error() == null)
						successes++;

					String mismatch = compare(expected, actual, nondeterministic);
					if (mismatch != null && mismatches.size() < 5)
						mismatches.add("args " + InstanceFactoryTest.toString(tuple.stream().map(Supplier::get).toList()) + ": " + mismatch);
				}
			}

			// If no input works for the base, the test doesn't prove anything.
			assertThat(successes).as("Samples that did not throw for %s", key).isPositive();

			// Otherwise, they should all match.
			assertThat(mismatches).as("Mismatches for %s", key).isEmpty();
		}

		@Test
		void handlersAreFoundByOwnerNameAndDescriptor() {
			assertThat(FACTORY.getMethodHandler(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, "java/lang/String", "length", "()I"))).isNotNull();

			// Wrong descriptor, wrong name, and wrong owner all miss.
			assertThat(FACTORY.getMethodHandler(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, "java/lang/String", "length", "()J"))).isNull();
			assertThat(FACTORY.getMethodHandler(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, "java/lang/String", "nope", "()I"))).isNull();
			assertThat(FACTORY.getMethodHandler(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, "java/lang/Nope", "length", "()I"))).isNull();

			// Static handlers are registered separately.
			assertThat(FACTORY.getMethodHandler(new MethodInsnNode(Opcodes.INVOKESTATIC, "java/util/Arrays", "fill", "([II)V"))).isNull();
		}
	}

	@Nested
	class StaticMethodHandlers {
		static List<String> registeredStaticHandlerKeys() throws ReflectiveOperationException {
			return registeredKeys("staticMethodHandlers");
		}

		@ParameterizedTest(name = "{0}")
		@MethodSource("registeredStaticHandlerKeys")
		void handlerMatchesHostMethod(String key) throws ReflectiveOperationException {
			Method method = resolve(key);
			MethodInvokeStaticHandler handler = registeredEntry("staticMethodHandlers", key);
			Class<?>[] parameters = method.getParameterTypes();

			// Copying between arrays needs arrays for its 'Object' parameters.
			Map<Integer, List<Supplier<Object>>> overrides = key.equals("java/lang/System.arraycopy(Ljava/lang/Object;ILjava/lang/Object;II)V") ?
					arraycopyOverrides() : Map.of();
			List<List<Supplier<Object>>> tuples = tuples(parameters, key.hashCode(), overrides);
			assertThat(tuples).as("Sample values for parameters of %s", key).isNotNull();

			// Arrays are tried as modeled arrays, and as host backed arrays, which is what handlers produce.
			List<String> mismatches = new ArrayList<>();
			int successes = 0;
			for (boolean hostArrays : new boolean[]{false, true}) {
				for (List<Supplier<Object>> tuple : tuples) {
					Object[] hostArguments = tuple.stream().map(Supplier::get).toArray();
					Object[] handlerArguments = tuple.stream().map(Supplier::get).toArray();
					Outcome expected = invokeHost(method, null, hostArguments);
					Outcome actual = invokeStaticHandler(handler, method, handlerArguments, hostArrays);
					if (expected.error() == null)
						successes++;

					String mismatch = compare(expected, actual, false);
					if (mismatch != null && mismatches.size() < 5)
						mismatches.add((hostArrays ? "host arrays " : "modeled arrays ") + "args "
								+ InstanceFactoryTest.toString(tuple.stream().map(Supplier::get).toList()) + ": " + mismatch);
				}
			}

			// If no input works for the base, the test doesn't prove anything.
			assertThat(successes).as("Samples that did not throw for %s", key).isPositive();

			// Otherwise, they should all match.
			assertThat(mismatches).as("Mismatches for %s", key).isEmpty();
		}

		@Test
		void handlersAreFoundByOwnerNameAndDescriptor() {
			assertThat(FACTORY.getStaticMethodHandler(new MethodInsnNode(Opcodes.INVOKESTATIC, "java/util/Arrays", "fill", "([II)V"))).isNotNull();

			// Wrong descriptor, wrong name, and wrong owner all miss.
			assertThat(FACTORY.getStaticMethodHandler(new MethodInsnNode(Opcodes.INVOKESTATIC, "java/util/Arrays", "fill", "([JI)V"))).isNull();
			assertThat(FACTORY.getStaticMethodHandler(new MethodInsnNode(Opcodes.INVOKESTATIC, "java/util/Arrays", "nope", "([II)V"))).isNull();
			assertThat(FACTORY.getStaticMethodHandler(new MethodInsnNode(Opcodes.INVOKESTATIC, "java/util/Nope", "fill", "([II)V"))).isNull();
		}
	}

	@Nested
	class Mappers {
		static List<String> registeredMapperKeys() throws ReflectiveOperationException {
			return registeredKeys("mappers");
		}

		@ParameterizedTest(name = "{0}")
		@MethodSource("registeredMapperKeys")
		void mapperMatchesHostFactory(String key) throws ReflectiveOperationException {
			InstanceMapper mapper = registeredEntry("mappers", key);
			Class<?> owner = ownerOf(key);

			// Constructors are registered without a name, as 'owner.(desc)V'.
			int descStart = key.indexOf('(');
			boolean constructor = key.charAt(descStart - 1) == '.';
			Executable executable = constructor ? resolveConstructor(owner, key.substring(descStart)) : resolve(key);
			Class<?>[] parameters = executable.getParameterTypes();
			List<List<Supplier<Object>>> tuples = tuples(parameters, key.hashCode(), Map.of());
			assertThat(tuples).as("Sample values for parameters of %s", key).isNotNull();

			// Values that the host generates randomly cannot be compared.
			boolean nondeterministic = owner.getName().equals("java.security.SecureRandom")
					|| owner.getName().equals("java.util.Random") && parameters.length == 0;

			List<String> mismatches = new ArrayList<>();
			int successes = 0;
			for (List<Supplier<Object>> tuple : tuples) {
				Object[] hostArguments = tuple.stream().map(Supplier::get).toArray();
				Object[] mapperArguments = tuple.stream().map(Supplier::get).toArray();
				Outcome expected = invokeHostFactory(executable, hostArguments);
				Outcome actual = invokeMapper(mapper, executable, mapperArguments);
				if (expected.error() == null)
					successes++;

				String mismatch = compare(expected, actual, nondeterministic);
				if (mismatch != null && mismatches.size() < 5)
					mismatches.add("args " + InstanceFactoryTest.toString(tuple.stream().map(Supplier::get).toList()) + ": " + mismatch);
			}

			// If no input works for the base, the test doesn't prove anything.
			assertThat(successes).as("Samples that did not throw for %s", key).isPositive();

			// Otherwise, they should all match.
			assertThat(mismatches).as("Mismatches for %s", key).isEmpty();
		}

		@Test
		void mappersAreFoundWithOrWithoutAMethodName() {
			// Constructors are registered by owner and descriptor only, while static factories also include their name.
			assertThat(FACTORY.getMapper(new MethodInsnNode(Opcodes.INVOKESPECIAL, "java/lang/StringBuilder", "<init>", "()V"))).isNotNull();
			assertThat(FACTORY.getMapper(new MethodInsnNode(Opcodes.INVOKESPECIAL, "java/lang/StringBuilder", "<init>", "(J)V"))).isNull();
			assertThat(FACTORY.getMapper(new MethodInsnNode(Opcodes.INVOKESTATIC, "java/util/List", "of", "()Ljava/util/List;"))).isNotNull();
			assertThat(FACTORY.getMapper(new MethodInsnNode(Opcodes.INVOKESTATIC, "java/util/List", "nope", "()Ljava/util/List;"))).isNull();
		}

		@Test
		void onlyConstructibleTypesAreSupportedTypes() {
			assertThat(FACTORY.isSupportedType("java/lang/StringBuilder")).isTrue();
			assertThat(FACTORY.isSupportedType("java/util/ArrayList")).isTrue();

			// Static factory owners are not allocatable through 'NEW', and neither are unknown types.
			assertThat(FACTORY.isSupportedType("java/util/Collections")).isFalse();
			assertThat(FACTORY.isSupportedType("java/util/List")).isFalse();
			assertThat(FACTORY.isSupportedType("java/lang/Object")).isFalse();
		}
	}

	@Nested
	class StaticFields {
		static List<String> registeredFieldKeys() throws ReflectiveOperationException {
			return registeredKeys("staticFieldValues");
		}

		@ParameterizedTest(name = "{0}")
		@MethodSource("registeredFieldKeys")
		void fieldYieldsFreshValueOfHostField(String key) throws ReflectiveOperationException {
			int nameStart = key.indexOf('.');
			int descStart = key.indexOf(':');
			String owner = key.substring(0, nameStart);
			String name = key.substring(nameStart + 1, descStart);
			String desc = key.substring(descStart + 1);
			Field field = Class.forName(owner.replace('/', '.')).getField(name);

			FieldInsnNode insn = new FieldInsnNode(Opcodes.GETSTATIC, owner, name, desc);
			ReValue first = FACTORY.getStaticFieldValue(insn);
			ReValue second = FACTORY.getStaticFieldValue(insn);
			assertThat(first).isInstanceOf(InstancedObjectValue.class);
			assertThat(((InstancedObjectValue<?>) first).getRealInstance()).isSameAs(field.get(null));

			// Values are holders that can be assigned to, so each access must get its own.
			assertThat(first).isNotSameAs(second);
		}

		@Test
		void unknownFieldsHaveNoValue() {
			assertThat(FACTORY.getStaticFieldValue(new FieldInsnNode(Opcodes.GETSTATIC, "java/nio/charset/StandardCharsets", "NOPE", "Ljava/nio/charset/Charset;"))).isNull();
			assertThat(FACTORY.getStaticFieldValue(new FieldInsnNode(Opcodes.GETSTATIC, "java/lang/Integer", "MAX_VALUE", "I"))).isNull();
		}
	}

	/**
	 * @param table
	 * 		Name of a registration table in the factory.
	 *
	 * @return Keys of all entries in the table.
	 */
	@Nonnull
	@SuppressWarnings("unchecked")
	static List<String> registeredKeys(@Nonnull String table) throws ReflectiveOperationException {
		// The tables are private, but reading them is the only way to be sure every entry is covered.
		Field field = InstanceFactory.class.getDeclaredField(table);
		field.setAccessible(true);
		return new ArrayList<>(new TreeSet<>(((Map<String, ?>) field.get(FACTORY)).keySet()));
	}

	/**
	 * @param table
	 * 		Name of a registration table in the factory.
	 * @param key
	 * 		Entry key.
	 * @param <T>
	 * 		Entry type.
	 *
	 * @return Entry from the table.
	 */
	@Nonnull
	@SuppressWarnings("unchecked")
	static <T> T registeredEntry(@Nonnull String table, @Nonnull String key) throws ReflectiveOperationException {
		Field field = InstanceFactory.class.getDeclaredField(table);
		field.setAccessible(true);
		return (T) ((Map<String, ?>) field.get(FACTORY)).get(key);
	}

	/**
	 * @param key
	 * 		Registration key.
	 *
	 * @return Class that owns the method.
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
		for (Method method : ownerOf(key).getMethods())
			if (method.getName().equals(name) && Type.getMethodDescriptor(method).equals(desc))
				return method;
		throw new NoSuchMethodException(key);
	}

	/**
	 * @return Samples for the array and object parameters of {@code System.arraycopy}.
	 */
	@Nonnull
	static Map<Integer, List<Supplier<Object>>> arraycopyOverrides() {
		List<Supplier<Object>> arrays = List.of(() -> new int[]{1, 2, 3, 4, 5, 6}, () -> new int[]{9, 8, 7, 6, 5, 4, 3, 2},
				() -> new char[]{'a', 'b', 'c', 'd', 'e', 'f'}, () -> new Object[]{"a", "b", "c", "d", "e", "f"},
				() -> new String[]{"a", "b", "c", "d", "e", "f"});
		return Map.of(0, arrays, 2, arrays);
	}

	/**
	 * @param parameters
	 * 		Parameter types.
	 * @param seed
	 * 		Seed for picking arguments.
	 *
	 * @return Lists of argument suppliers, or {@code null} when some parameter type has no samples.
	 */
	@Nullable
	static List<List<Supplier<Object>>> tuples(@Nonnull Class<?>[] parameters, long seed) {
		return tuples(parameters, seed, Map.of());
	}

	/**
	 * @param parameters
	 * 		Parameter types.
	 * @param seed
	 * 		Seed for picking arguments.
	 * @param overrides
	 * 		Samples to use in place of the defaults for specific parameters, by index.
	 *
	 * @return Lists of argument suppliers, or {@code null} when some parameter type has no samples.
	 */
	@Nullable
	static List<List<Supplier<Object>>> tuples(@Nonnull Class<?>[] parameters, long seed,
	                                           @Nonnull Map<Integer, List<Supplier<Object>>> overrides) {
		List<List<Supplier<Object>>> pools = new ArrayList<>();
		for (int i = 0; i < parameters.length; i++) {
			List<Supplier<Object>> pool = overrides.getOrDefault(i, SAMPLES.get(parameters[i]));
			if (pool == null)
				return null;
			pools.add(pool);
		}

		// Always try the first samples, then a reproducible random walk over the rest.
		List<List<Supplier<Object>>> tuples = new ArrayList<>();
		Random random = new Random(seed);
		int count = parameters.length == 0 ? 1 : TUPLES;
		for (int t = 0; t < count; t++) {
			List<Supplier<Object>> tuple = new ArrayList<>();
			for (List<Supplier<Object>> pool : pools)
				tuple.add(pool.get(t == 0 ? 0 : random.nextInt(pool.size())));
			tuples.add(tuple);
		}
		// Methods like 'Map.of(...)' reject repeated keys, which random picks are unlikely to avoid.
		if (parameters.length > 1 && Arrays.stream(parameters).allMatch(p -> p == Object.class)) {
			List<Supplier<Object>> distinct = new ArrayList<>();
			for (int i = 0; i < parameters.length; i++) {
				String text = "k" + i;
				distinct.add(() -> text);
			}
			tuples.add(distinct);
		}
		return tuples;
	}

	/**
	 * @param owner
	 * 		Type that declares the method.
	 *
	 * @return Sample receivers for the type, or {@code null} when the type has no samples.
	 */
	@Nullable
	static List<Supplier<Object>> receivers(@Nonnull Class<?> owner) {
		return RECEIVERS.get(owner.getName().replace('.', '/'));
	}

	/**
	 * Runs the real method.
	 *
	 * @param method
	 * 		Method to invoke.
	 * @param receiver
	 * 		Receiver, or {@code null} for static methods.
	 * @param arguments
	 * 		Arguments.
	 *
	 * @return Outcome of the call.
	 */
	@Nonnull
	static Outcome invokeHost(@Nonnull Method method, @Nullable Object receiver, @Nonnull Object[] arguments) throws IllegalAccessException {
		Object value = null;
		Class<?> error = null;
		try {
			value = method.invoke(receiver, arguments);
		} catch (InvocationTargetException ex) {
			error = ex.getCause().getClass();
		}
		return new Outcome(normalize(value), error, receiver == null ? null : snapshot(receiver), snapshotAll(arguments));
	}

	/**
	 * Runs a handler the way the evaluator would.
	 *
	 * @param handler
	 * 		Handler to invoke.
	 * @param method
	 * 		Host method the handler models.
	 * @param receiver
	 * 		Receiver.
	 * @param arguments
	 * 		Arguments.
	 *
	 * @return Outcome of the call.
	 */
	@Nonnull
	@SuppressWarnings({"unchecked", "rawtypes"})
	static Outcome invokeHandler(@Nonnull MethodInvokeHandler<?> handler, @Nonnull Method method,
	                             @Nonnull Object receiver, @Nonnull Object[] arguments) {
		Class<?>[] parameters = method.getParameterTypes();
		List<ReValue> values = new ArrayList<>();
		for (int i = 0; i < arguments.length; i++)
			values.add(toReValue(arguments[i], parameters[i]));

		// The arguments are on the stack so that handlers replacing values can be observed.
		ReFrame frame = new ReFrame(null, 0, values.size() + 1);
		for (ReValue value : values)
			frame.push(value);

		Object value = null;
		Class<?> error = null;
		try {
			ReValue result = ((MethodInvokeHandler) handler).invoke(frame, new InstancedObjectValue<>(receiver), receiver, values);
			value = normalize(fromReValue(result, method.getReturnType()));
		} catch (Throwable t) {
			error = t.getClass();
		}

		// Arrays are copied into the handler, so the only way their contents change is the frame being updated.
		Object[] after = new Object[arguments.length];
		for (int i = 0; i < arguments.length; i++) {
			ReValue updated = frame.getStack(i);
			after[i] = arguments[i] != null && arguments[i].getClass().isArray() && updated != null && updated != values.get(i) ?
					fromReValue(updated, arguments[i].getClass()) : arguments[i];
		}
		return new Outcome(value, error, snapshot(receiver), snapshotAll(after));
	}

	/**
	 * Runs a static handler the way the evaluator would.
	 *
	 * @param handler
	 * 		Handler to invoke.
	 * @param method
	 * 		Host method the handler models.
	 * @param arguments
	 * 		Arguments.
	 * @param hostArrays
	 * 		Flag to pass arrays as host backed values.
	 *
	 * @return Outcome of the call.
	 */
	@Nonnull
	static Outcome invokeStaticHandler(@Nonnull MethodInvokeStaticHandler handler, @Nonnull Method method,
	                                   @Nonnull Object[] arguments, boolean hostArrays) {
		Class<?>[] parameters = method.getParameterTypes();
		List<ReValue> values = new ArrayList<>();
		for (int i = 0; i < arguments.length; i++)
			values.add(toReValue(arguments[i], parameters[i], hostArrays));
		ReFrame frame = new ReFrame(null, 0, values.size() + 1);
		for (ReValue value : values)
			frame.push(value);

		// Array stores are checked against host types, standing in for a workspace inheritance graph.
		InheritanceGraph graph = Mockito.mock(InheritanceGraph.class);
		Mockito.when(graph.isAssignableFrom(ArgumentMatchers.anyString(), ArgumentMatchers.anyString())).thenAnswer(invocation -> {
			try {
				return Class.forName(invocation.<String>getArgument(0).replace('/', '.'))
						.isAssignableFrom(Class.forName(invocation.<String>getArgument(1).replace('/', '.')));
			} catch (ClassNotFoundException ex) {
				return false;
			}
		});
		ReInterpreter interpreter = new ReInterpreter(graph);
		MethodInsnNode instruction = new MethodInsnNode(Opcodes.INVOKESTATIC, Type.getInternalName(method.getDeclaringClass()),
				method.getName(), Type.getMethodDescriptor(method));

		Object value = null;
		Class<?> error = null;
		try {
			ReValue result = handler.invoke(frame, interpreter, instruction, values);
			value = normalize(fromReValue(result, method.getReturnType()));
		} catch (Throwable t) {
			error = t.getClass();
		}
		Object[] after = new Object[arguments.length];
		for (int i = 0; i < arguments.length; i++) {
			ReValue updated = frame.getStack(i);
			after[i] = arguments[i] != null && arguments[i].getClass().isArray() && updated != null && updated != values.get(i) ?
					fromReValue(updated, arguments[i].getClass()) : arguments[i];
		}
		return new Outcome(value, error, null, snapshotAll(after));
	}

	/**
	 * Runs the host constructor or static method modeled by a mapper.
	 *
	 * @param executable
	 * 		Constructor or static method to invoke.
	 * @param arguments
	 * 		Arguments.
	 *
	 * @return Outcome of the call, with the created object as the value.
	 */
	@Nonnull
	static Outcome invokeHostFactory(@Nonnull java.lang.reflect.Executable executable, @Nonnull Object[] arguments)
			throws ReflectiveOperationException {
		Object value = null;
		Class<?> error = null;
		try {
			value = executable instanceof Method method ? method.invoke(null, arguments)
					: ((java.lang.reflect.Constructor<?>) executable).newInstance(arguments);
		} catch (InvocationTargetException ex) {
			error = ex.getCause().getClass();
		}
		return new Outcome(value == null ? null : List.of(value.getClass(), snapshot(value)), error, null, snapshotAll(arguments));
	}

	/**
	 * Runs a mapper the way the evaluator would.
	 *
	 * @param mapper
	 * 		Mapper to invoke.
	 * @param executable
	 * 		Constructor or static method the mapper models.
	 * @param arguments
	 * 		Arguments.
	 *
	 * @return Outcome of the call, with the created object as the value.
	 */
	@Nonnull
	static Outcome invokeMapper(@Nonnull InstanceMapper mapper, @Nonnull java.lang.reflect.Executable executable,
	                            @Nonnull Object[] arguments) {
		Class<?>[] parameters = executable.getParameterTypes();
		List<ReValue> values = new ArrayList<>();
		for (int i = 0; i < arguments.length; i++)
			values.add(toReValue(arguments[i], parameters[i]));

		Object value = null;
		Class<?> error = null;
		try {
			Type type = executable instanceof Method method ? Type.getReturnType(method) : Type.getType(executable.getDeclaringClass());
			value = mapper.map(new InstancedObjectValue<>(type), values);
		} catch (Throwable t) {
			error = t.getClass();
		}
		return new Outcome(value == null ? null : List.of(value.getClass(), snapshot(value)), error, null, snapshotAll(arguments));
	}

	/**
	 * @param outcome
	 * 		Outcome of the host method.
	 * @param actual
	 * 		Outcome of the handler.
	 * @param nondeterministic
	 * 		Flag to skip comparing values that the host method generates randomly.
	 *
	 * @return {@code null} when the handler matches the host, otherwise a description of the difference.
	 */
	@Nullable
	static String compare(@Nonnull Outcome outcome, @Nonnull Outcome actual, boolean nondeterministic) {
		if (outcome.error != null || actual.error != null) {
			// When the host throws, the handler should throw the same thing, and vice versa.
			if (outcome.error != actual.error)
				return "host " + describe(outcome.error) + ", handler " + describe(actual.error);
			return null;
		}
		if (!nondeterministic && !Objects.deepEquals(outcome.value, actual.value))
			return "host returned " + toString(outcome.value) + ", handler returned " + toString(actual.value);
		if (!nondeterministic && !Objects.deepEquals(outcome.receiver, actual.receiver))
			return "host left receiver " + toString(outcome.receiver) + ", handler left " + toString(actual.receiver);
		if (!nondeterministic && !Objects.deepEquals(outcome.arguments, actual.arguments))
			return "host left arguments " + toString(outcome.arguments) + ", handler left " + toString(actual.arguments);
		return null;
	}

	@Nonnull
	private static String describe(@Nullable Class<?> error) {
		return error == null ? "returned" : "threw " + error.getSimpleName();
	}

	/**
	 * @param value
	 * 		Value to render.
	 *
	 * @return Readable form of the value.
	 */
	@Nonnull
	static String toString(@Nullable Object value) {
		if (value == null)
			return "null";

		if (value.getClass().isArray()) {
			StringBuilder sb = new StringBuilder("[");
			for (int i = 0; i < Array.getLength(value); i++)
				sb.append(i == 0 ? "" : ", ").append(toString(Array.get(value, i)));
			return sb.append(']').toString();
		}

		if (value instanceof List<?> list) {
			StringBuilder sb = new StringBuilder("(");
			for (int i = 0; i < list.size(); i++)
				sb.append(i == 0 ? "" : ", ").append(toString(list.get(i)));
			return sb.append(')').toString();
		}

		String text = value.toString();
		return (text.length() > 120 ? text.substring(0, 120) + "..." : text) + " (" + value.getClass().getSimpleName() + ")";
	}

	/**
	 * @param value
	 * 		Host value or argument of a host method.
	 * @param type
	 * 		Declared type of the parameter.
	 *
	 * @return Evaluator value for it.
	 */
	@Nonnull
	static ReValue toReValue(@Nullable Object value, @Nonnull Class<?> type) {
		return toReValue(value, type, false);
	}

	/**
	 * @param value
	 * 		Host value or argument of a host method.
	 * @param type
	 * 		Declared type of the parameter.
	 * @param hostArrays
	 * 		Flag to wrap arrays as host backed values, as they are when produced by a handler,
	 * 		instead of as modeled arrays.
	 *
	 * @return Evaluator value for it.
	 */
	@Nonnull
	static ReValue toReValue(@Nullable Object value, @Nonnull Class<?> type, boolean hostArrays) {
		if (value == null)
			return ObjectValue.VAL_OBJECT_NULL;
		if (hostArrays && value.getClass().isArray())
			return new InstancedObjectValue<>(value);
		if (value instanceof CharSequence cs && !(value instanceof String))
			return new InstancedObjectValue<>(cs);
		if (value.getClass().isArray()
				&& !value.getClass().getComponentType().isPrimitive()
				&& value.getClass().getComponentType() != String.class
				&& value.getClass().getComponentType() != Object.class)
			return new InstancedObjectValue<>(value);
		if (value instanceof Number
				|| value instanceof Boolean
				|| value instanceof Character
				|| value instanceof String
				|| value.getClass().isArray()
				|| value instanceof Charset)
			return Values.toValue(value, type);
		return new InstancedObjectValue<>(value);
	}

	/**
	 * @param value
	 * 		Result of a handler, or {@code null} for no result.
	 * @param type
	 * 		Return type of the method.
	 *
	 * @return Host object the result represents.
	 */
	@Nullable
	static Object fromReValue(@Nullable ReValue value, @Nonnull Class<?> type) {
		if (value == null || type == void.class)
			return null;
		if (value instanceof InstancedObjectValue<?> instanced && instanced.getRealInstance() != null)
			return instanced.getRealInstance();
		return Values.asTypedObject(value, type);
	}

	/**
	 * @param value
	 * 		Value to convert.
	 *
	 * @return Form of the value that can be compared between two independent instances.
	 */
	@Nullable
	static Object normalize(@Nullable Object value) {
		return switch (value) {
			case null -> null;
			case byte[] a -> Arrays.toString(a);
			case char[] a -> new String(a);
			case short[] a -> Arrays.toString(a);
			case int[] a -> Arrays.toString(a);
			case long[] a -> Arrays.toString(a);
			case float[] a -> Arrays.toString(a);
			case double[] a -> Arrays.toString(a);
			case boolean[] a -> Arrays.toString(a);
			case Object[] a -> Arrays.stream(a).map(InstanceFactoryTest::normalize).toList();
			case CharBuffer buffer -> List.of("CharBuffer", buffer.position(), buffer.limit(), buffer.capacity(), buffer.toString());
			case CharSequence cs -> cs.toString();
			case Map<?, ?> map -> {
				Map<Object, Object> copy = new LinkedHashMap<>();
				map.forEach((k, v) -> copy.put(normalize(k), normalize(v)));
				yield List.of("map", copy);
			}
			case Map.Entry<?, ?> entry -> List.of("entry", String.valueOf(normalize(entry.getKey())), String.valueOf(normalize(entry.getValue())));
			case Collection<?> collection -> collection.stream().map(InstanceFactoryTest::normalize).toList().stream().map(String::valueOf).toList();
			case Iterator<?> iterator -> {
				List<Object> remaining = new ArrayList<>();
				iterator.forEachRemaining(e -> remaining.add(String.valueOf(normalize(e))));
				yield remaining;
			}
			case ByteBuffer buffer -> {
				ByteBuffer copy = buffer.duplicate();
				copy.clear();
				byte[] contents = new byte[copy.remaining()];
				copy.get(contents);
				yield List.of("ByteBuffer", buffer.position(), buffer.limit(), buffer.capacity(), buffer.order().toString(),
						buffer.isReadOnly(), Arrays.toString(contents));
			}
			case Buffer buffer -> buffer.toString();
			case Key key -> List.of("key", String.valueOf(key.getAlgorithm()), String.valueOf(key.getFormat()), Arrays.toString(key.getEncoded()));
			default -> value instanceof Number || value instanceof Boolean || value instanceof Character
					|| value instanceof ByteOrder || value instanceof StackTraceElement ? value : "<" + value.getClass().getName() + ">";
		};
	}

	/**
	 * @param value
	 * 		Object to capture the observable state of, which may consume it.
	 *
	 * @return Form of the state that can be compared between two independent instances.
	 */
	@Nullable
	static Object snapshot(@Nullable Object value) {
		try {
			return switch (value) {
				case InputStream in -> in instanceof CipherInputStream ? "<cipher-in>" : List.of("in", Arrays.toString(in.readAllBytes()));
				case ByteArrayOutputStream out -> List.of("out", Arrays.toString(out.toByteArray()));
				case Random random -> value instanceof SecureRandom ? "<secure>" : random.nextLong();
				case MessageDigest digest -> Arrays.toString(((MessageDigest) digest.clone()).digest());
				case Mac mac -> Arrays.toString(((Mac) mac.clone()).doFinal());
				case Inflater inflater ->
						List.of(inflater.getRemaining(), inflater.getTotalIn(), inflater.getTotalOut(),
								inflater.finished(), inflater.needsInput(), inflater.needsDictionary());
				case Cipher cipher -> "<cipher>";
				case KeyGenerator generator -> "<keygen>";
				case CipherOutputStream out -> "<cipher-out>";
				case SecretKeyFactory factory -> "<factory>";
				case null -> null;
				default -> normalize(value);
			};
		} catch (IOException | CloneNotSupportedException | RuntimeException ex) {
			return "<" + ex.getClass().getSimpleName() + ">";
		}
	}

	@Nonnull
	private static List<Object> snapshotAll(@Nonnull Object[] values) {
		List<Object> snapshots = new ArrayList<>();
		for (Object value : values)
			snapshots.add(value instanceof InputStream || value instanceof ByteArrayOutputStream ? snapshot(value) : normalize(value));
		return snapshots;
	}

	private static void registerReceivers() {
		List<String> strings = List.of("", "hello", "Hello, World", "  padded  ", "a,b,c,a", "ünï✓");
		List<Supplier<Object>> stringReceivers = strings.stream().<Supplier<Object>>map(s -> () -> s).toList();
		RECEIVERS.put("java/lang/String", stringReceivers);

		List<Supplier<Object>> builders = new ArrayList<>(stringReceivers);
		builders.add(() -> new StringBuilder("hello"));
		builders.add(() -> new StringBuffer("Hello, World"));
		RECEIVERS.put("java/lang/CharSequence", builders);

		RECEIVERS.put("java/lang/StringBuilder", List.of(() -> new StringBuilder(), () -> new StringBuilder("hello"), () -> new StringBuilder("Hello, World")));
		RECEIVERS.put("java/lang/StringBuffer", List.of(() -> new StringBuffer(), () -> new StringBuffer("hello"), () -> new StringBuffer("Hello, World")));
		RECEIVERS.put("java/lang/Boolean", List.of(() -> true, () -> false));
		RECEIVERS.put("java/lang/Byte", List.of(() -> (byte) 0, () -> (byte) 5, () -> (byte) -1, () -> Byte.MAX_VALUE));
		RECEIVERS.put("java/lang/Character", List.of(() -> 'a', () -> 'Z', () -> '0', () -> ' ', () -> 'é'));
		RECEIVERS.put("java/lang/Short", List.of(() -> (short) 0, () -> (short) 5, () -> (short) -1, () -> Short.MAX_VALUE));
		RECEIVERS.put("java/lang/Integer", List.of(() -> 0, () -> 5, () -> -1, () -> Integer.MAX_VALUE, () -> Integer.MIN_VALUE));
		RECEIVERS.put("java/lang/Long", List.of(() -> 0L, () -> 5L, () -> -1L, () -> Long.MAX_VALUE));
		RECEIVERS.put("java/lang/Float", List.of(() -> 0f, () -> 1.5f, () -> -1.5f, () -> Float.NaN, () -> Float.POSITIVE_INFINITY));
		RECEIVERS.put("java/lang/Double", List.of(() -> 0d, () -> 1.5d, () -> -1.5d, () -> Double.NaN, () -> Double.POSITIVE_INFINITY));
		RECEIVERS.put("java/lang/StackTraceElement", List.of(() -> new StackTraceElement("a.B", "m", "B.java", 10),
				() -> new StackTraceElement("a.C", "n", null, -2)));

		// Collections.
		List<Supplier<Object>> lists = List.of(() -> new ArrayList<>(), () -> new ArrayList<>(List.of("a", "b", "c")),
				() -> new ArrayList<>(Arrays.asList("c", "a", null, "a", "b")));
		RECEIVERS.put("java/util/ArrayList", lists);
		RECEIVERS.put("java/util/List", List.of(() -> new ArrayList<>(List.of("a", "b", "c")), () -> new LinkedList<>(List.of("c", "a", "b", "a")),
				() -> new ArrayList<>()));
		RECEIVERS.put("java/util/LinkedList", List.of(() -> new LinkedList<>(), () -> new LinkedList<>(List.of("a", "b", "c")),
				() -> new LinkedList<>(List.of("c", "a", "b", "a"))));
		RECEIVERS.put("java/util/Collection", List.of(() -> new ArrayList<>(List.of("a", "b", "c")), () -> new LinkedHashSet<>(List.of("c", "a", "b")),
				() -> new ArrayList<>()));
		List<Supplier<Object>> sets = List.of(() -> new LinkedHashSet<>(), () -> new LinkedHashSet<>(List.of("a", "b", "c")),
				() -> new LinkedHashSet<>(List.of("c", "a", "z")));
		RECEIVERS.put("java/util/Set", sets);
		RECEIVERS.put("java/util/HashSet", List.of(() -> new HashSet<>(), () -> new HashSet<>(List.of("a", "b", "c"))));
		RECEIVERS.put("java/util/LinkedHashSet", sets);
		List<Supplier<Object>> sorted = List.of(() -> new TreeSet<>(), () -> new TreeSet<>(List.of("a", "b", "c")),
				() -> new TreeSet<>(List.of("c", "a", "z")));
		RECEIVERS.put("java/util/TreeSet", sorted);
		RECEIVERS.put("java/util/SortedSet", sorted);
		RECEIVERS.put("java/util/NavigableSet", sorted);
		List<Supplier<Object>> maps = List.of(() -> new LinkedHashMap<>(), () -> map(new LinkedHashMap<>()), () -> map(new LinkedHashMap<>(), "z", 9));
		RECEIVERS.put("java/util/Map", maps);
		RECEIVERS.put("java/util/LinkedHashMap", maps);
		RECEIVERS.put("java/util/HashMap", List.of(() -> new HashMap<>(), () -> map(new HashMap<>())));
		List<Supplier<Object>> sortedMaps = List.of(() -> new TreeMap<>(), () -> map(new TreeMap<>()), () -> map(new TreeMap<>(), "z", 9));
		RECEIVERS.put("java/util/TreeMap", sortedMaps);
		RECEIVERS.put("java/util/SortedMap", sortedMaps);
		RECEIVERS.put("java/util/NavigableMap", sortedMaps);
		RECEIVERS.put("java/util/Map$Entry", List.of(() -> new AbstractMap.SimpleEntry<>("k", 1), () -> new AbstractMap.SimpleEntry<>("a", null)));
		RECEIVERS.put("java/util/Iterator", List.of(() -> new ArrayList<>(List.of("a", "b", "c")).iterator(), () -> new ArrayList<>().iterator(),
				() -> map(new LinkedHashMap<>()).keySet().iterator(), () -> {
					Iterator<String> iterator = new ArrayList<>(List.of("a", "b", "c")).iterator();
					iterator.next();
					return iterator;
				}));

		// Streams.
		List<Supplier<Object>> inputs = List.of(() -> new ByteArrayInputStream(RAMP.clone()), () -> new ByteArrayInputStream(new byte[0]),
				() -> new ByteArrayInputStream(PAYLOAD.clone()));
		RECEIVERS.put("java/io/ByteArrayInputStream", inputs);
		RECEIVERS.put("java/io/InputStream", inputs);
		List<Supplier<Object>> filtered = List.of(() -> new BufferedInputStream(new ByteArrayInputStream(RAMP.clone())),
				() -> new DataInputStream(new ByteArrayInputStream(PAYLOAD.clone())));
		RECEIVERS.put("java/io/FilterInputStream", filtered);
		RECEIVERS.put("java/io/BufferedInputStream", List.of(() -> new BufferedInputStream(new ByteArrayInputStream(RAMP.clone())),
				() -> new BufferedInputStream(new ByteArrayInputStream(PAYLOAD.clone()), 4), InstanceFactoryTest::markedInput));
		List<Supplier<Object>> dataInputs = List.of(() -> new DataInputStream(new ByteArrayInputStream(PAYLOAD.clone())),
				() -> new DataInputStream(new ByteArrayInputStream(UTF_PAYLOAD.clone())),
				() -> new DataInputStream(new ByteArrayInputStream(RAMP.clone())), () -> new DataInputStream(new ByteArrayInputStream(new byte[0])));
		RECEIVERS.put("java/io/DataInputStream", dataInputs);
		RECEIVERS.put("java/io/DataInput", dataInputs);
		RECEIVERS.put("java/io/ByteArrayOutputStream", List.of(() -> new ByteArrayOutputStream(), () -> {
			ByteArrayOutputStream out = new ByteArrayOutputStream();
			out.writeBytes(new byte[]{1, 2, 3});
			return out;
		}));
		RECEIVERS.put("java/io/OutputStream", RECEIVERS.get("java/io/ByteArrayOutputStream"));
		RECEIVERS.put("javax/crypto/CipherInputStream", List.of(() -> new CipherInputStream(new ByteArrayInputStream(RAMP.clone()), cipher(Cipher.DECRYPT_MODE)),
				() -> new CipherInputStream(new ByteArrayInputStream(encrypted()), cipher(Cipher.DECRYPT_MODE))));
		RECEIVERS.put("javax/crypto/CipherOutputStream", List.of(() -> new CipherOutputStream(new ByteArrayOutputStream(), cipher(Cipher.ENCRYPT_MODE))));

		// Buffers.
		List<Supplier<Object>> byteBuffers = List.of(() -> ByteBuffer.wrap(RAMP.clone()), () -> ByteBuffer.wrap(RAMP.clone()).order(ByteOrder.LITTLE_ENDIAN),
				() -> ByteBuffer.allocate(16), () -> {
					ByteBuffer buffer = ByteBuffer.wrap(RAMP.clone());
					buffer.position(3).mark().position(10);
					return buffer;
				}, () -> {
					ByteBuffer buffer = ByteBuffer.wrap(RAMP.clone());
					buffer.position(5).limit(40);
					return buffer;
				});
		RECEIVERS.put("java/nio/ByteBuffer", byteBuffers);
		RECEIVERS.put("java/nio/Buffer", byteBuffers);
		RECEIVERS.put("java/nio/CharBuffer", List.of(() -> CharBuffer.wrap("hello world")));
		RECEIVERS.put("java/nio/ByteOrder", List.of(() -> ByteOrder.BIG_ENDIAN, () -> ByteOrder.LITTLE_ENDIAN));

		// Crypto and encoding.
		RECEIVERS.put("java/util/Base64$Encoder", List.of(() -> java.util.Base64.getEncoder(), () -> java.util.Base64.getUrlEncoder(),
				() -> java.util.Base64.getMimeEncoder(), () -> java.util.Base64.getEncoder().withoutPadding()));
		RECEIVERS.put("java/util/Base64$Decoder", List.of(() -> java.util.Base64.getDecoder(), () -> java.util.Base64.getUrlDecoder(),
				() -> java.util.Base64.getMimeDecoder()));
		RECEIVERS.put("java/security/MessageDigest", List.of(() -> digest("SHA-256"), () -> digest("MD5")));
		RECEIVERS.put("java/util/Random", List.of(() -> new Random(42), () -> new Random(7)));
		RECEIVERS.put("java/security/SecureRandom", List.of(() -> new SecureRandom()));
		RECEIVERS.put("java/util/zip/Inflater", List.of(() -> new Inflater(), () -> {
			Inflater inflater = new Inflater();
			inflater.setInput(deflated());
			return inflater;
		}));
		RECEIVERS.put("javax/crypto/Cipher", List.of(() -> cipher(Cipher.ENCRYPT_MODE), () -> cipher(Cipher.DECRYPT_MODE), () -> {
			try {
				return Cipher.getInstance("AES/CBC/PKCS5Padding");
			} catch (Exception ex) {
				throw new IllegalStateException(ex);
			}
		}));
		RECEIVERS.put("javax/crypto/Mac", List.of(() -> mac(true), () -> mac(false)));
		RECEIVERS.put("javax/crypto/KeyGenerator", List.of(() -> {
			try {
				return KeyGenerator.getInstance("AES");
			} catch (Exception ex) {
				throw new IllegalStateException(ex);
			}
		}));
		RECEIVERS.put("javax/crypto/SecretKey", List.of(() -> new SecretKeySpec(KEY_BYTES.clone(), "AES")));
		RECEIVERS.put("java/security/Key", RECEIVERS.get("javax/crypto/SecretKey"));
		RECEIVERS.put("javax/crypto/SecretKeyFactory", List.of(() -> {
			try {
				return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA1");
			} catch (Exception ex) {
				throw new IllegalStateException(ex);
			}
		}));
	}

	private static void registerSamples() {
		SAMPLES.put(boolean.class, of(false, true));
		SAMPLES.put(byte.class, of((byte) 0, (byte) 1, (byte) -1, (byte) 127, (byte) -128, (byte) 65));
		SAMPLES.put(char.class, of('a', 'Z', '0', ' ', '\0', 'é', '\uFFFF', '_', ','));
		SAMPLES.put(short.class, of((short) 0, (short) 1, (short) -1, (short) 300, Short.MAX_VALUE, Short.MIN_VALUE));
		SAMPLES.put(int.class, of(0, 1, 2, 3, 4, 5, 7, 8, 10, 16, 31, 32, 100, 128, 256, -1, -5, 1 << 16, 65));
		SAMPLES.put(long.class, of(0L, 1L, 2L, 5L, -1L, 100L, 1L << 20));
		SAMPLES.put(float.class, of(0f, 1.5f, -1.5f, Float.NaN, Float.POSITIVE_INFINITY, 2.5f));
		SAMPLES.put(double.class, of(0d, 1.5d, -1.5d, Double.NaN, Double.POSITIVE_INFINITY, 2.5d));
		SAMPLES.put(Boolean.class, of(true, false));
		SAMPLES.put(Byte.class, of((byte) 0, (byte) 5, (byte) -1));
		SAMPLES.put(Character.class, of('a', 'Z', '0'));
		SAMPLES.put(Short.class, of((short) 0, (short) 5, (short) -1));
		SAMPLES.put(Integer.class, of(0, 5, -1, Integer.MAX_VALUE));
		SAMPLES.put(Long.class, of(0L, 5L, -1L));
		SAMPLES.put(Float.class, of(0f, 1.5f, Float.NaN));
		SAMPLES.put(Double.class, of(0d, 1.5d, Double.NaN));
		SAMPLES.put(String.class, STRINGS.stream().<Supplier<Object>>map(s -> () -> s).toList());

		List<Supplier<Object>> sequences = new ArrayList<>(SAMPLES.get(String.class));
		sequences.add(() -> new StringBuilder("hello"));
		sequences.add(() -> new StringBuffer("abc"));
		SAMPLES.put(CharSequence.class, sequences);
		SAMPLES.put(StringBuilder.class, List.of(() -> new StringBuilder("hello"), () -> new StringBuilder()));
		SAMPLES.put(StringBuffer.class, List.of(() -> new StringBuffer("abc"), () -> new StringBuffer()));
		SAMPLES.put(Object.class, of("a", "z", "b", 5, 1, 2L, 2.5d, 'c', true, null));
		SAMPLES.put(byte[].class, List.of(() -> new byte[0], () -> RAMP.clone(), () -> new byte[]{1, 2, 3}, () -> new byte[16],
				() -> "hello".getBytes(StandardCharsets.UTF_8), () -> PAYLOAD.clone()));
		SAMPLES.put(char[].class, List.of(() -> new char[0], () -> "hello world".toCharArray(), () -> new char[8]));
		SAMPLES.put(Object[].class, List.of(() -> new Object[0], () -> new Object[]{"a", "b"}, () -> new Object[6], () -> new String[4]));
		SAMPLES.put(Collection.class, List.of(() -> new ArrayList<>(), () -> new ArrayList<>(List.of("a", "b")), () -> new LinkedHashSet<>(List.of("c", "a")),
				() -> new ArrayList<>(List.of("a", "z", "a"))));
		SAMPLES.put(List.class, List.of(() -> new ArrayList<>(List.of("a", "b")), () -> new LinkedList<>(List.of("c", "a")), () -> new ArrayList<>()));
		SAMPLES.put(Set.class, List.of(() -> new LinkedHashSet<>(List.of("a", "b")), () -> new LinkedHashSet<>()));
		SAMPLES.put(java.util.SortedSet.class, List.of(() -> new TreeSet<>(List.of("a", "b")), () -> new TreeSet<>()));
		SAMPLES.put(java.util.NavigableSet.class, SAMPLES.get(java.util.SortedSet.class));
		SAMPLES.put(java.util.SortedMap.class, List.of(() -> map(new TreeMap<>()), () -> new TreeMap<>()));
		SAMPLES.put(java.util.NavigableMap.class, SAMPLES.get(java.util.SortedMap.class));
		SAMPLES.put(Map.Entry[].class, List.of(() -> new Map.Entry[]{Map.entry("a", 1), Map.entry("b", 2)}, () -> new Map.Entry[0]));
		SAMPLES.put(int[].class, List.of(() -> new int[0], () -> new int[]{104, 105, 0x1F600}, () -> new int[]{65, 66, 67, 68}));
		SAMPLES.put(boolean[].class, List.of(() -> new boolean[0], () -> new boolean[]{true, false, true, false}, () -> new boolean[5]));
		SAMPLES.put(short[].class, List.of(() -> new short[0], () -> new short[]{5, 3, -1, 9, 2}, () -> new short[4]));
		SAMPLES.put(long[].class, List.of(() -> new long[0], () -> new long[]{5, 3, -1, 9, 2}, () -> new long[4]));
		SAMPLES.put(float[].class, List.of(() -> new float[0], () -> new float[]{5, 3, -1.5f, Float.NaN, 2}, () -> new float[4]));
		SAMPLES.put(double[].class, List.of(() -> new double[0], () -> new double[]{5, 3, -1.5, Double.NaN, 2}, () -> new double[4]));
		SAMPLES.put(Comparable[].class, List.of(() -> new Comparable[0], () -> new String[]{"b", "a", "c", "a"}, () -> new Integer[]{3, 1, 2, 5, 4},
				() -> new Comparable[]{"b", null, "a"}, () -> new Comparable[]{"b", 1}));
		SAMPLES.put(java.util.Comparator.class, List.of(() -> null));
		SAMPLES.put(Supplier.class, List.of(() -> (Supplier<Object>) () -> "fallback"));
		SAMPLES.put(java.io.DataInput.class, List.of(() -> new DataInputStream(new ByteArrayInputStream(UTF_PAYLOAD.clone())),
				() -> new DataInputStream(new ByteArrayInputStream(new byte[0]))));
		SAMPLES.put(Cipher.class, List.of(() -> cipher(Cipher.ENCRYPT_MODE)));
		SAMPLES.put(Map.class, List.of(() -> new LinkedHashMap<>(), () -> map(new LinkedHashMap<>()), () -> map(new LinkedHashMap<>(), "q", 7)));
		SAMPLES.put(ByteBuffer.class, List.of(() -> ByteBuffer.wrap(new byte[]{9, 8, 7, 6}), () -> ByteBuffer.allocate(0)));
		SAMPLES.put(ByteOrder.class, of(ByteOrder.BIG_ENDIAN, ByteOrder.LITTLE_ENDIAN));
		SAMPLES.put(java.nio.charset.Charset.class, of(StandardCharsets.UTF_8, StandardCharsets.ISO_8859_1, StandardCharsets.UTF_16));
		SAMPLES.put(InputStream.class, List.of(() -> new ByteArrayInputStream(RAMP.clone()), () -> new ByteArrayInputStream(new byte[0])));
		SAMPLES.put(java.io.OutputStream.class, List.of(() -> new ByteArrayOutputStream()));
		SAMPLES.put(Key.class, List.of(() -> new SecretKeySpec(KEY_BYTES.clone(), "AES")));
		SAMPLES.put(java.security.spec.AlgorithmParameterSpec.class, List.of(() -> new IvParameterSpec(KEY_BYTES.clone())));
		SAMPLES.put(java.security.spec.KeySpec.class, List.of(() -> new PBEKeySpec("password".toCharArray(), KEY_BYTES.clone(), 10, 128)));
		SAMPLES.put(SecureRandom.class, List.of(() -> new SecureRandom()));
	}

	@SafeVarargs
	private static <T> List<Supplier<Object>> of(T... values) {
		List<Supplier<Object>> suppliers = new ArrayList<>();
		for (T value : values)
			suppliers.add(() -> value);
		return suppliers;
	}

	@Nonnull
	private static Map<String, Integer> map(@Nonnull Map<String, Integer> map, Object... extra) {
		map.put("a", 1);
		map.put("b", 2);
		map.put("c", 3);
		for (int i = 0; i < extra.length; i += 2)
			map.put((String) extra[i], (Integer) extra[i + 1]);
		return map;
	}

	@Nonnull
	private static byte[] ramp() {
		byte[] ramp = new byte[64];
		for (int i = 0; i < ramp.length; i++)
			ramp[i] = (byte) (i * 7 + 3);
		return ramp;
	}

	@Nonnull
	private static byte[] payload() {
		try {
			ByteArrayOutputStream bytes = new ByteArrayOutputStream();
			DataOutputStream out = new DataOutputStream(bytes);
			out.writeInt(0x01020304);
			out.writeUTF("hi");
			out.writeLong(0x1122334455667788L);
			out.writeDouble(2.5);
			out.writeShort(-2);
			out.writeBoolean(true);
			out.writeByte(200);
			out.writeChar('x');
			out.writeFloat(1.5f);
			out.write("line one\nline two\n".getBytes(StandardCharsets.UTF_8));
			return bytes.toByteArray();
		} catch (IOException ex) {
			throw new IllegalStateException(ex);
		}
	}

	@Nonnull
	private static BufferedInputStream markedInput() {
		try {
			BufferedInputStream in = new BufferedInputStream(new ByteArrayInputStream(RAMP.clone()));
			in.mark(100);
			in.readNBytes(3);
			return in;
		} catch (IOException ex) {
			throw new IllegalStateException(ex);
		}
	}

	@Nonnull
	private static byte[] utfPayload() {
		try {
			ByteArrayOutputStream bytes = new ByteArrayOutputStream();
			DataOutputStream out = new DataOutputStream(bytes);
			out.writeUTF("hi");
			out.writeUTF("héllo ✓");
			out.writeInt(0x01020304);
			return bytes.toByteArray();
		} catch (IOException ex) {
			throw new IllegalStateException(ex);
		}
	}

	@Nonnull
	private static byte[] encrypted() {
		try {
			return cipher(Cipher.ENCRYPT_MODE).doFinal(PAYLOAD);
		} catch (Exception ex) {
			throw new IllegalStateException(ex);
		}
	}

	@Nonnull
	private static byte[] deflated() {
		java.util.zip.Deflater deflater = new java.util.zip.Deflater();
		deflater.setInput(PAYLOAD);
		deflater.finish();
		byte[] buffer = new byte[256];
		int length = deflater.deflate(buffer);
		deflater.end();
		return Arrays.copyOf(buffer, length);
	}

	@Nonnull
	private static MessageDigest digest(@Nonnull String algorithm) {
		try {
			MessageDigest digest = MessageDigest.getInstance(algorithm);
			digest.update((byte) 1);
			return digest;
		} catch (Exception ex) {
			throw new IllegalStateException(ex);
		}
	}

	@Nonnull
	private static Cipher cipher(int mode) {
		try {
			Cipher cipher = Cipher.getInstance("AES/CBC/PKCS5Padding");
			cipher.init(mode, new SecretKeySpec(KEY_BYTES.clone(), "AES"), new IvParameterSpec(KEY_BYTES.clone()));
			return cipher;
		} catch (Exception ex) {
			throw new IllegalStateException(ex);
		}
	}

	@Nonnull
	private static Mac mac(boolean initialized) {
		try {
			Mac mac = Mac.getInstance("HmacSHA256");
			if (initialized)
				mac.init(new SecretKeySpec(KEY_BYTES.clone(), "HmacSHA256"));
			return mac;
		} catch (Exception ex) {
			throw new IllegalStateException(ex);
		}
	}

	/**
	 * @param owner
	 * 		Class to find a constructor in.
	 * @param descriptor
	 * 		Constructor descriptor.
	 *
	 * @return The constructor with the descriptor.
	 */
	@Nonnull
	static Constructor<?> resolveConstructor(@Nonnull Class<?> owner, @Nonnull String descriptor) throws ReflectiveOperationException {
		for (Constructor<?> candidate : owner.getConstructors())
			if (Type.getConstructorDescriptor(candidate).equals(descriptor))
				return candidate;
		throw new NoSuchMethodException(owner + descriptor);
	}

	/**
	 * Result of invoking a method, or the exception it threw.
	 *
	 * @param value
	 * 		Normalized return value.
	 * @param error
	 * 		Type of the exception thrown, if any.
	 * @param receiver
	 * 		Normalized state of the receiver after the call.
	 * @param arguments
	 * 		Normalized state of the arguments after the call.
	 */
	record Outcome(@Nullable Object value,
	               @Nullable Class<?> error,
	               @Nullable Object receiver,
	               @Nullable List<Object> arguments) {
		@Nonnull
		@Override
		public String toString() {
			return "[value=" + InstanceFactoryTest.toString(value) + (error == null ? "" : ", threw=" + error.getSimpleName())
					+ ", receiver=" + InstanceFactoryTest.toString(receiver) + ", args=" + InstanceFactoryTest.toString(arguments) + "]";
		}
	}
}
