package software.coley.recaf.util.analysis.value;

import jakarta.annotation.Nonnull;
import jakarta.annotation.Nullable;
import org.objectweb.asm.Type;
import software.coley.recaf.util.Types;
import software.coley.recaf.util.analysis.ReFrame;

import java.util.OptionalInt;

/**
 * Instance behavior of {@link ArrayValue}.
 *
 * @author Matt Coley
 */
public interface ArrayValueOps extends ObjectValue {
	/**
	 * @param value
	 * 		Value to check.
	 * @param recursive
	 *        {@code true} to check for any nested arrays, {@code false} to only check the top-level array.
	 *
	 * @return {@code true} if the given value can be stored in this array, {@code false} otherwise.
	 */
	default boolean canStore(@Nonnull ReValue value, boolean recursive) {
		Type valueType = value.type();
		if (valueType == null)
			return false;
		return Types.isArrayStorable(type(), valueType, recursive);
	}

	/**
	 * This exists strictly for performance reasons. In {@link ReFrame#replaceValue(ReValue, ReValue)} frames with many
	 * arrays + nested arrays can be very slow to update. If we know that an array does not contain any nested arrays,
	 * we can skip the recursive search for the value to replace.
	 *
	 * @return {@code true} when this array contains another sub-array, {@code false} otherwise.
	 */
	boolean containsTrackedSubArray();

	/**
	 * @param index
	 * 		Index to assign value at.
	 * @param value
	 * 		Value to assign.
	 *
	 * @return New array with the given value assigned at the given index.
	 */
	@Nonnull
	ArrayValue setValue(int index, @Nonnull ReValue value);

	/**
	 * @param originalValue
	 * 		Some value.
	 * @param updatedValue
	 * 		Some updated version of the value.
	 *
	 * @return New array with the given original value replaced with the updated value.
	 */
	@Nonnull
	ArrayValue updatedCopyIfContained(@Nonnull ReValue originalValue, @Nonnull ReValue updatedValue);

	@Override
	default boolean hasKnownValue() {
		return false;
	}

	@Nonnull
	@Override
	Type type();

	/**
	 * The element type is the base of any array. Consider the following:
	 * <ul>
	 *     <li>{@code int[]}</li>
	 *     <li>{@code int[][]}</li>
	 *     <li>{@code int[][][]}</li>
	 * </ul>
	 * The element type of each is {@code int}.
	 *
	 * @return Element type of the array.
	 */
	@Nonnull
	default Type elementType() {
		return type().getElementType();
	}

	/**
	 * Consider the following:
	 * <ul>
	 *     <li>1: {@code int[]}</li>
	 *     <li>2: {@code int[][]}</li>
	 *     <li>3: {@code int[][][]}</li>
	 * </ul>
	 *
	 * @return Dimensions of the array.
	 */
	default int dimensions() {
		return type().getDimensions();
	}

	/**
	 * Consider the following:
	 * <table>
	 *     <tr><th>Length</th><th>Array definition</th></tr>
	 *     <tr><td>{@code 7}</td><td>{@code int[7]}</td></tr>
	 *     <tr><td>{@code 7}</td><td>{@code int[7][9]}</td></tr>
	 *     <tr><td>Unknown</td><td>{@code int[][9]}</td></tr>
	 *     <tr><td>Unknown</td><td>{@code int[]}</td></tr>
	 * </table>
	 *
	 * @return Length of the first dimension.
	 */
	@Nonnull
	OptionalInt getFirstDimensionLength();

	/**
	 * @param index
	 * 		Index within {@link #getFirstDimensionLength()}.
	 *
	 * @return Value, if known, at the given index. Otherwise, a {@link ReValue} of the array's element type.
	 */
	@Nullable
	ReValue getValue(int index);
}
