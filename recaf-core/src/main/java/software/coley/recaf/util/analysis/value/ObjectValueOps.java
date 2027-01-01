package software.coley.recaf.util.analysis.value;

import jakarta.annotation.Nonnull;
import org.objectweb.asm.Type;
import software.coley.recaf.util.analysis.Nullness;

/**
 * Instance behavior of {@link ObjectValue}.
 *
 * @author Matt Coley
 */
public sealed interface ObjectValueOps extends ReValue permits ObjectValue {
	@Nonnull
	@Override
	Type type();

	/**
	 * @return Null state of this value.
	 */
	@Nonnull
	Nullness nullness();

	/**
	 * @return {@code true} when this value is known to be {@code null}.
	 */
	default boolean isNull() {
		return nullness() == Nullness.NULL;
	}

	/**
	 * @return {@code true} when this value is known to be <b>not</b> {@code null}.
	 */
	default boolean isNotNull() {
		return nullness() == Nullness.NOT_NULL;
	}

	@Override
	default int getSize() {
		return 1;
	}
}
