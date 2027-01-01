package software.coley.recaf.util.analysis.value;

import jakarta.annotation.Nonnull;
import org.objectweb.asm.Type;

import java.util.OptionalDouble;

/**
 * Instance behavior of {@link FloatValue}.
 *
 * @author Matt Coley
 */
public sealed interface FloatValueOps extends ReValue permits FloatValue {
	/**
	 * @return Float content of value. Empty if {@link #hasKnownValue() not known}.
	 *
	 * @implNote Java does not have an {@code OptionalFloat}.
	 */
	@Nonnull
	OptionalDouble value();

	@Override
	default boolean hasKnownValue() {
		return value().isPresent();
	}

	@Nonnull
	@Override
	default Type type() {
		return Type.FLOAT_TYPE;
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
	default boolean isEqualTo(float value) {
		return value().isPresent() && value().getAsDouble() == value;
	}

	/**
	 * @param value
	 * 		Value to check against.
	 *
	 * @return {@code true} when the known value is less than the given value.
	 */
	default boolean isLessThan(float value) {
		return value().isPresent() && value().getAsDouble() < value;
	}

	/**
	 * @param value
	 * 		Value to check against.
	 *
	 * @return {@code true} when the known value is less than or equal to the given value.
	 */
	default boolean isLessThanOrEqual(float value) {
		return value().isPresent() && value().getAsDouble() <= value;
	}

	/**
	 * @param value
	 * 		Value to check against.
	 *
	 * @return {@code true} when the known value is greater than the given value.
	 */
	default boolean isGreaterThan(float value) {
		return value().isPresent() && value().getAsDouble() > value;
	}

	/**
	 * @param value
	 * 		Value to check against.
	 *
	 * @return {@code true} when the known value is greater than or equal to the given value.
	 */
	default boolean isGreaterThanOrEqual(float value) {
		return value().isPresent() && value().getAsDouble() >= value;
	}

	@Nonnull
	default FloatValue add(@Nonnull FloatValue other) {
		OptionalDouble value = value();
		OptionalDouble otherValue = other.value();
		if (value.isPresent() && otherValue.isPresent())
			return FloatValue.of((float) (value.getAsDouble() + otherValue.getAsDouble()));
		return FloatValue.UNKNOWN;
	}

	@Nonnull
	default FloatValue sub(@Nonnull FloatValue other) {
		OptionalDouble value = value();
		OptionalDouble otherValue = other.value();
		if (value.isPresent() && otherValue.isPresent())
			return FloatValue.of((float) (value.getAsDouble() - otherValue.getAsDouble()));
		return FloatValue.UNKNOWN;
	}

	@Nonnull
	default FloatValue mul(@Nonnull FloatValue other) {
		OptionalDouble value = value();
		OptionalDouble otherValue = other.value();
		if (value.isPresent() && otherValue.isPresent())
			return FloatValue.of((float) (value.getAsDouble() * otherValue.getAsDouble()));
		if (isEqualTo(0) || other.isEqualTo(0)) return FloatValue.VAL_0;
		return FloatValue.UNKNOWN;
	}

	@Nonnull
	default FloatValue div(@Nonnull FloatValue other) {
		OptionalDouble value = value();
		OptionalDouble otherValue = other.value();
		if (value.isPresent() && otherValue.isPresent()) {
			double otherLiteral = otherValue.getAsDouble();
			if (otherLiteral == 0) return FloatValue.UNKNOWN; // We'll just pretend this works
			return FloatValue.of((float) (value.getAsDouble() / otherLiteral));
		}
		return FloatValue.UNKNOWN;
	}

	@Nonnull
	default IntValue cmpg(@Nonnull FloatValue other) {
		OptionalDouble value = value();
		OptionalDouble otherValue = other.value();
		if (value.isPresent() && otherValue.isPresent()) {
			float f1 = (float) value.getAsDouble();
			float f2 = (float) otherValue.getAsDouble();
			if (Float.isNaN(f1) || Float.isNaN(f2)) return IntValue.VAL_1;
			return IntValue.of((f1 < f2 ? -1 : f1 == f2 ? 0 : 1));
		}
		return IntValue.UNKNOWN;
	}

	@Nonnull
	default IntValue cmpl(@Nonnull FloatValue other) {
		OptionalDouble value = value();
		OptionalDouble otherValue = other.value();
		if (value.isPresent() && otherValue.isPresent()) {
			float f1 = (float) value.getAsDouble();
			float f2 = (float) otherValue.getAsDouble();
			if (Float.isNaN(f1) || Float.isNaN(f2)) return IntValue.VAL_M1;
			return IntValue.of((f1 < f2 ? -1 : f1 == f2 ? 0 : 1));
		}
		return IntValue.UNKNOWN;
	}

	@Nonnull
	default FloatValue rem(@Nonnull FloatValue other) {
		OptionalDouble value = value();
		OptionalDouble otherValue = other.value();
		if (value.isPresent() && otherValue.isPresent())
			return FloatValue.of((float) (value.getAsDouble() % otherValue.getAsDouble()));
		return FloatValue.UNKNOWN;
	}

	@Nonnull
	default FloatValue negate() {
		OptionalDouble value = value();
		if (value.isPresent()) return FloatValue.of((float) -value.getAsDouble());
		return FloatValue.UNKNOWN;
	}

	@Nonnull
	default IntValue castInt() {
		OptionalDouble value = value();
		if (value.isPresent()) return IntValue.of((int) value.getAsDouble());
		return IntValue.UNKNOWN;
	}

	@Nonnull
	default DoubleValue castDouble() {
		OptionalDouble value = value();
		if (value.isPresent()) return DoubleValue.of(value.getAsDouble());
		return DoubleValue.UNKNOWN;
	}

	@Nonnull
	default LongValue castLong() {
		OptionalDouble value = value();
		if (value.isPresent()) return LongValue.of((long) value.getAsDouble());
		return LongValue.UNKNOWN;
	}
}
