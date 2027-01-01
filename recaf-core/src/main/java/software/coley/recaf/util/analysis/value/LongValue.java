package software.coley.recaf.util.analysis.value;

import jakarta.annotation.Nonnull;
import software.coley.recaf.util.analysis.value.impl.LongValueImpl;

/**
 * Value capable of recording exact long content.
 *
 * @author Matt Coley
 */
public non-sealed interface LongValue extends LongValueOps {
	LongValue UNKNOWN = new LongValueImpl();
	LongValue VAL_MAX = new LongValueImpl(Long.MAX_VALUE);
	LongValue VAL_MIN = new LongValueImpl(Long.MIN_VALUE);
	LongValue VAL_M1 = new LongValueImpl(-1);
	LongValue VAL_0 = new LongValueImpl(0);
	LongValue VAL_1 = new LongValueImpl(1);

	/**
	 * @param value
	 * 		Long value to hold.
	 *
	 * @return Long value holding the exact content.
	 */
	@Nonnull
	static LongValue of(long value) {
		if (value == 0) return VAL_0;
		else if (value == 1) return VAL_1;
		else if (value == -1) return VAL_M1;
		else if (value == Long.MAX_VALUE) return VAL_MAX;
		else if (value == Long.MIN_VALUE) return VAL_MIN;
		return new LongValueImpl(value);
	}
}
