package dev.bikemonitor.eval.prefilter;

import java.math.BigDecimal;
import java.util.List;

/** The buyer's requirements. Kept in configuration, not in prompts. */
public record BuyerProfile(int riderHeightCm, String preferredSizeLabel,
                           BigDecimal minPriceEur, BigDecimal targetPriceEur, BigDecimal maxPriceEur,
                           List<String> gravelCategories) {

    public static BuyerProfile defaults() {
        return new BuyerProfile(180, "L", new BigDecimal("300"), new BigDecimal("1000"), new BigDecimal("1000"),
                List.of("gravel-krosiniai-dviraciai"));
    }
}
