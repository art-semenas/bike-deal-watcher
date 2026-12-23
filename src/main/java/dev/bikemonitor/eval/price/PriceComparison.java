package dev.bikemonitor.eval.price;

import dev.bikemonitor.eval.attribute.Material;

import java.math.BigDecimal;

/**
 * Asking price against the median asking price of similar bikes. model is null when the bikes were matched by
 * component level instead of model. differencePercent is negative when this bike is cheaper.
 */
public record PriceComparison(String model, Integer level, Material material, int count, BigDecimal median,
                              int differencePercent) {

    private static final int SAME_PERCENT = 5;

    /** Too small a difference to call the bike cheaper or more expensive. */
    public boolean samePrice() {
        return Math.abs(differencePercent) <= SAME_PERCENT;
    }
}
