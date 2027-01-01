package software.coley.recaf.util.analysis;

import jakarta.annotation.Nonnull;
import jakarta.annotation.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.objectweb.asm.Type;
import software.coley.recaf.util.Types;
import software.coley.recaf.util.analysis.eval.InstancedObjectValue;
import software.coley.recaf.util.analysis.value.ArrayValue;
import software.coley.recaf.util.analysis.value.DoubleValue;
import software.coley.recaf.util.analysis.value.FloatValue;
import software.coley.recaf.util.analysis.value.IntValue;
import software.coley.recaf.util.analysis.value.LongValue;
import software.coley.recaf.util.analysis.value.ObjectValue;
import software.coley.recaf.util.analysis.value.ReValue;
import software.coley.recaf.util.analysis.value.StringValue;
import software.coley.recaf.util.analysis.value.Values;

import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.function.Function;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Tests for {@link ReValue} and {@link Values}.
 */
class ReValueTest {
	@Test
	void integralValuesRoundTrip() {
		for (byte b : new byte[]{0, 1, -1, Byte.MAX_VALUE, Byte.MIN_VALUE})
			assertThat(Values.asByte(Values.toByteValue(b))).isEqualTo(b);
		for (short s : new short[]{0, 1, -1, Short.MAX_VALUE, Short.MIN_VALUE})
			assertThat(Values.asShort(Values.toShortValue(s))).isEqualTo(s);
		for (char c : new char[]{0, 'a', '\uFFFF', '\uD83D'})
			assertThat(Values.asChar(Values.toCharValue(c))).isEqualTo(c);
		for (int i : new int[]{0, 1, -1, Integer.MAX_VALUE, Integer.MIN_VALUE})
			assertThat(Values.asInt(Values.toIntValue(i))).isEqualTo(i);
		for (long j : new long[]{0, 1, -1, Long.MAX_VALUE, Long.MIN_VALUE})
			assertThat(Values.asLong(Values.toLongValue(j))).isEqualTo(j);
		assertThat(Values.asBoolean(Values.toBooleanValue(true))).isTrue();
		assertThat(Values.asBoolean(Values.toBooleanValue(false))).isFalse();
	}

	@Test
	void narrowingUnwrapsTruncateLikeTheJvm() {
		// Sub-int types share the int representation, so unwrapping narrows the same way a cast does.
		assertThat(Values.asByte(IntValue.of(300))).isEqualTo((byte) 44);
		assertThat(Values.asShort(IntValue.of(70000))).isEqualTo((short) 4464);
		assertThat(Values.asChar(IntValue.of(-1))).isEqualTo('\uFFFF');

		// Any non-zero value is true.
		assertThat(Values.asBoolean(IntValue.of(2))).isTrue();
		assertThat(Values.asBoolean(IntValue.of(-1))).isTrue();
		assertThat(Values.asBoolean(IntValue.of(0))).isFalse();
	}

	@Test
	void floatingPointValuesRoundTrip() {
		for (float f : new float[]{0f, -0f, 1.5f, Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY, Float.MAX_VALUE, Float.MIN_VALUE})
			assertThat(Float.floatToRawIntBits(Values.asFloat(Values.toFloatValue(f)))).isEqualTo(Float.floatToRawIntBits(f));
		for (double d : new double[]{0d, -0d, 1.5d, Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY, Double.MAX_VALUE, Double.MIN_VALUE})
			assertThat(Double.doubleToRawLongBits(Values.asDouble(Values.toDoubleValue(d)))).isEqualTo(Double.doubleToRawLongBits(d));
	}

	@Test
	void unknownPrimitivesCannotBeUnwrapped() {
		// Callers are expected to either check for known values first or work with contexts
		// where unknown values are not possible. Skill issue otherwise.
		assertThatThrownBy(() -> Values.asInt(IntValue.UNKNOWN)).isInstanceOf(NoSuchElementException.class);
		assertThatThrownBy(() -> Values.asLong(LongValue.UNKNOWN)).isInstanceOf(NoSuchElementException.class);
		assertThatThrownBy(() -> Values.asFloat(FloatValue.UNKNOWN)).isInstanceOf(NoSuchElementException.class);
		assertThatThrownBy(() -> Values.asDouble(DoubleValue.UNKNOWN)).isInstanceOf(NoSuchElementException.class);
	}

