package dev.bikemonitor.eval.prefilter;

import dev.bikemonitor.eval.attribute.BikeAttributes;

import java.util.List;
import java.util.Optional;

/**
 * overall: FAIL if any check failed, otherwise UNKNOWN if any check is unknown, otherwise PASS.
 * UNKNOWN never means FAIL: such a listing still goes on to extraction.
 */
public record PreFilterResult(CheckStatus overall, List<Check> checks, List<String> warnings,
                              BikeAttributes attributes) {

    public record Check(String name, CheckStatus status, String reasonCode, String evidence) {
    }

    public boolean shouldExtract() {
        return overall != CheckStatus.FAIL;
    }

    public Optional<Check> firstFail() {
        return checks.stream().filter(c -> c.status() == CheckStatus.FAIL).findFirst();
    }
}
