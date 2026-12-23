package dev.bikemonitor.eval.prefilter;

import dev.bikemonitor.eval.attribute.BrakeType;
import dev.bikemonitor.eval.attribute.Fact;
import dev.bikemonitor.eval.attribute.ListingInput;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;

/**
 * Counts otherwise suitable bikes by brake type at several price limits. It shows what the market offers,
 * so that buyer.max-price-eur and buyer.mechanical-disc-brakes can be chosen from numbers.
 */
final class MarketSummary {

    record Row(BigDecimal maxPrice, int hydraulic, int mechanical, int unclear) {
    }

    /** brakes is null when nothing certain is known. */
    private record Bike(BigDecimal price, BrakeType brakes) {
    }

    private final BuyerProfile profile;
    private final List<Bike> bikes = new ArrayList<>();

    MarketSummary(BuyerProfile profile) {
        this.profile = profile;
    }

    /** Ignores bikes that fail any check other than brakes or the upper price limit. */
    void add(ListingInput in, PreFilterResult r) {
        boolean suitable = r.checks().stream()
                .filter(c -> c.status() == CheckStatus.FAIL)
                .allMatch(c -> c.name().equals("brakes") || c.reasonCode().equals("PRICE_ABOVE_MAX"));
        boolean priced = in.price() != null && (in.currency() == null || "EUR".equalsIgnoreCase(in.currency()));
        if (suitable && priced) {
            bikes.add(new Bike(in.price(), brakes(r)));
        }
    }

    private static BrakeType brakes(PreFilterResult r) {
        // cable-pulled hydraulic brakes are no reason to loosen the setting for mechanical ones
        if (r.has(PreFilterResult.BRAKES_FACTORY_HYDRAULIC) || r.has(PreFilterResult.BRAKES_FACTORY_CABLE_HYDRAULIC)) {
            return BrakeType.HYDRAULIC_DISC;
        }
        if (r.has(PreFilterResult.BRAKES_FACTORY_MECHANICAL)) {
            return BrakeType.MECHANICAL_DISC;
        }
        Fact<BrakeType> b = r.attributes().brakes;
        return b.conflicting() ? null : b.value();
    }

    /** One row for the current limit, then for limits 25 % and 50 % higher. */
    List<Row> rows() {
        List<Row> rows = new ArrayList<>();
        for (String factor : List.of("1", "1.25", "1.5")) {
            BigDecimal limit = profile.maxPriceEur().multiply(new BigDecimal(factor)).setScale(0, RoundingMode.HALF_UP);
            int hydraulic = 0;
            int mechanical = 0;
            int unclear = 0;
            for (Bike b : bikes) {
                if (b.price().compareTo(limit) > 0) {
                    continue;
                }
                BrakeType type = b.brakes();
                if (type == BrakeType.HYDRAULIC_DISC) {
                    hydraulic++;
                } else if (type == BrakeType.MECHANICAL_DISC || type == BrakeType.MECHANICAL) {
                    mechanical++;
                } else if (type != BrakeType.RIM) {
                    unclear++;
                }
            }
            rows.add(new Row(limit, hydraulic, mechanical, unclear));
        }
        return rows;
    }
}
