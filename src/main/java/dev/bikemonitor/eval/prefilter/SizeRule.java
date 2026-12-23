package dev.bikemonitor.eval.prefilter;

import dev.bikemonitor.eval.attribute.BikeAttributes;
import dev.bikemonitor.eval.component.FrameSizeCatalog;

import java.util.Optional;

/**
 * Does the frame fit the rider's height? Best evidence first: the height range in the listing, the brand's size
 * chart, then a rule of thumb for the size in cm. A letter alone never passes, because brands use letters differently,
 * but XL and larger is rejected when the rider is shorter than every XL chart we have starts at.
 */
final class SizeRule {

    /** Usual frame size in cm as a share of rider height: 180 cm gives 55.8. */
    private static final double CM_PER_HEIGHT = 0.31;
    private static final double CM_FITS = 2;
    private static final double CM_BORDERLINE = 4;

    private final int height;
    private final int tolerance;

    SizeRule(BuyerProfile profile) {
        this.height = profile.riderHeightCm();
        this.tolerance = profile.sizeToleranceCm();
    }

    PreFilterResult.Check evaluate(BikeAttributes a) {
        if (a.riderHeight.known() && !a.riderHeight.conflicting()) {
            CheckStatus s = fit(a.riderHeight.value().minCm(), a.riderHeight.value().maxCm());
            return check(s, "SIZE_LISTING_RANGE", a.riderHeight.evidence());
        }

        Integer cm = a.frameSizeCm.value();
        String label = a.sizeLabel.value();
        if (cm == null && label == null) {
            return check(CheckStatus.UNKNOWN, "SIZE_UNKNOWN", null);
        }
        String evidence = cm != null ? a.frameSizeCm.evidence() : a.sizeLabel.evidence();
        if (a.frameSizeCm.conflicting() || a.sizeLabel.conflicting()) {
            return check(CheckStatus.UNKNOWN, "SIZE_CONFLICT", evidence);
        }

        String brand = a.brand.known() && !a.brand.conflicting() ? a.brand.value().name() : null;
        if (brand != null) {
            Optional<CheckStatus> byCm = cm == null ? Optional.empty()
                    : FrameSizeCatalog.byCm(brand, cm).map(this::fit);
            Optional<CheckStatus> byLabel = label == null ? Optional.empty()
                    : FrameSizeCatalog.byLabel(brand, label).map(this::fit);
            if (byCm.isPresent() && byLabel.isPresent() && byCm.get() != byLabel.get()) {
                return check(CheckStatus.UNKNOWN, "SIZE_CONFLICT", evidence);
            }
            Optional<CheckStatus> chart = byCm.or(() -> byLabel);
            if (chart.isPresent()) {
                return check(chart.get(), "SIZE_BRAND_CHART", brand + ": " + evidence);
            }
        }

        if (cm != null) {
            double off = Math.abs(cm - height * CM_PER_HEIGHT);
            CheckStatus s = off <= CM_FITS ? CheckStatus.PASS
                    : off <= CM_BORDERLINE ? CheckStatus.UNKNOWN : CheckStatus.FAIL;
            if (s == CheckStatus.FAIL && brand != null && FrameSizeCatalog.usesLettersOnly(brand)) {
                s = CheckStatus.UNKNOWN; // probably the seat tube length, which is short on sloping frames
            }
            return check(s, "SIZE_CM_ESTIMATE", evidence);
        }

        boolean impossible = FrameSizeCatalog.anyBrand(label)
                .filter(s -> fit(s) == CheckStatus.FAIL || (s.label().endsWith("XL") && height < s.minHeight()))
                .isPresent();
        return check(impossible ? CheckStatus.FAIL : CheckStatus.UNKNOWN, "SIZE_LETTER_ONLY", evidence);
    }

    private CheckStatus fit(FrameSizeCatalog.Size s) {
        return fit(s.minHeight(), s.maxHeight());
    }

    private CheckStatus fit(int min, int max) {
        if (height >= min && height <= max) {
            return CheckStatus.PASS;
        }
        return height >= min - tolerance && height <= max + tolerance ? CheckStatus.UNKNOWN : CheckStatus.FAIL;
    }

    private static PreFilterResult.Check check(CheckStatus status, String code, String evidence) {
        return new PreFilterResult.Check("size", status, code, evidence);
    }
}
