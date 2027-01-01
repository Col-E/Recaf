package software.coley.recaf.util.analysis.value;

import jakarta.annotation.Nonnull;
import org.objectweb.asm.Type;

import java.util.OptionalDouble;

/**
 * Instance behavior of {@link DoubleValue}.
 *
 * @author Matt Coley
 */
public sealed interface DoubleValueOps extends ReValue permits DoubleValue {
	/**
	 * @return Double content of value. Empty if {@link #hasKnownValue() not known}.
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
		return Type.DOUBLE_TYPE;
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
	default boolean isEqualTo(double value) {
		return value().isPresent() && value().getAsDouble() == value;
	}

	/**
	 * @param value
	 * 		Value to check against.
	 *
	 * @return {@code true} when the known value is less than the given value.
	 */
	default boolean isLessThan(double value) {
		return value().isPresent() && value().getAsDouble() < value;
	}

	/**
	 * @param value
	 * 		Value to check against.
	 *
	 * @return {@code true} when the known value is less than or equal to the given value.
	 */
	default boolean isLessThanOrEqual(double value) {
		return value().isPresent() && value().getAsDouble() <= value;
	}

	/**
	 * @param value
	 * 		Value to check against.
	 *
	 * @return {@code true} when the known value is greater than the given value.
	 */
	default boolean isGreaterThan(double value) {
		return value().isPresent() && value().getAsDouble() > value;
	}

	/**
	 * @param value
	 * 		Value to check against.
	 *
	 * @return {@code true} when the known value is greater than or equal to the given value.
	 */
	default boolean isGreaterThanOrEqual(double value) {
		return value().isPresent() && value().getAsDouble() >= value;
	}

	@Nonnull
	default DoubleValue add(@Nonnull DoubleValue other) {
		OptionalDouble value = value();
		OptionalDouble otherValue = other.value();
		if (value.isPresent() && otherValue.isPresent()) return DoubleValue.of(value.getAsDouble() + otherValue.getAsDouble());
		return DoubleValue.UNKNOWN;
	}

	@Nonnull
	default DoubleValue sub(@Nonnull DoubleValue other) {
		OptionalDouble value = value();
		OptionalDouble otherValue = other.value();
		if (value.isPresent() && otherValue.isPresent()) return DoubleValue.of(value.getAsDouble() - otherValue.getAsDouble());
		return DoubleValue.UNKNOWN;
	}

	@Nonnull
	default DoubleValue mul(@Nonnull DoubleValue other) {
		OptionalDouble value = value();
		OptionalDouble otherValue = other.value();
		if (value.isPresent() && otherValue.isPresent()) return DoubleValue.of(value.getAsDouble() * otherValue.getAsDouble());
		if (isEqualTo(0) || other.isEqualTo(0)) return DoubleValue.VAL_0;
		return DoubleValue.UNKNOWN;
	}

	@Nonnull
	default DoubleValue div(@Nonnull DoubleValue other) {
		OptionalDouble value = value();
		OptionalDouble otherValue = other.value();
		if (value.isPresent() && otherValue.isPresent()) {
			double otherLiteral = otherValue.getAsDouble();
			if (otherLiteral == 0) return DoubleValue.UNKNOWN; // We'll just pretend this works
			return DoubleValue.of((value.getAsDouble() / otherLiteral));
		}
		return DoubleValue.UNKNOWN;
	}

	@Nonnull
	default IntValue cmpg(@Nonnull DoubleValue other) {
		OptionalDouble value = value();
		OptionalDouble otherValue = other.value();
		if (value.isPresent() && otherValue.isPresent()) {
			double f1 = value.getAsDouble();
			double f2 = otherValue.getAsDouble();
			if (Double.isNaN(f1) || Double.isNaN(f2)) return IntValue.VAL_1;
			return IntValue.of((f1 < f2 ? -1 : f1 == f2 ? 0 : 1));
		}
		return IntValue.UNKNOWN;
	}

	@Nonnull
	default IntValue cmpl(@Nonnull DoubleValue other) {
		OptionalDouble value = value();
		OptionalDouble otherValue = other.value();
		if (value.isPresent() && otherValue.isPresent()) {
			double f1 = value.getAsDouble();
			double f2 = otherValue.getAsDouble();
			if (Double.isNaN(f1) || Double.isNaN(f2)) return IntValue.VAL_M1;
			return IntValue.of((f1 < f2 ? -1 : f1 == f2 ? 0 : 1));
		}
		return IntValue.UNKNOWN;
	}

	@Nonnull
	default DoubleValue rem(@Nonnull DoubleValue other) {
		OptionalDouble value = value();
		OptionalDouble otherValue = other.value();
		if (value.isPresent() && otherValue.isPresent())
			return DoubleValue.of((float) (value.getAsDouble() % otherValue.getAsDouble()));
		return DoubleValue.UNKNOWN;
	}

	@Nonnull
	default DoubleValue negate() {
		OptionalDouble value = value();
		if (value.isPresent()) return DoubleValue.of(-value.getAsDouble());
		return DoubleValue.UNKNOWN;
	}

	@Nonnull
	default IntValue castInt() {
		OptionalDouble value = value();
		if (value.isPresent()) return IntValue.of((int) value.getAsDouble());
		return IntValue.UNKNOWN;
	}

	@Nonnull
	default FloatValue castFloat() {
		OptionalDouble value = value();
		if (value.isPresent()) return FloatValue.of((float) value.getAsDouble());
		return FloatValue.UNKNOWN;
	}

	@Nonnull
	default LongValue castLong() {
		OptionalDouble value = value();
		if (value.isPresent()) return LongValue.of((long) value.getAsDouble());
		return LongValue.UNKNOWN;
	}
}
