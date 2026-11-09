package dev.bikemonitor.eval.component;

import dev.bikemonitor.eval.text.NormalizedText;
import dev.bikemonitor.eval.text.TextNormalizer;

import java.util.List;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Brand names and their liquidity tier (section 5 of the scoring spec). Edit the lists to tune. */
public final class BrandCatalog {

    private record Entry(String name, BrandTier tier, Pattern pattern, boolean weak) {
    }

    private static Entry e(String name, BrandTier tier, String regex, boolean weak) {
        return new Entry(name, tier, Pattern.compile("(?<![a-z0-9])(?:" + regex + ")(?![a-z0-9])"), weak);
    }

    /** weak brands are common words or very short, so they are not searched for in long descriptions. */
    private static final List<Entry> ENTRIES = List.of(
            e("Specialized", BrandTier.TOP, "specialized", false),
            e("Cannondale", BrandTier.TOP, "cannondale", false),
            e("Trek", BrandTier.TOP, "trek", false),
            e("Canyon", BrandTier.TOP, "canyon", false),
            e("Giant", BrandTier.TOP, "giant", false),
            e("Orbea", BrandTier.TOP, "orbea", false),
            e("Scott", BrandTier.TOP, "scott", false),
            e("Cube", BrandTier.TOP, "cube", false),
            e("Merida", BrandTier.TOP, "merida", false),
            e("Kross", BrandTier.MID, "kross", false),
            e("Romet", BrandTier.MID, "romet", false),
            e("Ridley", BrandTier.MID, "ridley", false),
            e("Focus", BrandTier.MID, "focus", true),
            e("GT", BrandTier.MID, "gt", true),
            e("Companion", BrandTier.LOW, "companion", false));

    private BrandCatalog() {
    }

    /** The brand named in a "manufacturer" field. An unlisted manufacturer is kept with tier UNKNOWN. */
    public static Optional<Brand> fromManufacturer(String field) {
        if (field == null || field.isBlank()) {
            return Optional.empty();
        }
        String plain = TextNormalizer.normalize(field).plain();
        for (Entry entry : ENTRIES) {
            if (entry.pattern.matcher(plain).find()) {
                return Optional.of(new Brand(entry.name, entry.tier));
            }
        }
        String lowered = plain.strip();
        if (lowered.equals("kita") || lowered.equals("other") || lowered.equals("nenurodyta")) {
            return Optional.empty();
        }
        return Optional.of(new Brand(field.strip(), BrandTier.UNKNOWN));
    }

    /** Finds the earliest listed brand in the text. strict skips weak (ambiguous) brands. */
    public static Optional<Hit> find(NormalizedText text, boolean strict) {
        Hit best = null;
        for (Entry entry : ENTRIES) {
            if (strict && entry.weak) {
                continue;
            }
            Matcher m = entry.pattern.matcher(text.plain());
            if (m.find() && (best == null || m.start() < best.start)) {
                best = new Hit(new Brand(entry.name, entry.tier), m.start(), m.end());
            }
        }
        return Optional.ofNullable(best);
    }

    public record Hit(Brand brand, int start, int end) {
    }
}
