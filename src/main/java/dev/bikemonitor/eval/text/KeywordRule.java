package dev.bikemonitor.eval.text;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A stem-based keyword rule that works on folded text (see TextNormalizer). A hit is marked as negated when
 * the stem has a glued "ne" prefix (nenukrito), or when "be", "nera", "nebuvo" and similar stand next to it.
 */
public final class KeywordRule {

    public record Hit(boolean negated, int start, int end) {
    }

    private static final Pattern NEGATION_BEFORE = Pattern.compile(
            "(?<![a-z])(?:be|nera|nebuvo|nebera|joku|jokiu|jokio|jokios|nei|without|no|never|"
                    + "nepateko|nedalyvav\\w*)\\s+(?:[a-z0-9]+\\s+){0,3}$");
    private static final Pattern NEGATION_AFTER = Pattern.compile(
            "^\\s{1,2}(?:nera|nebuvo|nebus|nebera|nepateko|nedalyvav\\w*)\\b|^\\s*-?\\s*free\\b");
    /** "po avarijos nebuvo remontuotas" mentions an accident; the negation belongs to the repair, not the crash. */
    private static final Pattern POSITIVE_CONTEXT_BEFORE = Pattern.compile(
            "(?<![a-z])(?:po|after)\\s+(?:[a-z0-9]+\\s+)?$");

    private final Pattern pattern;

    private KeywordRule(Pattern pattern) {
        this.pattern = pattern;
    }

    /** The regex is matched on folded text; hits can be negated. */
    public static KeywordRule negatable(String regex) {
        return new KeywordRule(Pattern.compile("(?<![a-z0-9])(ne)?(?:" + regex + ")"));
    }

    /** Hits are never negated (for words that already start with "ne" or have no useful negation). */
    public static KeywordRule plain(String regex) {
        return new KeywordRule(Pattern.compile("(?<![a-z0-9])(?:" + regex + ")"));
    }

    public List<Hit> find(NormalizedText t) {
        List<Hit> hits = new ArrayList<>();
        Matcher m = pattern.matcher(t.plain());
        boolean canNegate = m.groupCount() >= 1 && pattern.pattern().startsWith("(?<![a-z0-9])(ne)?");
        while (m.find()) {
            boolean glued = canNegate && m.group(1) != null;
            boolean negated = canNegate
                    && (glued || negatedBefore(t.plain(), m.start())
                    || (negatedAfter(t.plain(), m.end()) && !positiveContextBefore(t.plain(), m.start())));
            hits.add(new Hit(negated, m.start(), m.end()));
        }
        return hits;
    }

    /** First hit that is not negated, or null. */
    public Hit firstPositive(NormalizedText t) {
        for (Hit h : find(t)) {
            if (!h.negated()) {
                return h;
            }
        }
        return null;
    }

    static boolean negatedBefore(String plain, int start) {
        String window = plain.substring(Math.max(0, start - 24), start);
        return NEGATION_BEFORE.matcher(window).find();
    }

    static boolean negatedAfter(String plain, int end) {
        String window = plain.substring(end, Math.min(plain.length(), end + 14));
        return NEGATION_AFTER.matcher(window).find();
    }

    static boolean positiveContextBefore(String plain, int start) {
        String window = plain.substring(Math.max(0, start - 16), start);
        return POSITIVE_CONTEXT_BEFORE.matcher(window).find();
    }
}
