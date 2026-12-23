package dev.bikemonitor.eval.prefilter;

import dev.bikemonitor.eval.attribute.BikeAttributes;
import dev.bikemonitor.eval.attribute.BrakeType;
import dev.bikemonitor.eval.attribute.ListingInput;
import dev.bikemonitor.eval.component.FactoryBrakeCatalog;
import dev.bikemonitor.eval.component.FactoryBrakeCatalog.Brakes;
import dev.bikemonitor.eval.component.GroupsetInfo;
import dev.bikemonitor.eval.text.TextNormalizer;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * The brakes of the model from the factory, for an ad that names the model but does not say what brakes it has.
 * Models with cable-pulled hydraulic brakes count whatever the seller says: some call them mechanical, some hydraulic.
 */
final class FactoryBrakes {

    private static final String NEW = "(?:nauj(?:i|us|ais)|pakeis\\w*|pakeic\\w*|keist\\w*|sumontuo\\w*|uzdet\\w*|idet\\w*)";
    private static final String BRAKES = "stabdzi(?:ai|us|ais)";
    /** Other brakes than the original ones. Pads, rotors and cables ("stabdziu kaladeles") are normal service. */
    private static final Pattern CHANGED = Pattern.compile("(?<![a-z])(?:" + NEW + " +(?:[^\\s.,;:*]+ +){0,3}?" + BRAKES
            + "|" + BRAKES + " +(?:(?:yra|buvo) +)?" + NEW + ")(?![a-z])");

    private FactoryBrakes() {
    }

    /**
     * Looks for the model only in the title and the maker and model fields: a description may mention another bike.
     * Empty when the ad leaves open which version it is, or when the lines that fit disagree.
     */
    static Optional<FactoryBrakeCatalog.Entry> find(ListingInput in, BikeAttributes a) {
        BrakeType stated = a.brakes.value();
        if (stated == BrakeType.RIM || changed(in)) {
            return Optional.empty();
        }
        boolean open = !a.brakes.conflicting() && (stated == null || stated == BrakeType.DISC_UNSPECIFIED);
        boolean disc = stated != null && stated != BrakeType.MECHANICAL;
        String names = TextNormalizer.normalize(Stream.concat(
                        Stream.of(in.title(), in.details().get("Modelis"), in.details().get("Gamintojas")),
                        in.params().stream())
                .filter(Objects::nonNull).collect(Collectors.joining(" | "))).plain();
        List<FactoryBrakeCatalog.Entry> fits = FactoryBrakeCatalog.all().stream()
                .filter(e -> open || e.brakes() == Brakes.CABLE_HYDRAULIC)
                .filter(e -> e.isNamedIn(names) && isVersion(e, in, a) && (disc || !e.discOnly()))
                .toList();
        boolean agree = fits.stream().map(FactoryBrakeCatalog.Entry::brakes).distinct().count() == 1;
        return agree ? Optional.of(fits.get(0)) : Optional.empty();
    }

    private static boolean isVersion(FactoryBrakeCatalog.Entry e, ListingInput in, BikeAttributes a) {
        GroupsetInfo g = a.groupset.value();
        boolean groupset = e.groupset() == null
                || g != null && !g.mixed() && !a.groupset.conflicting() && e.groupset().equals(g.series());
        boolean speeds = e.speeds() == null || (a.drivetrain.known()
                ? !a.drivetrain.conflicting() && e.speeds().equals(a.drivetrain.value().speeds())
                // the site's field has all gears together: 18 of a known 2x9 model
                : String.valueOf(2 * e.speeds()).equals(in.details().getOrDefault("Pavarų skaičius", "").strip()));
        Integer year = a.modelYear.conflicting() ? null : a.modelYear.value();
        boolean years = e.fromYear() == null || year != null && year >= e.fromYear() && year <= e.toYear();
        return groupset && speeds && years;
    }

    private static boolean changed(ListingInput in) {
        return in.description() != null && CHANGED.matcher(TextNormalizer.normalize(in.description()).plain()).find();
    }
}
