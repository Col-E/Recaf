package software.coley.recaf.util.analysis.value;

import jakarta.annotation.Nonnull;
import org.objectweb.asm.Type;

import java.util.OptionalInt;

/**
 * Instance behavior of {@link IntValue}.
 *
 * @author Matt Coley
 */
public sealed interface IntValueOps extends ReValue permits IntValue {
	/**
	 * @return Integer content of value. Empty if {@link #hasKnownValue() not known}.
	 */
	@Nonnull
	OptionalInt value();

	@Override
	default boolean hasKnownValue() {
		return value().isPresent();
	}

	@Nonnull
	@Override
	default Type type() {
		return Type.INT_TYPE;
	}

	@Override
	default int getSize() {
		return 1;
	}

	/**
	 * @param value
	 * 		Value to check against.
	 *
	 * @return {@code true} when the known value is equal to the given value.
	 */
	default boolean isEqualTo(int value) {
		return value().isPresent() && value().getAsInt() == value;
	}

	/**
	 * @param otherValue
	 * 		Value to check against.
	 *
	 * @return {@code true} when the known value is equal to the given value.
	 */
	default boolean isEqualTo(@Nonnull IntValue otherValue) {
		return value().isPresent() && otherValue.value().isPresent()
				&& value().getAsInt() == otherValue.value().getAsInt();
	}

	/**
	 * @param value
	 * 		Value to check against.
	 *
	 * @return {@code true} when the known value is not equal to the given value.
	 */
	default boolean isNotEqualTo(int value) {
		return value().isPresent() && value().getAsInt() != value;
	}

	/**
	 * @param otherValue
	 * 		Value to check against.
	 *
	 * @return {@code true} when the known value is not equal to the given value.
	 */
	default boolean isNotEqualTo(@Nonnull IntValue otherValue) {
		return value().isPresent() && otherValue.value().isPresent()
				&& value().getAsInt() != otherValue.value().getAsInt();
	}

	/**
	 * @param value
	 * 		Value to check against.
	 *
	 * @return {@code true} when the known value is less than the given value.
	 */
	default boolean isLessThan(int value) {
		return value().isPresent() && value().getAsInt() < value;
	}

	/**
	 * @param otherValue
	 * 		Value to check against.
	 *
	 * @return {@code true} when the known value is less than the given value.
	 */
	default boolean isLessThan(@Nonnull IntValue otherValue) {
		return value().isPresent() && otherValue.value().isPresent()
				&& value().getAsInt() < otherValue.value().getAsInt();
	}

	/**
	 * @param value
	 * 		Value to check against.
	 *
	 * @return {@code true} when the known value is less than or equal to the given value.
	 */
	default boolean isLessThanOrEqual(int value) {
		return value().isPresent() && value().getAsInt() <= value;
	}

	/**
	 * @param otherValue
	 * 		Value to check against.
	 *
	 * @return {@code true} when the known value is less than or equal to the given value.
	 */
	default boolean isLessThanOrEqual(@Nonnull IntValue otherValue) {
		return value().isPresent() && otherValue.value().isPresent()
				&& value().getAsInt() <= otherValue.value().getAsInt();
	}

	/**
	 * @param value
	 * 		Value to check against.
	 *
	 * @return {@code true} when the known value is greater than the given value.
	 */
	default boolean isGreaterThan(int value) {
		return value().isPresent() && value().getAsInt() > value;
	}

	/**
	 * @param otherValue
	 * 		Value to check against.
	 *
	 * @return {@code true} when the known value is greater than the given value.
	 */
	default boolean isGreaterThan(@Nonnull IntValue otherValue) {
		return value().isPresent() && otherValue.value().isPresent()
				&& value().getAsInt() > otherValue.value().getAsInt();
	}

	/**
	 * @param value
	 * 		Value to check against.
	 *
	 * @return {@code true} when the known value is greater than or equal to the given value.
	 */
	default boolean isGreaterThanOrEqual(int value) {
		return value().isPresent() && value().getAsInt() >= value;
	}

	/**
	 * @param otherValue
	 * 		Value to check against.
	 *
	 * @return {@code true} when the known value is greater than or equal to the given value.
	 */
	default boolean isGreaterThanOrEqual(@Nonnull IntValue otherValue) {
		return value().isPresent() && otherValue.value().isPresent()
				&& value().getAsInt() >= otherValue.value().getAsInt();
	}

	@Nonnull
	default IntValue add(int incr) {
		OptionalInt value = value();
		if (value.isPresent()) return IntValue.of(value.getAsInt() + incr);
		return IntValue.UNKNOWN;
	}

	@Nonnull
	default IntValue add(@Nonnull IntValue other) {
		OptionalInt value = value();
		OptionalInt otherValue = other.value();
		if (value.isPresent() && otherValue.isPresent()) return IntValue.of(value.getAsInt() + otherValue.getAsInt());
		return IntValue.UNKNOWN;
	}

	@Nonnull
	default IntValue sub(@Nonnull IntValue other) {
		OptionalInt value = value();
		OptionalInt otherValue = other.value();
		if (value.isPresent() && otherValue.isPresent()) return IntValue.of(value.getAsInt() - otherValue.getAsInt());
		return IntValue.UNKNOWN;
	}

