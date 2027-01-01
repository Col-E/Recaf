package software.coley.recaf.util.analysis.value;

import jakarta.annotation.Nonnull;
import software.coley.recaf.util.analysis.value.impl.IntValueImpl;

/**
 * Value capable of recording exact integer content.
 *
 * @author Matt Coley
 */
public non-sealed interface IntValue extends IntValueOps {
	IntValue UNKNOWN = new IntValueImpl();
	IntValue VAL_MAX = new IntValueImpl(Integer.MAX_VALUE);
	IntValue VAL_MIN = new IntValueImpl(Integer.MIN_VALUE);
	IntValue VAL_M1 = new IntValueImpl(-1);
	IntValue VAL_0 = new IntValueImpl(0);
	IntValue VAL_1 = new IntValueImpl(1);
	IntValue VAL_2 = new IntValueImpl(2);
	IntValue VAL_3 = new IntValueImpl(3);
	IntValue VAL_4 = new IntValueImpl(4);
	IntValue VAL_5 = new IntValueImpl(5);

	/**
	 * @param value
	 * 		Integer value to hold.
	 *
	 * @return Integer value holding the exact content.
	 */
	@Nonnull
	static IntValue of(int value) {
		return switch (value) {
			case Integer.MAX_VALUE -> VAL_MAX;
			case Integer.MIN_VALUE -> VAL_MIN;
			case -1 -> VAL_M1;
			case 0 -> VAL_0;
			case 1 -> VAL_1;
			case 2 -> VAL_2;
			case 3 -> VAL_3;
			case 4 -> VAL_4;
			case 5 -> VAL_5;
			default -> new IntValueImpl(value);
		};
	}
}
