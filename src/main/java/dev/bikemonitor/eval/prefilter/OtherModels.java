package dev.bikemonitor.eval.prefilter;

import dev.bikemonitor.eval.attribute.ListingInput;
import dev.bikemonitor.eval.text.NormalizedText;
import dev.bikemonitor.eval.text.TextNormalizer;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Fitness, hybrid and mountain bikes that sellers file under gravel or even call gravel. The model decides,
 * because the seller's wording does not. Only models that are never sold as gravel bikes belong here; when in
 * doubt leave a model out, since a wrong entry silently hides good bikes.
 */
final class OtherModels {

    private record Entry(String brand, Pattern model) {
    }

    private static Entry e(String brand, String model) {
        return new Entry(brand, Pattern.compile("(?<![a-z0-9])(?:" + model + ")(?![a-z])"));
    }

    private static final List<Entry> ENTRIES = List.of(
            // fitness and hybrid, flat handlebar
            e("merida", "speeder"),
            e("specialized", "sirrus"),
            e("scott", "metrix|sub\\s*-?cross"),
            e("trek", "fx|valencia"),
            e("giant", "roam|fast\\s?road"),
            e("cube", "nulane|hyde|sl\\s+road"),
            e("canyon", "pathlite|roadlite"),
            e("ktm", "life\\s?track"),
            e("marin", "dsx"),
            e("bulls", "cross\\s*flyer"),
            e("white", "riche"),
            // mountain
            e("scott", "aspect"),
            e("cube", "reaction|ams|elite\\s+c:?\\s?[0-9]+"),
            e("rockrider", "expl|explore"));

    private OtherModels() {
    }

    /**
     * The model as the seller wrote it. Looks only at the title and the maker and model fields: a description
     * may mention another bike.
     */
    static Optional<String> find(ListingInput in) {
        List<String> fields = new ArrayList<>();
        fields.add(in.title());
        fields.addAll(in.params());
        fields.add(in.details().get("Modelis"));
        fields.removeIf(f -> f == null || f.isBlank());

        // the brand may be in another field than the model
        String everything = TextNormalizer.normalize(
                String.join(" ", fields) + " " + in.details().getOrDefault("Gamintojas", "")).plain();
        for (Entry entry : ENTRIES) {
            if (!everything.contains(entry.brand)) {
                continue;
            }
            for (String field : fields) {
                NormalizedText text = TextNormalizer.normalize(field);
                Matcher m = entry.model.matcher(text.plain());
                if (m.find()) {
                    return Optional.of(text.span(m.start(), m.end()));
                }
            }
        }
        return Optional.empty();
    }
}
