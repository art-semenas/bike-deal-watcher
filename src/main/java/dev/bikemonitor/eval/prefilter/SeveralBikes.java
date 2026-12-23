package dev.bikemonitor.eval.prefilter;

import dev.bikemonitor.eval.component.BrandCatalog;
import dev.bikemonitor.eval.text.NormalizedText;
import dev.bikemonitor.eval.text.TextNormalizer;

import java.util.List;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Finds titles that offer several bikes in one ad ("Scott XL + Canyon L", "XS-XXL", "graveliai L ir XL").
 * Size, brakes and wheels read from such an ad may belong to different bikes, so they prove nothing.
 */
final class SeveralBikes {

    private static final List<String> SIZES = List.of("xxs", "xs", "s", "m", "l", "xl", "xxl");
    private static final String SIZE = "(?<![a-z0-9'])(xxs|xs|s|m|l|xl|xxl)(?![a-z0-9])";
    private static final Pattern ONE_SIZE = Pattern.compile(SIZE);
    private static final Pattern RANGE = Pattern.compile(SIZE + "\\s*-\\s*" + SIZE);
    private static final Pattern JOINER = Pattern.compile("\\+|&|(?<![a-z0-9])(?:ir|bei|arba)(?![a-z0-9])");
    private static final Pattern PLURAL = Pattern.compile(
            "(?<![a-z0-9])(?:graveliai|dviraciai|modeliai|(?:ir|bei)\\s+kiti)(?![a-z0-9])");

    private SeveralBikes() {
    }

    /** The part of the title that shows it, or empty for an ad about one bike. */
    static Optional<String> find(String rawTitle) {
        NormalizedText title = TextNormalizer.normalize(rawTitle);
        String s = title.plain();

        Matcher range = RANGE.matcher(s);
        while (range.find()) {
            // neighbours ("S-M", "XL-XXL") are one frame between two sizes
            if (SIZES.indexOf(range.group(2)) - SIZES.indexOf(range.group(1)) >= 2) {
                return Optional.of(title.span(range.start(), range.end()));
            }
        }
        Matcher plural = PLURAL.matcher(s);
        if (plural.find()) {
            return Optional.of(title.span(plural.start(), plural.end()));
        }
        Matcher joiner = JOINER.matcher(s);
        while (joiner.find()) {
            String left = s.substring(0, joiner.start());
            String right = s.substring(joiner.end());
            boolean brandAfter = !left.isBlank() && BrandCatalog.find(TextNormalizer.normalize(right), true).isPresent();
            boolean sizeOnBothSides = ONE_SIZE.matcher(left).find() && ONE_SIZE.matcher(right).find();
            if (brandAfter || sizeOnBothSides) {
                return Optional.of(title.original().strip());
            }
        }
        return Optional.empty();
    }
}
