package software.coley.recaf.config;

import jakarta.annotation.Nonnull;
import jakarta.annotation.Nullable;
import software.coley.observables.Observable;

/**
 * An option stored in a {@link ConfigContainer} object.
 *
 * @param <T>
 * 		Value type.
 *
 * @author Matt Coley
 */
public interface ConfigValue<T> {
	/**
	 * @return Unique ID of this value.
	 */
	@Nonnull
	String getId();

	/**
	 * @return Value type class.
	 */
	@Nonnull
	Class<T> getType();

	/**
	 * @return Observable of value.
	 */
	@Nonnull
	Observable<T> getObservable();

	/**
	 * @param value
	 * 		Value to set, or {@code null} for options where {@code null} means <i>"unset"</i>.
	 */
	default void setValue(@Nullable T value) {
		getObservable().setValue(value);
	}

	/**
	 * @return Current value, or {@code null} for options where {@code null} means <i>"unset"</i>.
	 */
	@Nullable
	default T getValue() {
		return getObservable().getValue();
	}

	/**
	 * @return {@code true} for hidden values not to be shown to users <i>(Strictly in the UI)</i>.
	 */
	default boolean isHidden() {
		return false;
	}
}
