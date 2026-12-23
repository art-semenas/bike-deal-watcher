package dev.bikemonitor.eval.score;

import dev.bikemonitor.eval.attribute.BikeAttributes;
import dev.bikemonitor.eval.attribute.Fact;
import dev.bikemonitor.eval.attribute.ListingInput;
import dev.bikemonitor.eval.attribute.SignalType;
import dev.bikemonitor.eval.attribute.UsageFacts;
import dev.bikemonitor.eval.component.Brand;
import dev.bikemonitor.eval.component.BrandCatalog;
import dev.bikemonitor.eval.component.GroupsetInfo;
import dev.bikemonitor.eval.component.ModelCatalog;
import dev.bikemonitor.eval.prefilter.PreFilterResult;
import dev.bikemonitor.eval.price.PriceComparison;
import dev.bikemonitor.eval.score.Score.Criterion;
import dev.bikemonitor.eval.score.Score.Part;
import dev.bikemonitor.eval.text.TextNormalizer;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Scores a bike that passed the rules, so that the best ones can be looked at first. It never rejects anything.
 * An unknown fact is left out instead of counting as bad; it only lowers Score.knownPercent.
 * Block weights come from score.*, the split inside a block and the scales are here.
 */
@Component
public class Scorer {

    private static final int DAMAGE_PENALTY = 10;
    /** GRX without a model can be anything from the cheapest to the best one. */
    private static final double VAGUE_GROUPSET = 0.6;
    private static final double[] LEVEL_VALUE = {0.15, 0.5, 0.75, 0.95, 1.0};

    /** Within about 100 km of Vilnius, plain spelling as the site writes it. */
    private static final Set<String> NEAR = Set.of("kaunas", "kauno r.", "traku r.", "trakai", "elektrenai", "sirvintu r.",
            "ukmerge", "ukmerges r.", "moletu r.", "jonava", "jonavos r.", "kaisiadoriu r.", "salcininku r.", "svencioniu r.",
            "alytus", "alytaus r.", "prienu r.", "birstonas", "varenos r.");
    private static final Set<String> HOME = Set.of("vilnius", "vilniaus r.");
    private static final Set<String> NO_CITY = Set.of("", "kita", "другое");

    private final ScoreProperties weights;

    public Scorer(ScoreProperties weights) {
        this.weights = weights;
    }

    /** price may be null. Empty for an ad with several bikes: its facts belong to different bikes. */
    public Optional<Score> score(ListingInput in, PreFilterResult r, PriceComparison price, int currentYear) {
        if (r.severalBikes()) {
            return Optional.empty();
        }
        BikeAttributes a = r.attributes();
        UsageFacts usage = UsageFacts.read(in, a);
        List<Part> parts = new ArrayList<>();

        price(parts, price);
        components(parts, a, usage);
        frame(parts, a, usage, currentYear);
        condition(parts, a, usage);
        brand(parts, in, a);
        distance(parts, in, a);

        double known = parts.stream().mapToDouble(Part::weight).sum();
        if (known == 0) {
            return Optional.empty();
        }
        double points = 100 * parts.stream().mapToDouble(p -> p.weight() * p.value()).sum() / known;
        boolean damage = a.hasSignal(SignalType.BROKEN) || a.hasSignal(SignalType.FALL)
                || a.hasSignal(SignalType.DENT) || a.hasSignal(SignalType.CRACK);
        if (damage) {
            points -= DAMAGE_PENALTY;
        }
        int total = weights.price() + weights.components() + weights.frame() + weights.condition() + weights.brand()
                + weights.logistics();
        return Optional.of(new Score((int) Math.round(Math.max(0, points)), (int) Math.round(100 * known / total),
                List.copyOf(parts), damage));
    }

    private void price(List<Part> parts, PriceComparison p) {
        if (p == null) {
            return;
        }
        double d = p.differencePercent();
        // 30% cheaper is the best; much cheaper than that usually means an old or a problem bike
        double value = p.samePrice() ? 0.5 : d >= -30 ? scale(d, 30, -30) : 1 - 0.5 * scale(d, -30, -60);
        boolean rough = p.model() == null;
        add(parts, Criterion.PRICE, weights.price() * (rough ? 0.5 : 1), value, null);
    }

