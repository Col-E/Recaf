package software.coley.recaf.util.analysis.value;

import jakarta.annotation.Nonnull;
import org.objectweb.asm.Type;

import java.util.OptionalInt;
import java.util.OptionalLong;

/**
 * Instance behavior of {@link LongValue}.
 *
 * @author Matt Coley
 */
public sealed interface LongValueOps extends ReValue permits LongValue {
	/**
	 * @return Long content of value. Empty if {@link #hasKnownValue() not known}.
	 */
	@Nonnull
	OptionalLong value();

	@Override
	default boolean hasKnownValue() {
		return value().isPresent();
	}

	@Nonnull
	@Override
	default Type type() {
		return Type.LONG_TYPE;
	}

	@Override
	default int getSize() {
		return 2;
	}

	/**
	 * @param value
	 * 		Value to check against.
	 *
	 * @return {@code true} when the known value is equal to the given value.
	 */
	default boolean isEqualTo(long value) {
		return value().isPresent() && value().getAsLong() == value;
	}

	/**
	 * @param value
	 * 		Value to check against.
	 *
	 * @return {@code true} when the known value is less than the given value.
	 */
	default boolean isLessThan(long value) {
		return value().isPresent() && value().getAsLong() < value;
	}

	/**
	 * @param value
	 * 		Value to check against.
	 *
	 * @return {@code true} when the known value is less than or equal to the given value.
	 */
	default boolean isLessThanOrEqual(long value) {
		return value().isPresent() && value().getAsLong() <= value;
	}

	/**
	 * @param value
	 * 		Value to check against.
	 *
	 * @return {@code true} when the known value is greater than the given value.
	 */
	default boolean isGreaterThan(long value) {
		return value().isPresent() && value().getAsLong() > value;
	}

	/**
	 * @param value
	 * 		Value to check against.
	 *
	 * @return {@code true} when the known value is greater than or equal to the given value.
	 */
	default boolean isGreaterThanOrEqual(long value) {
		return value().isPresent() && value().getAsLong() >= value;
	}

	@Nonnull
	default LongValue add(@Nonnull LongValue other) {
		OptionalLong value = value();
		OptionalLong otherValue = other.value();
		if (value.isPresent() && otherValue.isPresent()) return LongValue.of(value.getAsLong() + otherValue.getAsLong());
		return LongValue.UNKNOWN;
	}

	@Nonnull
	default LongValue sub(@Nonnull LongValue other) {
		OptionalLong value = value();
		OptionalLong otherValue = other.value();
		if (value.isPresent() && otherValue.isPresent()) return LongValue.of(value.getAsLong() - otherValue.getAsLong());
		return LongValue.UNKNOWN;
	}

	@Nonnull
	default LongValue mul(@Nonnull LongValue other) {
		OptionalLong value = value();
		OptionalLong otherValue = other.value();
		if (value.isPresent() && otherValue.isPresent()) return LongValue.of(value.getAsLong() * otherValue.getAsLong());
		if (isEqualTo(0) || other.isEqualTo(0)) return LongValue.VAL_0;
		return LongValue.UNKNOWN;
	}

	@Nonnull
	default LongValue div(@Nonnull LongValue other) {
		OptionalLong value = value();
		OptionalLong otherValue = other.value();
		if (value.isPresent() && otherValue.isPresent()) {
			long otherLiteral = otherValue.getAsLong();
			if (otherLiteral == 0) return LongValue.UNKNOWN; // We'll just pretend this works
			return LongValue.of(value.getAsLong() / otherLiteral);
		}
		return LongValue.UNKNOWN;
	}

	@Nonnull
	default LongValue and(@Nonnull LongValue other) {
		OptionalLong value = value();
		OptionalLong otherValue = other.value();
		if (value.isPresent() && otherValue.isPresent()) return LongValue.of(value.getAsLong() & otherValue.getAsLong());
		if (isEqualTo(0) || other.isEqualTo(0)) return LongValue.VAL_0;
		return LongValue.UNKNOWN;
	}

	@Nonnull
	default LongValue or(@Nonnull LongValue other) {
		OptionalLong value = value();
		OptionalLong otherValue = other.value();
		if (value.isPresent() && otherValue.isPresent()) return LongValue.of(value.getAsLong() | otherValue.getAsLong());
		if (isEqualTo(-1) || other.isEqualTo(-1)) return LongValue.VAL_M1;
		return LongValue.UNKNOWN;
	}

