package dev.bikemonitor.eval.component;

import dev.bikemonitor.eval.text.NormalizedText;
import dev.bikemonitor.eval.text.TextNormalizer;

import java.util.List;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Brand names and their liquidity tier (section 5 of the scoring spec). Edit the lists to tune. Brands with tier UNKNOWN
 * get no points for the brand: they are listed for their size charts, or to notice that the seller chose a wrong maker.
 */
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
            e("Trek", BrandTier.TOP, "trek(?!\\s+diamant)", false),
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
            e("Companion", BrandTier.LOW, "companion", false),
            e("Bergamont", BrandTier.UNKNOWN, "bergamont", false),
            e("Bianchi", BrandTier.UNKNOWN, "bianchi", false),
            e("BMC", BrandTier.UNKNOWN, "bmc", false),
            e("Corratec", BrandTier.UNKNOWN, "corratec", false),
            e("CTM", BrandTier.UNKNOWN, "ctm", false),
            e("Kellys", BrandTier.UNKNOWN, "kellys", false),
            e("KTM", BrandTier.UNKNOWN, "ktm", false),
            e("Lapierre", BrandTier.UNKNOWN, "lapierre", false),
            e("Megamo", BrandTier.UNKNOWN, "megamo", false),
            e("Niner", BrandTier.UNKNOWN, "niner", false),
            e("Triban", BrandTier.UNKNOWN, "triban", false),
            // no size chart for these
            e("Boardman", BrandTier.UNKNOWN, "boardman", false),
            e("Bulls", BrandTier.UNKNOWN, "bulls", false),
            e("Fuji", BrandTier.UNKNOWN, "fuji", false),
            e("Gekko", BrandTier.UNKNOWN, "gekko", false),
            e("Kona", BrandTier.UNKNOWN, "kona", false),
            e("Mondraker", BrandTier.UNKNOWN, "mondraker", false),
            e("Stevens", BrandTier.UNKNOWN, "stevens", false),
            e("Whyte", BrandTier.UNKNOWN, "whyte", false),
            e("Superior", BrandTier.UNKNOWN, "superior", true),
            e("BH", BrandTier.UNKNOWN, "bh", true),
            e("Diamant", BrandTier.UNKNOWN, "diamant", true),
            e("Ghost", BrandTier.UNKNOWN, "ghost", true),
            e("Marin", BrandTier.UNKNOWN, "marin", true),
            e("Rondo", BrandTier.UNKNOWN, "rondo", true),
            e("Rose", BrandTier.UNKNOWN, "rose(?!\\s+gold)", true),
            // also a colour: only as the whole "manufacturer" field or before a model name
            e("White", BrandTier.UNKNOWN, "^white$|white(?=\\s+(?:gx|riche))", true));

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
