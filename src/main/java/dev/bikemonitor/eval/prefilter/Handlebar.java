package dev.bikemonitor.eval.prefilter;

import dev.bikemonitor.eval.attribute.ListingInput;
import dev.bikemonitor.eval.text.KeywordRule;
import dev.bikemonitor.eval.text.Keywords;
import dev.bikemonitor.eval.text.NormalizedText;
import dev.bikemonitor.eval.text.TextNormalizer;

import java.util.Objects;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * A gravel bike with a flat handlebar. Most ads do not mention the handlebar, and then nothing is said about it.
 * One model needs a question: the KTM X-Strada 20 and 30 are sold with a drop bar and, under the same name with "Fit"
 * at the end, with a flat one, and sellers often write just "KTM strada".
 */
final class Handlebar {

    /** flat: the ad says so. Otherwise it is only possible. */
    record Finding(boolean flat, String evidence) {
    }

    private static final Pattern STRADA = Pattern.compile("(?<![a-z])(?:x\\s*-?\\s*)?strada(?![a-z])");
    private static final Pattern STRADA_FIT = Pattern.compile("(?<![a-z])strada(?:\\s*[0-9]{2})?\\s*-?\\s*fit(?![a-z])");
    /** Versions that have only a drop bar. */
    private static final Pattern STRADA_DROP = Pattern.compile(
            "(?<![a-z])strada\\s*-?\\s*(?:elite|lfc|prime|master|10(?![0-9]))");

    private Handlebar() {
    }

    static Optional<Finding> find(ListingInput in) {
        NormalizedText text = join(in.title(), in.description());
        KeywordRule.Hit flat = Keywords.FLAT_BAR.firstPositive(text);
        boolean drop = Keywords.DROP_BAR.firstPositive(text) != null;
        if (flat != null) {
            return Optional.of(new Finding(!drop, text.span(flat.start(), flat.end())));
        }

        NormalizedText names = join(Stream.concat(
                Stream.of(in.title(), in.details().get("Gamintojas"), in.details().get("Modelis")),
                in.params().stream()).toArray(String[]::new));
        Matcher strada = STRADA.matcher(names.plain());
        if (drop || !names.plain().contains("ktm") || !strada.find()) {
            return Optional.empty();
        }
        // the seller may name the version only in the text
        String everything = names.plain() + "\n" + text.plain();
        if (STRADA_DROP.matcher(everything).find()) {
            return Optional.empty();
        }
        return Optional.of(new Finding(STRADA_FIT.matcher(everything).find(), names.span(strada.start(), strada.end())));
    }

    private static NormalizedText join(String... parts) {
        return TextNormalizer.normalize(Stream.of(parts).filter(Objects::nonNull).collect(Collectors.joining("\n")));
    }
}