	@Nonnull
	default LongValue xor(@Nonnull LongValue other) {
		OptionalLong value = value();
		OptionalLong otherValue = other.value();
		if (value.isPresent() && otherValue.isPresent()) return LongValue.of(value.getAsLong() ^ otherValue.getAsLong());
		return LongValue.UNKNOWN;
	}

	@Nonnull
	default IntValue cmp(@Nonnull LongValue other) {
		OptionalLong value = value();
		OptionalLong otherValue = other.value();
		if (value.isPresent() && otherValue.isPresent())
			return IntValue.of(Long.compare(value.getAsLong(), otherValue.getAsLong()));
		return IntValue.UNKNOWN;
	}

	@Nonnull
	default LongValue rem(@Nonnull LongValue other) {
		OptionalLong value = value();
		OptionalLong otherValue = other.value();
		if (value.isPresent() && otherValue.isPresent()) {
			long otherLiteral = otherValue.getAsLong();
			if (otherLiteral == 0) return LongValue.UNKNOWN; // We'll just pretend this works
			return LongValue.of(value.getAsLong() % otherLiteral);
		}
		if (other.isEqualTo(1)) return LongValue.VAL_0;
		return LongValue.UNKNOWN;
	}

	@Nonnull
	default LongValue shl(@Nonnull LongValue other) {
		OptionalLong value = value();
		OptionalLong otherValue = other.value();
		if (value.isPresent() && otherValue.isPresent()) return LongValue.of(value.getAsLong() << otherValue.getAsLong());
		return LongValue.UNKNOWN;
	}

	@Nonnull
	default LongValue shl(@Nonnull IntValue other) {
		OptionalLong value = value();
		OptionalInt otherValue = other.value();
		if (value.isPresent() && otherValue.isPresent()) return LongValue.of(value.getAsLong() << otherValue.getAsInt());
		return LongValue.UNKNOWN;
	}

	@Nonnull
	default LongValue shr(@Nonnull LongValue other) {
		OptionalLong value = value();
		OptionalLong otherValue = other.value();
		if (value.isPresent() && otherValue.isPresent()) return LongValue.of(value.getAsLong() >> otherValue.getAsLong());
		return LongValue.UNKNOWN;
	}

	@Nonnull
	default LongValue shr(@Nonnull IntValue other) {
		OptionalLong value = value();
		OptionalInt otherValue = other.value();
		if (value.isPresent() && otherValue.isPresent()) return LongValue.of(value.getAsLong() >> otherValue.getAsInt());
		return LongValue.UNKNOWN;
	}

	@Nonnull
	default LongValue ushr(@Nonnull LongValue other) {
		OptionalLong value = value();
		OptionalLong otherValue = other.value();
		if (value.isPresent() && otherValue.isPresent()) return LongValue.of(value.getAsLong() >>> otherValue.getAsLong());
		return LongValue.UNKNOWN;
	}

	@Nonnull
	default LongValue ushr(@Nonnull IntValue other) {
		OptionalLong value = value();
		OptionalInt otherValue = other.value();
		if (value.isPresent() && otherValue.isPresent()) return LongValue.of(value.getAsLong() >>> otherValue.getAsInt());
		return LongValue.UNKNOWN;
	}

	@Nonnull
	default LongValue negate() {
		OptionalLong value = value();
		if (value.isPresent()) return LongValue.of(-value.getAsLong());
		return LongValue.UNKNOWN;
	}

	@Nonnull
	default LongValue add(long incr) {
		OptionalLong value = value();
		if (value.isPresent()) return LongValue.of(value.getAsLong() + incr);
		return LongValue.UNKNOWN;
	}

	@Nonnull
	default IntValue castInt() {
		OptionalLong value = value();
		if (value.isPresent()) return IntValue.of((int) value.getAsLong());
		return IntValue.UNKNOWN;
	}

	@Nonnull
	default FloatValue castFloat() {
		OptionalLong value = value();
		if (value.isPresent()) return FloatValue.of(value.getAsLong());
		return FloatValue.UNKNOWN;
	}

	@Nonnull
	default DoubleValue castDouble() {
		OptionalLong value = value();
		if (value.isPresent()) return DoubleValue.of(value.getAsLong());
		return DoubleValue.UNKNOWN;
	}
}