    private void components(List<Part> parts, BikeAttributes a, UsageFacts usage) {
        GroupsetInfo g = value(a.groupset);
        if (g != null && g.levelKnown()) {
            boolean vague = g.levelMax() - g.levelMin() >= 2;
            double value = vague ? VAGUE_GROUPSET : (LEVEL_VALUE[g.levelMin()] + LEVEL_VALUE[g.levelMax()]) / 2;
            if (usage.oldGroupset() != null) {
                value -= 0.25;
            }
            add(parts, Criterion.GROUPSET, weights.components() * (vague ? 0.4 : 0.8), value,
                    usage.oldGroupset() != null ? usage.oldGroupset() : g.model() != null ? g.model() : g.series());
        }
        Boolean axles = value(a.thruAxles);
        if (axles != null) {
            add(parts, Criterion.THRU_AXLES, weights.components() * 0.2, axles ? 1 : 0, null);
        }
    }

    private void frame(List<Part> parts, BikeAttributes a, UsageFacts usage, int currentYear) {
        Integer year = value(a.modelYear);
        if (year != null) {
            add(parts, Criterion.YEAR, weights.frame() * 0.35, scale(currentYear - year, 8, 3), String.valueOf(year));
        } else if (usage.oldGroupset() != null) {
            add(parts, Criterion.YEAR, weights.frame() * 0.35, 0.2, null);
        }
        if (value(a.forkMaterial) != null) {
            add(parts, Criterion.FORK, weights.frame() * 0.25, switch (value(a.forkMaterial)) {
                case CARBON -> 1;
                case TITANIUM -> 0.7;
                case ALUMINIUM -> 0.3;
                case STEEL -> 0.2;
            }, null);
        }
        Double kg = value(a.weightKg);
        if (kg != null) {
            add(parts, Criterion.WEIGHT, weights.frame() * 0.2, scale(kg, 13, 10), kg.toString().replaceAll("\\.0$", ""));
        }
        Integer tyre = value(a.tireWidthMm);
        if (tyre != null) {
            add(parts, Criterion.TYRES, weights.frame() * 0.2, scale(tyre, 28, 40), String.valueOf(tyre));
        }
    }

    private void condition(List<Part> parts, BikeAttributes a, UsageFacts usage) {
        double third = weights.condition() / 3.0;
        if (value(a.condition) != null) {
            add(parts, Criterion.CONDITION, third, switch (value(a.condition)) {
                case NEW -> 1;
                case LIKE_NEW -> 0.9;
                case USED -> 0.5;
            }, null);
        }
        if (usage.mileageKm() != null) {
            add(parts, Criterion.MILEAGE, third, scale(usage.mileageKm(), 8000, 1000), String.valueOf(usage.mileageKm()));
        }
        if (usage.documents() || Boolean.FALSE.equals(value(a.hasReceipt))) {
            add(parts, Criterion.DOCUMENTS, third, usage.documents() ? 1 : 0, null);
        }
    }

    private void brand(List<Part> parts, ListingInput in, BikeAttributes a) {
        // sellers sometimes choose the wrong maker, but the model name gives the right one; a description that
        // mentions another brand (of a part, for example) does not matter
        Brand brand = ModelCatalog.family(TextNormalizer.normalize(in.title() + " " + String.join(" ", in.params())))
                .flatMap(BrandCatalog::fromManufacturer).orElse(a.brand.value());
        if (brand == null) {
            return;
        }
        switch (brand.tier()) {
            case TOP -> add(parts, Criterion.BRAND, weights.brand(), 1, brand.name());
            case MID -> add(parts, Criterion.BRAND, weights.brand(), 0.6, brand.name());
            case LOW -> add(parts, Criterion.BRAND, weights.brand(), 0.2, brand.name());
            default -> { } // not in the list, which says nothing about the bike
        }
    }

    private void distance(List<Part> parts, ListingInput in, BikeAttributes a) {
        String city = in.city() == null ? "" : TextNormalizer.normalize(in.city()).plain().strip();
        double value = HOME.contains(city) ? 1 : NEAR.contains(city) ? 0.7 : 0.2;
        if (Boolean.TRUE.equals(value(a.deliveryAvailable))) {
            value = Math.max(value, 0.7);
        } else if (NO_CITY.contains(city)) {
            return;
        }
        add(parts, Criterion.DISTANCE, weights.logistics(), value, in.city());
    }

    private static void add(List<Part> parts, Criterion criterion, double weight, double value, String detail) {
        if (weight > 0) {
            parts.add(new Part(criterion, weight, Math.min(1, Math.max(0, value)), detail));
        }
    }

    /** 0 at bad, 1 at good, linear between and limited outside. */
    private static double scale(double x, double bad, double good) {
        return Math.min(1, Math.max(0, (x - bad) / (good - bad)));
    }

    /** Contradicting statements count as unknown. */
    private static <T> T value(Fact<T> fact) {
        return fact.conflicting() ? null : fact.value();
    }
}
