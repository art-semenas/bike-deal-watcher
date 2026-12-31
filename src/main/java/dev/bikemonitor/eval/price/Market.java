package dev.bikemonitor.eval.price;

import dev.bikemonitor.eval.attribute.BikeAttributes;
import dev.bikemonitor.eval.attribute.Condition;
import dev.bikemonitor.eval.attribute.Fact;
import dev.bikemonitor.eval.attribute.ListingInput;
import dev.bikemonitor.eval.attribute.Material;
import dev.bikemonitor.eval.component.GroupsetInfo;
import dev.bikemonitor.eval.component.ModelCatalog;
import dev.bikemonitor.eval.prefilter.CheckStatus;
import dev.bikemonitor.eval.prefilter.PreFilter;
import dev.bikemonitor.eval.prefilter.PreFilterResult;
import dev.bikemonitor.eval.text.Keywords;
import dev.bikemonitor.eval.text.NormalizedText;
import dev.bikemonitor.eval.text.TextNormalizer;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Asking prices of comparable gravel bikes, sold ones included. The real sale price is unknown.
 * Frame materials and new and used bikes are never mixed. The comparison only informs, it rejects nothing.
 */
public final class Market {

    static final int MIN_BIKES = 5;
    /** Cheaper ads are parts, jokes and "price on request". */
    private static final BigDecimal MIN_PRICE = BigDecimal.valueOf(150);
    private static final int MIN_DESCRIPTION = 40;

    /** Scott's carbon bikes of this kind are called Addict. */
    private static final String ALWAYS_ALUMINIUM = "Scott Speedster";

    private static final Pattern FRAME_KIT = Pattern.compile("(?:remo|surinkimo)\\s+komplekt|gravel\\s+remas");
    private static final Pattern SHOP = Pattern.compile("didelis\\s+pasirinkimas|jau\\s+prekyboje");
    private static final Pattern ELECTRIC = Pattern.compile("(?<![a-z])(?:elektrin|e-?ride)");
    private static final Pattern CARBON = Pattern.compile(
            "(?<![a-z0-9])(?:carbon\\w*|karbon\\w*|cf|c:?6[28]x?)(?![a-z0-9])(?!\\s*(?:sak|fork))");
    private static final Pattern ALUMINIUM = Pattern.compile("(?<![a-z0-9])(?:al|alu|alr|aliumin\\w*)(?![a-z0-9])");

    /** ids: the similar bikes, newest first, sold ones included. */
    public record Similar(PriceComparison comparison, List<Long> ids) {
    }

    private record Bike(long id, String title, String description, BigDecimal price, String model, Integer level,
                        Material material, boolean brandNew) {

        /** The same bike posted again under a new number. */
        boolean sameAd(Bike o) {
            return id == o.id || (title.equals(o.title) && price.compareTo(o.price) == 0)
                    || (description.length() >= MIN_DESCRIPTION && description.equals(o.description));
        }
    }

    private final List<Bike> bikes = new ArrayList<>();

    /** listings: newest first, so that the latest price of a bike posted twice is kept. */
    public Market(List<ListingInput> listings, PreFilter preFilter) {
        Set<String> seen = new HashSet<>();
        for (ListingInput in : listings) {
            PreFilterResult r = preFilter.evaluate(in);
            if (!isComparable(in, r)) {
                continue;
            }
            Bike bike = bike(in, r.attributes());
            boolean newTitle = seen.add("t " + bike.title + " " + bike.price.stripTrailingZeros().toPlainString());
            boolean newText = bike.description.length() < MIN_DESCRIPTION || seen.add("d " + bike.description);
            if (bike.material != null && newTitle && newText) {
                bikes.add(bike);
            }
        }
    }

    /** Empty when the bike cannot be compared or there are fewer than MIN_BIKES similar ones. */
    public Optional<PriceComparison> compare(ListingInput in, PreFilterResult r) {
        return similar(in, r).map(Similar::comparison);
    }

