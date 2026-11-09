package dev.bikemonitor.eval.prefilter;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.math.BigDecimal;
import java.util.List;

/** Buyer profile from application.properties (buyer.*). */
@ConfigurationProperties(prefix = "buyer")
public record BuyerProperties(
        @DefaultValue("180") int riderHeightCm,
        @DefaultValue("L") String preferredSizeLabel,
        @DefaultValue("300") BigDecimal minPriceEur,
        @DefaultValue("1000") BigDecimal targetPriceEur,
        @DefaultValue("1000") BigDecimal maxPriceEur,
        @DefaultValue("gravel-krosiniai-dviraciai") List<String> gravelCategories) {

    public BuyerProfile toProfile() {
        return new BuyerProfile(riderHeightCm, preferredSizeLabel, minPriceEur, targetPriceEur, maxPriceEur,
                gravelCategories);
    }
}