	@Nonnull
	default IntValue mul(@Nonnull IntValue other) {
		OptionalInt value = value();
		OptionalInt otherValue = other.value();
		if (value.isPresent() && otherValue.isPresent()) return IntValue.of(value.getAsInt() * otherValue.getAsInt());
		if (isEqualTo(0) || other.isEqualTo(0)) return IntValue.VAL_0;
		return IntValue.UNKNOWN;
	}

	@Nonnull
	default IntValue div(@Nonnull IntValue other) {
		OptionalInt value = value();
		OptionalInt otherValue = other.value();
		if (value.isPresent() && otherValue.isPresent()) {
			int otherLiteral = otherValue.getAsInt();
			if (otherLiteral == 0) return IntValue.UNKNOWN; // We'll just pretend this works
			return IntValue.of(value.getAsInt() / otherLiteral);
		}
		return IntValue.UNKNOWN;
	}

	@Nonnull
	default IntValue and(@Nonnull IntValue other) {
		OptionalInt value = value();
		OptionalInt otherValue = other.value();
		if (value.isPresent() && otherValue.isPresent()) return IntValue.of(value.getAsInt() & otherValue.getAsInt());
		if (isEqualTo(0) || other.isEqualTo(0)) return IntValue.VAL_0;
		return IntValue.UNKNOWN;
	}

	@Nonnull
	default IntValue or(@Nonnull IntValue other) {
		OptionalInt value = value();
		OptionalInt otherValue = other.value();
		if (value.isPresent() && otherValue.isPresent()) return IntValue.of(value.getAsInt() | otherValue.getAsInt());
		if (isEqualTo(-1) || other.isEqualTo(-1)) return IntValue.VAL_M1;
		return IntValue.UNKNOWN;
	}

	@Nonnull
	default IntValue xor(@Nonnull IntValue other) {
		OptionalInt value = value();
		OptionalInt otherValue = other.value();
		if (value.isPresent() && otherValue.isPresent()) return IntValue.of(value.getAsInt() ^ otherValue.getAsInt());
		return IntValue.UNKNOWN;
	}

	@Nonnull
	default IntValue rem(@Nonnull IntValue other) {
		OptionalInt value = value();
		OptionalInt otherValue = other.value();
		if (value.isPresent() && otherValue.isPresent()) {
			int otherLiteral = otherValue.getAsInt();
			if (otherLiteral == 0) return IntValue.UNKNOWN; // We'll just pretend this works
			return IntValue.of(value.getAsInt() % otherLiteral);
		}
		if (other.isEqualTo(1)) return IntValue.VAL_0;
		return IntValue.UNKNOWN;
	}

	@Nonnull
	default IntValue shl(@Nonnull IntValue other) {
		OptionalInt value = value();
		OptionalInt otherValue = other.value();
		if (value.isPresent() && otherValue.isPresent()) return IntValue.of(value.getAsInt() << otherValue.getAsInt());
		return IntValue.UNKNOWN;
	}

	@Nonnull
	default IntValue shr(@Nonnull IntValue other) {
		OptionalInt value = value();
		OptionalInt otherValue = other.value();
		if (value.isPresent() && otherValue.isPresent()) return IntValue.of(value.getAsInt() >> otherValue.getAsInt());
		return IntValue.UNKNOWN;
	}

	@Nonnull
	default IntValue ushr(@Nonnull IntValue other) {
		OptionalInt value = value();
		OptionalInt otherValue = other.value();
		if (value.isPresent() && otherValue.isPresent()) return IntValue.of(value.getAsInt() >>> otherValue.getAsInt());
		return IntValue.UNKNOWN;
	}

	@Nonnull
	default IntValue negate() {
		OptionalInt value = value();
		if (value.isPresent()) return IntValue.of(-value.getAsInt());
		return IntValue.UNKNOWN;
	}

	@Nonnull
	default IntValue castByte() {
		OptionalInt value = value();
		if (value.isPresent()) return IntValue.of((byte) value.getAsInt());
		return IntValue.UNKNOWN;
	}

	@Nonnull
	default IntValue castChar() {
		OptionalInt value = value();
		if (value.isPresent()) return IntValue.of((char) value.getAsInt());
		return IntValue.UNKNOWN;
	}

	@Nonnull
	default IntValue castShort() {
		OptionalInt value = value();
		if (value.isPresent()) return IntValue.of((short) value.getAsInt());
		return IntValue.UNKNOWN;
	}

	@Nonnull
	default FloatValue castFloat() {
		OptionalInt value = value();
		if (value.isPresent()) return FloatValue.of(value.getAsInt());
		return FloatValue.UNKNOWN;
	}

	@Nonnull
	default DoubleValue castDouble() {
		OptionalInt value = value();
		if (value.isPresent()) return DoubleValue.of(value.getAsInt());
		return DoubleValue.UNKNOWN;
	}

	@Nonnull
	default LongValue castLong() {
		OptionalInt value = value();
		if (value.isPresent()) return LongValue.of(value.getAsInt());
		return LongValue.UNKNOWN;
	}
}
