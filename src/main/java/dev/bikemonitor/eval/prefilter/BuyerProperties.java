package dev.bikemonitor.eval.prefilter;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.math.BigDecimal;
import java.util.List;

/** Buyer profile from application.properties (buyer.*). */
@ConfigurationProperties(prefix = "buyer")
public record BuyerProperties(
        @DefaultValue("180") int riderHeightCm,
        @DefaultValue("3") int sizeToleranceCm,
        @DefaultValue("300") BigDecimal minPriceEur,
        @DefaultValue("1000") BigDecimal targetPriceEur,
        @DefaultValue("1000") BigDecimal maxPriceEur,
        @DefaultValue("REJECT") MechanicalDiscPolicy mechanicalDiscBrakes,
        @DefaultValue("ACCEPT") MechanicalDiscPolicy cableHydraulicDiscBrakes,
        @DefaultValue("REVIEW") MechanicalDiscPolicy flatHandlebar,
        @DefaultValue("gravel-krosiniai-dviraciai") List<String> gravelCategories) {

    public BuyerProfile toProfile() {
        return new BuyerProfile(riderHeightCm, sizeToleranceCm, minPriceEur, targetPriceEur, maxPriceEur,
                mechanicalDiscBrakes, cableHydraulicDiscBrakes, flatHandlebar, gravelCategories);
    }
}