	@Test
	void stringValuesRoundTrip() {
		assertThat(Values.asString(Values.toStringValue("text"))).isEqualTo("text");
		assertThat(Values.asString(Values.toStringValue(""))).isEmpty();

		// Any char sequence is converted to its string content, and null stays null.
		assertThat(Values.asString(Values.toStringValue(new StringBuilder("builder")))).isEqualTo("builder");
		StringValue nullString = Values.toStringValue(null);
		assertThat(nullString.isNull()).isTrue();
		assertThat(Values.asString(nullString)).isNull();
	}

	@Test
	void asStringRejectsValuesWithoutKnownStringContent() {
		assertThatThrownBy(() -> Values.asString(StringValue.VAL_STRING)) // unknown string value
				.isInstanceOf(IllegalArgumentException.class).hasMessageContaining("Unknown string");
		assertThatThrownBy(() -> Values.asString(Values.toObjectValue(5))) // not a string value
				.isInstanceOf(IllegalArgumentException.class).hasMessageContaining("Unsupported string unwrap");
		assertThatThrownBy(() -> Values.asString(new InstancedObjectValue<>(5))) // also not a string value
				.isInstanceOf(IllegalArgumentException.class);

		// Host backed strings are accepted.
		assertThat(Values.asString(new InstancedObjectValue<>("host"))).isEqualTo("host");
	}

	@Test
	void asStringOrNullOnlyYieldsKnownStrings() {
		assertThat(Values.asStringOrNull(Values.toStringValue("text"))).isEqualTo("text");
		assertThat(Values.asStringOrNull(StringValue.VAL_STRING)).isNull();
		assertThat(Values.asStringOrNull(Values.toStringValue(null))).isNull();

		// Known values of other kinds are not strings.
		assertThat(Values.asStringOrNull(Values.toObjectValue(5))).isNull();
		assertThat(Values.asStringOrNull(Values.toIntValue(5))).isNull();
	}

	@Test
	void objectValuesRoundTripSupportedTypes() {
		for (Object value : List.of(true, false, 'x', (byte) 1, (short) 2, 3, 4L, 5.5f, 6.5d)) {
			ObjectValue wrapped = Values.toObjectValue(value);
			assertThat(wrapped.hasKnownValue()).as("Known: %s", value).isTrue();
			assertThat(wrapped.type()).as("Type: %s", value).isEqualTo(Type.getType(value.getClass()));
			assertThat((Object) Values.asObject(wrapped)).as("Round trip: %s", value).isEqualTo(value);
			assertThat(Values.asObjectLiteral(wrapped)).isEqualTo(value);
		}

		// Char sequences become strings.
		ObjectValue sequence = Values.toObjectValue(new StringBuilder("seq"));
		assertThat(sequence).isInstanceOf(StringValue.class);
		assertThat((Object) Values.asObject(sequence)).isEqualTo("seq");

		// Null is its own value.
		assertThat(Values.toObjectValue(null)).isSameAs(ObjectValue.VAL_OBJECT_NULL);
		assertThat((Object) Values.asObject(ObjectValue.VAL_OBJECT_NULL)).isNull();
	}

	@Test
	void objectWrappingAndUnwrappingRejectUnsupportedValues() {
		assertThatThrownBy(() -> Values.toObjectValue(new Object())) // Plain host object isn't supported
				.isInstanceOf(IllegalArgumentException.class).hasMessageContaining("Unsupported Object wrap");
		assertThatThrownBy(() -> Values.asObject(ObjectValue.VAL_OBJECT)) // Can't the unknown object const value either
				.isInstanceOf(IllegalArgumentException.class).hasMessageContaining("Unsupported object unwrap");

		// However, a host-backed value can be unwrapped by just getting its backing instance.
		Object instance = new Object();
		assertThat((Object) Values.asObject(new InstancedObjectValue<>(instance)))
				.isSameAs(instance);
		assertThatThrownBy(() -> Values.asObject(new InstancedObjectValue<>(Type.getType(Object.class))))
				.isInstanceOf(IllegalArgumentException.class);
	}