    /** Empty in the same cases as compare. */
    public Optional<Similar> similar(ListingInput in, PreFilterResult r) {
        if (!isComparable(in, r)) {
            return Optional.empty();
        }
        Bike bike = bike(in, r.attributes());
        if (bike.material == null) {
            return Optional.empty();
        }
        if (bike.model != null) {
            Optional<Similar> sameModel = similar(bike, bike.model, null, b -> bike.model.equals(b.model)
                    // the cheapest and the best version of a model are different bikes
                    && (bike.level == null || b.level == null || Math.abs(bike.level - b.level) <= 1));
            if (sameModel.isPresent()) {
                return sameModel;
            }
        }
        return bike.level == null ? Optional.empty()
                : similar(bike, null, bike.level, b -> bike.level.equals(b.level));
    }

    private Optional<Similar> similar(Bike bike, String model, Integer level, Predicate<Bike> similar) {
        List<Bike> group = bikes.stream()
                .filter(b -> b.material == bike.material && b.brandNew == bike.brandNew)
                .filter(similar)
                .filter(b -> !b.sameAd(bike))
                .toList();
        List<BigDecimal> prices = group.stream().map(Bike::price).sorted().toList();
        int n = prices.size();
        if (n < MIN_BIKES) {
            return Optional.empty();
        }
        BigDecimal median = prices.get((n - 1) / 2).add(prices.get(n / 2))
                .divide(BigDecimal.valueOf(2), 0, RoundingMode.HALF_UP);
        int difference = bike.price.subtract(median).multiply(BigDecimal.valueOf(100))
                .divide(median, 0, RoundingMode.HALF_UP).intValue();
        return Optional.of(new Similar(new PriceComparison(model, level, bike.material, n, median, difference),
                group.stream().map(Bike::id).toList()));
    }

    private static boolean isComparable(ListingInput in, PreFilterResult r) {
        if (in.price() == null || in.price().compareTo(MIN_PRICE) < 0
                || (in.currency() != null && !"EUR".equalsIgnoreCase(in.currency())) || r.severalBikes()) {
            return false;
        }
        // wanted ads, framesets, other bike types, parts and broken bikes
        boolean rejected = r.checks().stream().anyMatch(c -> c.status() == CheckStatus.FAIL
                && (c.name().equals("type") || c.name().equals("condition")));
        NormalizedText title = TextNormalizer.normalize(in.title());
        String description = plain(in.description());
        return !rejected && !FRAME_KIT.matcher(title.plain()).find() && !ELECTRIC.matcher(title.plain()).find()
                && Keywords.EBIKE.firstPositive(title) == null && !SHOP.matcher(title.plain() + " " + description).find();
    }

    private static Bike bike(ListingInput in, BikeAttributes a) {
        List<String> fields = new ArrayList<>();
        fields.add(in.title());
        fields.addAll(in.params());
        fields.add(in.details().getOrDefault("Gamintojas", ""));
        fields.add(in.details().getOrDefault("Modelis", ""));
        NormalizedText names = TextNormalizer.normalize(String.join(" | ", fields));
        String model = ModelCatalog.family(names).orElse(null);
        GroupsetInfo g = a.groupset.value();
        return new Bike(in.id(), plain(in.title()).strip(), plain(in.description()).replaceAll("\\s+", " ").strip(),
                in.price(), model, g == null ? null : g.exactLevel(),
                material(a.frameMaterial, names.plain(), model), a.condition.value() == Condition.NEW);
    }

    /** The model name is more reliable than the form field, where sellers sometimes choose the fork's material. */
    private static Material material(Fact<Material> stated, String names, String model) {
        boolean carbon = CARBON.matcher(names).find();
        boolean aluminium = ALUMINIUM.matcher(names).find();
        if (carbon != aluminium) {
            return carbon ? Material.CARBON : Material.ALUMINIUM;
        }
        if (stated.known() && !stated.conflicting()) {
            return stated.value();
        }
        return ALWAYS_ALUMINIUM.equals(model) ? Material.ALUMINIUM : null;
    }

    private static String plain(String text) {
        return text == null ? "" : TextNormalizer.normalize(text).plain();
    }
}
