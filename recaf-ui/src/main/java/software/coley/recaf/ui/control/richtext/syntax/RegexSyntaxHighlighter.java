package software.coley.recaf.ui.control.richtext.syntax;

import jakarta.annotation.Nonnull;
import jakarta.annotation.Nullable;
import org.fxmisc.richtext.model.StyleSpans;
import org.fxmisc.richtext.model.StyleSpansBuilder;
import org.slf4j.Logger;
import software.coley.collections.Lists;
import software.coley.recaf.analytics.logging.Logging;
import software.coley.recaf.util.IntRange;
import software.coley.recaf.util.RegexUtil;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Regex backed syntax highlighter.
 *
 * @author Matt Coley
 * @see RegexLanguages Predefined languages to pass to {@link RegexSyntaxHighlighter#RegexSyntaxHighlighter(RegexRule)}.
 */
public class RegexSyntaxHighlighter extends AbstractSyntaxHighlighter {
	private static final Logger logger = Logging.get(RegexSyntaxHighlighter.class);
	private final RegexRule rootRule;
	private final CompiledRules compiledRules;

	/**
	 * @param rootRule
	 * 		Root rule, constituting a language by its sub-rules.
	 */
	public RegexSyntaxHighlighter(@Nonnull RegexRule rootRule) {
		this.rootRule = rootRule;
		this.compiledRules = CompiledRules.compile(rootRule.subRules());
	}

	/**
	 * @param rootRule
	 * 		Root rule, constituting a language by its sub-rules.
	 * @param maxSpans
	 * 		Max span count to allow in output.
	 * @param maxSpansPerLine
	 * 		Max span count per line to allow in output.
	 */
	public RegexSyntaxHighlighter(@Nonnull RegexRule rootRule, int maxSpans, int maxSpansPerLine) {
		super(maxSpans, maxSpansPerLine);
		this.rootRule = rootRule;
		this.compiledRules = CompiledRules.compile(rootRule.subRules());
	}

	@Nonnull
	@Override
	protected StyleSpans<Collection<String>> createStyleSpansImpl(@Nonnull String text, int start, int end) {
		try {
			Region region = new Region(text, null, rootRule, start, end);
			region.split(compiledRules);

			StyleSpansBuilder<Collection<String>> builder = new StyleSpansBuilder<>();
			region.visitBuilder(builder);
			return builder.create();
		} catch (Throwable t) {
			logger.error("Error creating style spans for text", t);
			throw t;
		}
	}

	@Override
	protected long estimateScanLength(@Nonnull String text, int start, int end) {
		return markedScanLength(rootRule, text, start, end);
	}

	@Nonnull
	@Override
	public IntRange expandRange(@Nonnull String text, int initialStart, int initialEnd) {
		String rangeText = text.substring(initialStart, initialEnd);
		int start = initialStart;
		int end = initialEnd;

		// Any rule that has backtracking/advancing needs to be expanded so that if the change breaks the start/end
		// of one of these matches, the range covers the new start/end. Primary example of this is multi-line comments.
		//
		// Example: Deleting the last '/' will expand the range forwards.
		for (RegexRule rule : rootRule.subRules()) {
			String backtrackMark = rule.backtrackMark();
			String advanceMark = rule.advanceMark();

			if (advanceMark != null && backtrackMark != null) {
				// If the range is a FULL match (from start to finish, no leading or trailing text)
				// then we do not need to change anything.
				if (RegexUtil.matches(rule.regex(), rangeText))
					break;

				// Positions of marks within the text.
				int backtrackMarkIndex = rangeText.indexOf(backtrackMark);
				int advanceMarkIndex = rangeText.indexOf(advanceMark);

				// The change in the text caused our pattern to break its original match.
				// We need to restyle a wider range.
				//
				// Advance forward if start of pattern exists, but no end of pattern exists
				if (backtrackMarkIndex > advanceMarkIndex) {
					end = Math.max(end, text.indexOf(advanceMark, end) + advanceMark.length());

					// Rules will only expand in one direction, so if we made a match by forward expansion
					// then we do not need to do backtracking for this rule.
					//
					// We are done and do not need to check any other rules.
					break;
				}

				// Advance backwards if the end of a pattern exists, but no start of pattern exists
				if (rangeText.contains(advanceMark)) {
					int index = text.substring(0, start).lastIndexOf(backtrackMark);
					if (index >= 0) {
						// Check if there is an advance mark between the 'start' and the last backtrack mark.
						// If so, then backtrack has not found something that is open to this match, as it is closed
						// by the advance mark in the middle.
						int potentialBoundOfDetectedBacktrack = text.substring(0, start).lastIndexOf(advanceMark);
						if (index > potentialBoundOfDetectedBacktrack) {
							start = index;

							// Rules will only expand in one direction, so if we made a match by backwards expansion
							// then we are done with this rule and do not need to check any other rules.
							break;
						}
					}
				}
			}
		}
		return new IntRange(start, end);
	}

	/**
	 * @param rule
	 * 		Rule to scan for.
	 * @param text
	 * 		Text to scan.
	 * @param start
	 * 		Start index to scan from.
	 * @param end
	 * 		End index to scan to.
	 *
	 * @return Total length of all matches for the given rule in the given range.
	 */
	private static long markedScanLength(@Nonnull RegexRule rule, @Nonnull String text, int start, int end) {
		long total = 0;
		String open = rule.backtrackMark();
		String close = rule.advanceMark();
		if (open != null && close != null)
			total += scanLength(text, start, end, open, close);
		for (RegexRule subRule : rule.subRules())
			total += markedScanLength(subRule, text, start, end);
		return total;
	}

	/**
	 * @param text
	 * 		Text to scan.
	 * @param start
	 * 		Start index to scan from.
	 * @param end
	 * 		End index to scan to.
	 * @param open
	 * 		Opening mark to search for.
	 * @param close
	 * 		Closing mark to search for.
	 *
	 * @return Total length of all matches for the given opening and closing marks in the given range.
	 */
	private static long scanLength(@Nonnull String text, int start, int end, @Nonnull String open, @Nonnull String close) {
		// Each closing mark is searched for at most once, since the opening marks are visited in order.
		long total = 0;
		int closer = 0;
		for (int opener = text.indexOf(open, start); opener >= 0 && opener < end; opener = text.indexOf(open, opener + 1)) {
			// A closing mark must come after at least one character of the body.
			int bodyStart = opener + open.length() + 1;
			if (closer != -1 && closer < bodyStart) {
				closer = text.indexOf(close, bodyStart);
				if (closer >= end)
					closer = -1;
			}
			total += (closer == -1 ? end : closer) - opener;
		}
		return total;
	}

	/**
	 * Compiled rules for a language, including all sub-rules.
	 */
	private static final class CompiledRules {
		private final Pattern pattern;
		private final RegexRule[] rules;
		private final CompiledRules[] subRules;
		private final int[] groups;

		/**
		 * @param pattern
		 * 		Combined pattern of all rules.
		 * @param rules
		 * 		Rule list, in precedence order.
		 * @param subRules
		 * 		Sub-rules for each rule, in precedence order.
		 * @param groups
		 * 		Wrapper group numbers for each rule, in precedence order.
		 */
		private CompiledRules(@Nonnull Pattern pattern, @Nonnull RegexRule[] rules,
		                      @Nonnull CompiledRules[] subRules, @Nonnull int[] groups) {
			this.pattern = pattern;
			this.rules = rules;
			this.subRules = subRules;
			this.groups = groups;
		}

		/**
		 * @param rules
		 * 		Rules to match against, in precedence order.
		 *
		 * @return Compiled rules including those of all sub-rules, or {@code null} if there is nothing to match.
		 */
		@Nullable
		private static CompiledRules compile(@Nonnull List<RegexRule> rules) {
			if (rules.isEmpty())
				return null;

			// Combine the rules into one pattern joined with '|', where each rule is wrapped in a group named after it.
			StringBuilder sb = new StringBuilder();
			for (RegexRule rule : rules)
				sb.append("(?<").append(rule.name()).append('>').append(rule.regex()).append(")|");
			sb.setLength(sb.length() - 1);
			Pattern pattern = RegexUtil.pattern(sb.toString());

			// Wrapper group numbers must come from the compiled pattern, since the rule regexes have groups of their own.
			Map<String, Integer> namedGroups = pattern.namedGroups();
			int[] groups = new int[rules.size()];
			RegexRule[] ruleArray = rules.toArray(new RegexRule[0]);
			CompiledRules[] subRules = new CompiledRules[ruleArray.length];
			for (int i = 0; i < ruleArray.length; i++) {
				// Invalid rules (duplicate or malformed names, bad regex) are replaced by a pattern that
				// never matches non-empty text. The rules have no groups in it, so there is nothing to match.
				Integer group = namedGroups.get(ruleArray[i].name());
				if (group == null)
					return null;

				groups[i] = group;
				subRules[i] = compile(ruleArray[i].subRules());
			}
			return new CompiledRules(pattern, ruleArray, subRules, groups);
		}

		/**
		 * @param matcher
		 * 		Matcher of {@link #pattern} that has just found a match.
		 *
		 * @return Index of the rule whose wrapper group took part in the match.
		 */
		private int matchedRuleIndex(@Nonnull Matcher matcher) {
			// The rules are joined with '|', so only one rule's wrapper group can take part in a match.
			for (int i = 0; i < groups.length; i++)
				if (matcher.start(groups[i]) >= 0)
					return i;
			throw new IllegalStateException("No rule matched");
		}
	}

	/**
	 * Splittable region breaking down rule matches into ranges and sub-ranges.
	 */
	public static class Region {
		private final List<Region> children = new ArrayList<>();
		private final Region parent;
		private final String text;
		private final RegexRule rule;
		private final int start;
		private final int end;

		/**
		 * Constructor for matching a rule.
		 *
		 * @param text
		 * 		Complete text.
		 * @param parent
		 * 		Parent region.
		 * @param rule
		 * 		Rule associated with region.
		 * @param start
		 * 		Start offset in complete text.
		 * @param end
		 * 		End offset in complete text.
		 */
		public Region(@Nonnull String text, @Nullable Region parent, @Nonnull RegexRule rule, int start, int end) {
			this.text = text;
			this.parent = parent;
			this.rule = rule;
			this.start = start;
			this.end = end;
		}

		/**
		 * Splits this node into subregions based on the given rules.
		 *
		 * @param compiled
		 * 		Compiled rules to match and split by, or {@code null} when there are none.
		 */
		private void split(@Nullable CompiledRules compiled) {
			// Skip when no rules are given.
			if (compiled == null)
				return;

			// Match within give region
			String localText = text.substring(start, end);
			if (localText.isEmpty())
				return;

			Matcher matcher = compiled.pattern.matcher(localText);
			while (matcher.find()) {
				// Create region from found match
				int localStart = matcher.start();
				int localEnd = matcher.end();
				int ruleIndex = compiled.matchedRuleIndex(matcher);
				Region localChild = new Region(text, this, compiled.rules[ruleIndex], start + localStart, start + localEnd);

				// Break the new region into smaller ones if the rule associated with the match has sub-rules.
				localChild.split(compiled.subRules[ruleIndex]);

				// Add child (splitting technically handled in output logic)
				children.add(localChild);
			}
		}

		/**
		 * Appends style spans to the given builder.
		 * The classes for each span take into account this classes of the {@link #rule} and the {@link #parent} rules.
		 *
		 * @param builder
		 * 		Builder to append to.
		 */
		public void visitBuilder(@Nonnull StyleSpansBuilder<Collection<String>> builder) {
			int lastEnd = start;

			// Add children
			for (Region child : children) {
				int childStart = child.start;

				// Append text not matched at start
				if (childStart > lastEnd) {
					int len = childStart - lastEnd;
					builder.add(child.unmatchedClasses(), len);
				}

				// Append child content
				child.visitBuilder(builder);
				lastEnd = child.end;
			}

			// Append remaining unmatched text
			int len = end - lastEnd;
			builder.add(currentClasses(), len);
		}

		/**
		 * @return List of classes for matching the {@link #rule} in this region.
		 */
		@Nonnull
		public List<String> currentClasses() {
			if (parent == null) return Collections.emptyList();
			return Lists.combine(parent.currentClasses(), rule.classes());
		}

		/**
		 * @return List of classes for unmatched sections in this region.
		 */
		@Nonnull
		public List<String> unmatchedClasses() {
			if (parent == null) return Collections.emptyList();
			return Lists.combine(parent.unmatchedClasses(), parent.rule.classes());
		}
	}
}
