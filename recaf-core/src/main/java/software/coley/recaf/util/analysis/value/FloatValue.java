package software.coley.recaf.util.analysis.value;

import jakarta.annotation.Nonnull;
import software.coley.recaf.util.analysis.value.impl.FloatValueImpl;

/**
 * Value capable of recording exact floating point content.
 *
 * @author Matt Coley
 */
public non-sealed interface FloatValue extends FloatValueOps {
	FloatValue UNKNOWN = new FloatValueImpl();
	FloatValue VAL_MAX = new FloatValueImpl(Float.MAX_VALUE);
	FloatValue VAL_MIN = new FloatValueImpl(Float.MIN_VALUE);
	FloatValue VAL_M1 = new FloatValueImpl(-1);
	FloatValue VAL_0 = new FloatValueImpl(0);
	FloatValue VAL_1 = new FloatValueImpl(1);
	FloatValue VAL_2 = new FloatValueImpl(2);

	/**
	 * @param value
	 * 		Float value to hold.
	 *
	 * @return Float value holding the exact content.
	 */
	@Nonnull
	static FloatValue of(float value) {
		// Compare bits, since negative zero is equal to zero but is not interchangeable with it.
		if (Float.floatToRawIntBits(value) == 0) return VAL_0;
		else if (value == 1) return VAL_1;
		else if (value == -1) return VAL_M1;
		else if (value == 2) return VAL_2;
		else if (value == Float.MAX_VALUE) return VAL_MAX;
		else if (value == Float.MIN_VALUE) return VAL_MIN;
		return new FloatValueImpl(value);
	}
}
