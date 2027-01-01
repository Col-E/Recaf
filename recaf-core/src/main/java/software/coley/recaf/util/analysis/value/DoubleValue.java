package software.coley.recaf.util.analysis.value;

import jakarta.annotation.Nonnull;
import software.coley.recaf.util.analysis.value.impl.DoubleValueImpl;

/**
 * Value capable of recording exact floating double precision content.
 *
 * @author Matt Coley
 */
public non-sealed interface DoubleValue extends DoubleValueOps {
	DoubleValue UNKNOWN = new DoubleValueImpl();
	DoubleValue VAL_MAX = new DoubleValueImpl(Double.MAX_VALUE);
	DoubleValue VAL_MIN = new DoubleValueImpl(Double.MIN_VALUE);
	DoubleValue VAL_M1 = new DoubleValueImpl(-1);
	DoubleValue VAL_0 = new DoubleValueImpl(0);
	DoubleValue VAL_1 = new DoubleValueImpl(1);

	/**
	 * @param value
	 * 		Double value to hold.
	 *
	 * @return Double value holding the exact content.
	 */
	@Nonnull
	static DoubleValue of(double value) {
		// Compare bits, since negative zero is equal to zero but is not interchangeable with it.
		if (Double.doubleToRawLongBits(value) == 0L) return VAL_0;
		else if (value == 1) return VAL_1;
		else if (value == -1) return VAL_M1;
		else if (value == Double.MAX_VALUE) return VAL_MAX;
		else if (value == Double.MIN_VALUE) return VAL_MIN;
		return new DoubleValueImpl(value);
	}
}
