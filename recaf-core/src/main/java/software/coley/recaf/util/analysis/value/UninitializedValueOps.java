package software.coley.recaf.util.analysis.value;

import jakarta.annotation.Nullable;
import org.objectweb.asm.Type;

/**
 * Instance behavior of {@link UninitializedValue}.
 *
 * @author Matt Coley
 */
public sealed interface UninitializedValueOps extends ReValue permits UninitializedValue {
	@Override
	default boolean hasKnownValue() {
		return false;
	}

	@Nullable
	@Override
	default Type type() {
		return null;
	}

	@Override
	default int getSize() {
		return 1;
	}
}
