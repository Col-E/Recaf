package software.coley.recaf.util.analysis.value;

import software.coley.recaf.util.analysis.Nullness;
import software.coley.recaf.util.analysis.value.impl.StringValueImpl;

/**
 * Value capable of recording exact content of strings.
 *
 * @author Matt Coley
 */
public interface StringValue extends StringValueOps {
	StringValue VAL_STRING = new StringValueImpl(Nullness.NOT_NULL);
	StringValue VAL_STRING_MAYBE_NULL = new StringValueImpl(Nullness.UNKNOWN);
	StringValue VAL_STRING_NULL = new StringValueImpl(Nullness.NULL);
	StringValue VAL_STRING_EMPTY = new StringValueImpl("");
	StringValue VAL_STRING_SPACE = new StringValueImpl(" ");
}
