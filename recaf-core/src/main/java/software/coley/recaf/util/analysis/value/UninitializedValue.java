package software.coley.recaf.util.analysis.value;

import software.coley.recaf.util.analysis.value.impl.UninitializedValueImpl;

/**
 * Value representing a slot that has not been initialized or used yet.
 *
 * @author Matt Coley
 */
public non-sealed interface UninitializedValue extends UninitializedValueOps {
	UninitializedValue UNINITIALIZED_VALUE = UninitializedValueImpl.UNINITIALIZED_VALUE;
}