	@ParameterizedTest
	@MethodSource("typedValues")
	void toValueAndAsTypedObjectAreInverses(Object value, Class<?> type) {
		// Wrapping and unwrapping should be inverses of each other, yielding the equal values.
		ReValue wrapped = Values.toValue(value, type);
		assertThat(wrapped.hasKnownValue()).isTrue();
		assertThat(Values.asTypedObject(wrapped, type)).isEqualTo(value);
	}

	@Test
	void toValueChoosesRepresentationFromDeclaredType() {
		// Primitive declared types yield primitive values, while object types yield boxed ones.
		assertThat(Values.toValue(5, int.class)).isInstanceOf(IntValue.class);
		assertThat(Values.toValue(5, Integer.class)).isNotInstanceOf(IntValue.class).isInstanceOf(ObjectValue.class);
		assertThat(Values.toValue(5, Object.class)).isNotInstanceOf(IntValue.class).isInstanceOf(ObjectValue.class);
		assertThat(Values.toValue(true, boolean.class)).isEqualTo(IntValue.of(1));
		assertThat(Values.toValue(true, Boolean.class)).isInstanceOf(ObjectValue.class);
		assertThat(Values.toValue(null, String.class)).isSameAs(ObjectValue.VAL_OBJECT_NULL);

		// Charsets are host backed since they cannot be modeled by the basic values.
		ReValue charset = Values.toValue(StandardCharsets.UTF_8, Charset.class);
		assertThat(charset).isInstanceOf(InstancedObjectValue.class);
		assertThat(((InstancedObjectValue<?>) charset).getRealInstance()).isSameAs(StandardCharsets.UTF_8);

		// Unsupported types cannot be wrapped, so there's no argument of which representation to choose.
		assertThatThrownBy(() -> Values.toValue(new Object(), Object.class)).isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void asTypedObjectRejectsUnknownAndMismatchedValues() {
		assertThatThrownBy(() -> Values.asTypedObject(IntValue.UNKNOWN, int.class))
				.isInstanceOf(IllegalArgumentException.class).hasMessageContaining("known primitive");
		assertThatThrownBy(() -> Values.asTypedObject(StringValue.VAL_STRING, String.class))
				.isInstanceOf(IllegalArgumentException.class).hasMessageContaining("known object");

		// An int cannot stand in for a long, and primitives are not objects, and vice versa.
		assertThatThrownBy(() -> Values.asTypedObject(IntValue.of(1), long.class)).isInstanceOf(IllegalStateException.class);
		assertThatThrownBy(() -> Values.asTypedObject(Values.toObjectValue(1), int.class)).isInstanceOf(IllegalStateException.class);
		assertThatThrownBy(() -> Values.asTypedObject(IntValue.of(1), Object.class)).isInstanceOf(IllegalStateException.class);

		// Null is valid for any object type, even if unknown-ness would otherwise be rejected.
		assertThat(Values.asTypedObject(ObjectValue.VAL_OBJECT_NULL, Object.class)).isNull();
		assertThat(Values.asTypedObject(StringValue.VAL_STRING_NULL, String.class)).isNull();
	}

	@ParameterizedTest
	@MethodSource("arrayKinds")
	void arraysRoundTrip(ArrayKind kind) {
		ArrayValue wrapped = kind.wrap().apply(kind.sample());
		assertThat(wrapped.hasKnownValue()).isTrue();
		assertThat(wrapped.type()).isEqualTo(kind.type());
		assertThat(wrapped.getFirstDimensionLength().getAsInt()).isEqualTo(java.lang.reflect.Array.getLength(kind.sample()));
		assertThat(kind.unwrap().apply(wrapped)).isEqualTo(kind.sample());
		assertThat(kind.unwrap().apply(kind.wrap().apply(kind.empty()))).isEqualTo(kind.empty());

		// Unwrapping should produce a new array, so callers modifying it do not affect the value.
		assertThat(kind.unwrap().apply(wrapped)).isNotSameAs(kind.sample());
		assertThat(kind.unwrap().apply(wrapped)).isNotSameAs(kind.unwrap().apply(wrapped));
	}

	@ParameterizedTest
	@MethodSource("arrayKinds")
	void nullArraysStayNull(ArrayKind kind) {
		ArrayValue wrapped = kind.wrap().apply(null);
		assertThat(wrapped.isNull()).isTrue();
		assertThat(wrapped.type()).isEqualTo(kind.type());
		assertThat(kind.unwrap().apply(wrapped)).isNull();
	}

	@ParameterizedTest
	@MethodSource("arrayKinds")
	void hostBackedArraysAreUnwrappedDirectly(ArrayKind kind) {
		assertThat(kind.unwrap().apply(new InstancedObjectValue<>(kind.sample()))).isSameAs(kind.sample());
		assertThatThrownBy(() -> kind.unwrap().apply(new InstancedObjectValue<>("not an array")))
				.isInstanceOf(IllegalArgumentException.class).hasMessageContaining("Expected host-backed");
		assertThatThrownBy(() -> kind.unwrap().apply(IntValue.of(1)))
				.isInstanceOf(IllegalArgumentException.class);
	}

	@ParameterizedTest
	@MethodSource("arrayKinds")
	void arraysWithoutKnownContentCannotBeUnwrapped(ArrayKind kind) {
		// Neither the length nor the elements are known, so there is nothing sensible to produce.
		ArrayValue unknown = ArrayValue.of(kind.type(), Nullness.NOT_NULL);
		assertThatThrownBy(() -> kind.unwrap().apply(unknown))
				.isInstanceOf(IllegalArgumentException.class).hasMessageContaining("known length");
	}

	@ParameterizedTest
	@MethodSource("arrayKinds")
	void knownArrayGettersOnlyYieldFullyKnownArraysOfTheRightType(ArrayKind kind) {
		if (kind.known() == null)
			return;

		assertThat(kind.known().apply(kind.wrap().apply(kind.sample()))).isEqualTo(kind.sample());
		assertThat(kind.known().apply(new InstancedObjectValue<>(kind.sample()))).isSameAs(kind.sample());

		// Unknown, null, wrong type of array, and non-arrays are all not known arrays of this type.
		assertThat(kind.known().apply(ArrayValue.of(kind.type(), Nullness.NOT_NULL))).isNull();
		assertThat(kind.known().apply(kind.wrap().apply(null))).isNull();
		assertThat(kind.known().apply(Values.toStringArrayValue(new String[]{"a"}))).isNull();
		assertThat(kind.known().apply(new InstancedObjectValue<>("not an array"))).isNull();
		assertThat(kind.known().apply(IntValue.of(1))).isNull();
	}

	@Test
	void knownArrayLengthAloneIsNotEnoughForKnownArrayGetters() {
		// A new array of a given length has default contents that are not yet known to be anything specific.
		ArrayValue sized = ArrayValue.of(Types.ARRAY_1D_INT, Nullness.NOT_NULL, 3);
		assertThat(Values.asKnownArrayOfType(sized, Types.ARRAY_1D_INT)).isSameAs(sized);
		assertThat(Values.asKnownArrayOfType(sized, Types.ARRAY_1D_BYTE)).isNull();
		assertThat(Values.asKnownArrayOfType(ArrayValue.VAL_INTS, Types.ARRAY_1D_INT)).isNull();
		assertThat(Values.asKnownArrayOfType(ArrayValue.VAL_INTS_NULL, Types.ARRAY_1D_INT)).isNull();
		assertThat(Values.asKnownArrayOfType(IntValue.of(1), Types.ARRAY_1D_INT)).isNull();
	}

	@Test
	void arraysWithUnknownElementsCannotBeUnwrapped() {
		// The length is known, but one element is not, so unwrapping would silently substitute a default for it.
		ArrayValue partial = ArrayValue.of(Types.ARRAY_1D_INT, Nullness.NOT_NULL, 3).setValue(1, IntValue.UNKNOWN);
		assertThat(partial.getFirstDimensionLength().getAsInt()).isEqualTo(3);
		assertThat(partial.hasKnownValue()).isFalse();
		assertThatThrownBy(() -> Values.asIntArray(partial)).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("known length");
		assertThat(Values.getKnownIntArray(partial)).isNull();
	}

	@Test
	void stringArraysKeepNullElements() {
		String[] strings = {"a", null, "", "b"};
		assertThat(Values.asStringArray(Values.toStringArrayValue(strings))).isEqualTo(strings);

		// The same applies when originating from the more general type.
		CharSequence[] sequences = {"a", null, new StringBuilder("b")};
		assertThat(Values.asStringArray(Values.toCharSequenceArrayValue(sequences))).isEqualTo(new String[]{"a", null, "b"});
	}

	@Test
	void stringArrayFromHostObjectArrayConvertsElementsToStrings() {
		String[] strings = {"a", "b"};
		assertThat(Values.asStringArray(new InstancedObjectValue<>(strings)))
				.isSameAs(strings);
		assertThat(Values.asStringArray(new InstancedObjectValue<>(new Object[]{"a", 1, null, 2.5})))
				.isEqualTo(new String[]{"a", "1", null, "2.5"});
		assertThatThrownBy(() -> Values.asStringArray(new InstancedObjectValue<>(new int[]{1})))
				.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void objectArraysRoundTripIncludingNullsAndBoxedValues() {
		Object[] objects = {"a", 1, null, 2.5d, 'c', 4L, true};
		ArrayValue wrapped = Values.toObjectArrayValue(objects);
		assertThat(wrapped.hasKnownValue()).isTrue();
		assertThat(Values.asObjectArray(wrapped)).isEqualTo(objects);
		assertThatThrownBy(() -> Values.toObjectArrayValue(new Object[]{new Object()}))
				.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void doubleNegativeZeroIsNotCollapsedIntoPositiveZero() {
		// Negative zero compares equal to zero, but behaves differently, such as '1 / -0.0' being negative infinity.
		assertThat(DoubleValue.of(-0.0).value().getAsDouble())
				.isEqualTo(-0.0);
		assertThat(Double.doubleToRawLongBits(DoubleValue.of(-0.0).value().getAsDouble()))
				.isEqualTo(Double.doubleToRawLongBits(-0.0));
		assertThat(DoubleValue.of(0.0))
				.isSameAs(DoubleValue.VAL_0);
	}

	@Test
	void floatNegativeZeroIsNotCollapsedIntoPositiveZero() {
		// Same idea, but floats.
		assertThat(Float.floatToRawIntBits((float) FloatValue.of(-0.0f).value().getAsDouble()))
				.isEqualTo(Float.floatToRawIntBits(-0.0f));
		assertThat(FloatValue.of(0.0f))
				.isSameAs(FloatValue.VAL_0);
	}

	@Test
	void boxedBooleanObjectsAreSupported() {
		// Booleans are valid boxed results and arguments of modeled methods, like 'Boolean.valueOf(true)'.
		ObjectValue wrapped = Values.toObjectValue(true);
		assertThat(wrapped.hasKnownValue()).isTrue();
		assertThat((Boolean) Values.asObject(wrapped)).isTrue();
		assertThat((Boolean) Values.asObject(Values.toObjectValue(false))).isFalse();
	}

	static Stream<Object[]> typedValues() {
		return Stream.of(
				new Object[]{true, boolean.class}, new Object[]{false, boolean.class},
				new Object[]{(byte) -3, byte.class}, new Object[]{'x', char.class},
				new Object[]{(short) 300, short.class}, new Object[]{7, int.class},
				new Object[]{Long.MAX_VALUE, long.class}, new Object[]{1.5f, float.class},
				new Object[]{2.5d, double.class}, new Object[]{"text", String.class},
				new Object[]{"text", CharSequence.class},
				new Object[]{5, Integer.class}, new Object[]{true, Boolean.class}, new Object[]{'x', Character.class},
				new Object[]{2.5d, Object.class}, new Object[]{StandardCharsets.UTF_8, java.nio.charset.Charset.class},
				new Object[]{new boolean[]{true, false}, boolean[].class}, new Object[]{new byte[]{1, -1}, byte[].class},
				new Object[]{new char[]{'a', 'b'}, char[].class}, new Object[]{new short[]{1, 2}, short[].class},
				new Object[]{new int[]{1, 2}, int[].class}, new Object[]{new long[]{1, 2}, long[].class},
				new Object[]{new float[]{1, 2}, float[].class}, new Object[]{new double[]{1, 2}, double[].class},
				new Object[]{new String[]{"a", null}, String[].class}, new Object[]{new Object[]{"a", 1}, Object[].class}
		);
	}

	static Stream<ArrayKind> arrayKinds() {
		return Stream.of(
				new ArrayKind(Types.ARRAY_1D_BOOLEAN, new boolean[]{true, false, true}, new boolean[0],
						a -> Values.toBooleanArrayValue((boolean[]) a), Values::asBooleanArray, Values::getKnownBooleanArray),
				new ArrayKind(Types.ARRAY_1D_BYTE, new byte[]{1, -1, Byte.MAX_VALUE}, new byte[0],
						a -> Values.toByteArrayValue((byte[]) a), Values::asByteArray, Values::getKnownByteArray),
				new ArrayKind(Types.ARRAY_1D_CHAR, new char[]{'a', '\uFFFF', 0}, new char[0],
						a -> Values.toCharArrayValue((char[]) a), Values::asCharArray, Values::getKnownCharArray),
				new ArrayKind(Types.ARRAY_1D_SHORT, new short[]{1, -1, Short.MIN_VALUE}, new short[0],
						a -> Values.toShortArrayValue((short[]) a), Values::asShortArray, null),
				new ArrayKind(Types.ARRAY_1D_INT, new int[]{1, -1, Integer.MAX_VALUE}, new int[0],
						a -> Values.toIntArrayValue((int[]) a), Values::asIntArray, Values::getKnownIntArray),
				new ArrayKind(Types.ARRAY_1D_LONG, new long[]{1, -1, Long.MIN_VALUE}, new long[0],
						a -> Values.toLongArrayValue((long[]) a), Values::asLongArray, Values::getKnownLongArray),
				new ArrayKind(Types.ARRAY_1D_FLOAT, new float[]{1.5f, -0f, Float.NaN}, new float[0],
						a -> Values.toFloatArrayValue((float[]) a), Values::asFloatArray, Values::getKnownFloatArray),
				new ArrayKind(Types.ARRAY_1D_DOUBLE, new double[]{1.5, -0d, Double.NaN}, new double[0],
						a -> Values.toDoubleArrayValue((double[]) a), Values::asDoubleArray, Values::getKnownDoubleArray),
				new ArrayKind(Types.ARRAY_1D_STRING, new String[]{"a", null, ""}, new String[0],
						a -> Values.toStringArrayValue((String[]) a), Values::asStringArray, null),
				new ArrayKind(Types.ARRAY_1D_OBJECT, new Object[]{"a", 1, null}, new Object[0],
						a -> Values.toObjectArrayValue((Object[]) a), Values::asObjectArray, null)
		);
	}

	/**
	 * @param type
	 * 		Array type.
	 * @param sample
	 * 		Non-empty array of the type.
	 * @param empty
	 * 		Empty array of the type.
	 * @param wrap
	 * 		Conversion of a host array (or {@code null}) to the array value.
	 * @param unwrap
	 * 		Conversion of a value to the host array.
	 * @param known
	 * 		Conversion of a value to the host array, if it is a fully known array of the type.
	 * 		Not available for every array type.
	 */
	record ArrayKind(@Nonnull Type type,
	                 @Nonnull Object sample,
	                 @Nonnull Object empty,
	                 @Nonnull Function<Object, ArrayValue> wrap,
	                 @Nonnull Function<ReValue, Object> unwrap,
	                 @Nullable Function<ReValue, Object> known) {
		@Nonnull
		@Override
		public String toString() {
			return type.getDescriptor();
		}
	}
}
