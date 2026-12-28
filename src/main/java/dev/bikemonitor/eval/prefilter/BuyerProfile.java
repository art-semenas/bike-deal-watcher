package dev.bikemonitor.eval.prefilter;

import java.math.BigDecimal;
import java.util.List;

/**
 * The buyer's requirements. Kept in configuration, not in prompts.
 * sizeToleranceCm: how far the rider may be outside a size chart before the frame is rejected.
 */
public record BuyerProfile(int riderHeightCm, int sizeToleranceCm,
                           BigDecimal minPriceEur, BigDecimal targetPriceEur, BigDecimal maxPriceEur,
                           MechanicalDiscPolicy mechanicalDiscBrakes, MechanicalDiscPolicy cableHydraulicDiscBrakes,
                           MechanicalDiscPolicy flatHandlebar, List<String> gravelCategories) {

    public BuyerProfile {
        if (minPriceEur.compareTo(maxPriceEur) > 0) {
            throw new IllegalArgumentException("buyer.min-price-eur (" + minPriceEur
                    + ") is above buyer.max-price-eur (" + maxPriceEur + ")");
        }
    }

    public static BuyerProfile defaults() {
        return new BuyerProfile(180, 3, new BigDecimal("300"), new BigDecimal("1000"), new BigDecimal("1000"),
                MechanicalDiscPolicy.REJECT, MechanicalDiscPolicy.ACCEPT, MechanicalDiscPolicy.REVIEW,
                List.of("gravel-krosiniai-dviraciai"));
    }
}
