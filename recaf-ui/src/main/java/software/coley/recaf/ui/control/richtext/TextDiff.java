package software.coley.recaf.ui.control.richtext;

import jakarta.annotation.Nonnull;
import jakarta.annotation.Nullable;

/**
 * Represents a difference between two text strings.
 *
 * @param start
 * 		Start index of the difference in the original text.
 * @param end
 * 		End index of the difference in the original text.
 * @param replacement
 * 		Text that should replace the range {@code [start, end)} in the original text.
 *
 * @author Matt Coley
 */
public record TextDiff(int start, int end, @Nonnull String replacement) {
	/**
	 * Computes the difference between two text strings.
	 *
	 * @param current
	 * 		Current text.
	 * @param next
	 * 		Next text.
	 *
	 * @return Difference between the two texts, or {@code null} if they are equal.
	 */
	@Nullable
	public static TextDiff between(@Nonnull String current, @Nonnull String next) {
		int currentLength = current.length();
		int nextLength = next.length();
		int common = Math.min(currentLength, nextLength);

		// Common prefix.
		int prefix = 0;
		while (prefix < common && current.charAt(prefix) == next.charAt(prefix))
			prefix++;
		if (prefix == currentLength && prefix == nextLength)
			return null;

		// Do not end the prefix between a high surrogate and its low surrogate, or between '\r' and '\n'.
		if (prefix > 0) {
			char last = current.charAt(prefix - 1);
			if (Character.isHighSurrogate(last) || last == '\r')
				prefix--;
		}

		// Common suffix, which cannot overlap the prefix.
		int suffixLimit = common - prefix;
		int suffix = 0;
		while (suffix < suffixLimit && current.charAt(currentLength - 1 - suffix) == next.charAt(nextLength - 1 - suffix))
			suffix++;

		// Do not start the suffix between a surrogate pair or a '\r\n' pair, in either text.
		if (suffix > 0) {
			int currentStart = currentLength - suffix;
			int nextStart = nextLength - suffix;
			char first = current.charAt(currentStart);
			boolean splitsCrlf = first == '\n'
					&& ((currentStart > 0 && current.charAt(currentStart - 1) == '\r')
					|| (nextStart > 0 && next.charAt(nextStart - 1) == '\r'));
			if (Character.isLowSurrogate(first) || splitsCrlf)
				suffix--;
		}

		return new TextDiff(prefix, currentLength - suffix, next.substring(prefix, nextLength - suffix));
	}
}
