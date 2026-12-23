package dev.bikemonitor.eval.prefilter;

import dev.bikemonitor.eval.component.ModelCatalog;
import dev.bikemonitor.eval.text.Keywords;
import dev.bikemonitor.eval.text.TextNormalizer;

import java.util.List;
import java.util.regex.Pattern;

/**
 * Finds gravel bikes that sellers file under other categories, from the list card alone. Stricter than
 * Keywords.GRAVEL: outside the gravel category "krosinis" and "cross bike" are hybrids or kids' motorbikes, and "CX" is
 * a Bosch motor.
 */
public final class GravelBikes {

    private static final Pattern NAMED = Pattern.compile("(?<![a-z0-9])(?:gr[ae]vel|cyclo\\s?-?cross|ciklo\\s?-?kros)");
    private static final Pattern ELECTRIC = Pattern.compile(
            "(?<![a-z0-9])(?:elektr|electric|e-?(?:bike|mtb|silex)|bosch|neo(?![a-z]))|:on|[0-9]\\s*wh(?![a-z])");

    private GravelBikes() {
    }

    /** params: the short facts of the list card, the first one is usually the maker and model. */
    public static boolean looksGravel(String title, List<String> params) {
        return namesGravel(title, params)
                && !ELECTRIC.matcher(plain(title, params)).find()
                && Keywords.WANTED.firstPositive(TextNormalizer.normalize(title)) == null;
    }

    static boolean namesGravel(String title, List<String> params) {
        String text = plain(title, params);
        return NAMED.matcher(text).find() || ModelCatalog.isGravelModel(text);
    }

    private static String plain(String title, List<String> params) {
        return TextNormalizer.normalize(title + " " + String.join(" ", params)).plain();
    }
}
