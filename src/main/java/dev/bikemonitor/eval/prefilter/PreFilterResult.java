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

    /** The seller does not name the brakes, the model has hydraulic ones from the factory. */
    public static final String BRAKES_FACTORY_HYDRAULIC = "BRAKES_FACTORY_HYDRAULIC";
    /** The same for mechanical ones. The buyer's policy decides what that means. */
    public static final String BRAKES_FACTORY_MECHANICAL = "BRAKES_FACTORY_MECHANICAL";
    /** TRP HY/RD: a hydraulic caliper pulled by a cable. It has its own setting. */
    public static final String BRAKES_FACTORY_CABLE_HYDRAULIC = "BRAKES_FACTORY_CABLE_HYDRAULIC";

    public boolean severalBikes() {
        return has(SEVERAL_BIKES);
    }

    public boolean has(String reasonCode) {
        return checks.stream().anyMatch(c -> c.reasonCode().equals(reasonCode));
    }

    public boolean shouldExtract() {
        return overall != CheckStatus.FAIL;
    }

    public Optional<Check> firstFail() {
        return checks.stream().filter(c -> c.status() == CheckStatus.FAIL).findFirst();
    }
}
