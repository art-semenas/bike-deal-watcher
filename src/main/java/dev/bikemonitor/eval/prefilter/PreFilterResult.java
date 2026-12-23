package dev.bikemonitor.eval.prefilter;

import dev.bikemonitor.eval.attribute.BikeAttributes;

import java.util.List;
import java.util.Optional;

/**
 * overall: FAIL if any check failed, otherwise UNKNOWN if any check is unknown, otherwise PASS.
 * Exception: a missing or 29" wheel size alone does not make a listing from a gravel category UNKNOWN.
 * UNKNOWN never means FAIL: such a listing still goes on to extraction.
 */
public record PreFilterResult(CheckStatus overall, List<Check> checks, List<String> warnings,
                              BikeAttributes attributes) {

    public record Check(String name, CheckStatus status, String reasonCode, String evidence) {
    }

    /** Reason code of an ad with several bikes. It has no size, brakes and wheels checks. */
    public static final String SEVERAL_BIKES = "SEVERAL_BIKES";

    public boolean severalBikes() {
        return checks.stream().anyMatch(c -> c.reasonCode().equals(SEVERAL_BIKES));
    }

    public boolean shouldExtract() {
        return overall != CheckStatus.FAIL;
    }

    public Optional<Check> firstFail() {
        return checks.stream().filter(c -> c.status() == CheckStatus.FAIL).findFirst();
    }
}
