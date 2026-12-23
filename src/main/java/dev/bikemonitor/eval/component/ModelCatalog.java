package dev.bikemonitor.eval.component;

import dev.bikemonitor.eval.text.NormalizedText;

import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Canonical model names, so that "Aspre 2", "aspre2" and "ASPRE 2" are the same model. Extend as needed. */
public final class ModelCatalog {

    public record Model(String brand, String name) {
    }

    public record Hit(Model model, int start, int end) {
    }

    private record Entry(Model model, Pattern pattern) {
    }

    private static Entry e(String brand, String name, String regex) {
        return new Entry(new Model(brand, name), Pattern.compile("(?<![a-z0-9])(?:" + regex + ")"));
    }

    private static final List<Entry> ENTRIES = List.of(
            e("Romet", "Aspre 2", "aspre\\s*2(?![0-9])"),
            e("Romet", "Boreas 1", "boreas\\s*1(?![0-9])"),
            e("Cube", "Nuroad Pro", "nuroad\\s*pro(?![a-z0-9])"),
            e("Scott", "Speedster Gravel 30", "speedster\\s*gravel\\s*30(?![0-9])"),
            e("Kross", "Esker 2.0", "esker\\s*2(?:[.,]0)?(?![0-9])"));

    /**
     * Model families for price comparison, all versions together. Sellers' misspellings included. The gravel and
     * the road Speedster and Addict are not separated, because sellers leave the word out. The Speedster CX is an
     * older cyclocross bike.
     */
    private static final List<Entry> FAMILIES = List.of(
            f("Cube", "Nuroad", "nuroad"),
            f("Cube", "Cross Race", "cross\\s*race"),
            f("Cannondale", "Topstone", "topstone"),
            f("Merida", "Silex", "silex"),
            f("Canyon", "Grizl", "grizl|girzl|grzil"),
            f("Canyon", "Grail", "grail|gril(?![a-z])"),
            f("Canyon", "Inflite", "infl[ai]te"),
            f("Canyon", "Endurace", "enduran?ce"),
            f("Scott", "Speedster", "^(?!.*speedster\\s*cx).*speedster"),
            f("Scott", "Addict", "add?ict?(?![a-z0-9])"),
            f("Specialized", "Diverge", "diverge"),
            f("Specialized", "Crux", "crux"),
            f("Trek", "Checkpoint", "che(?:ck|k|c)point"),
            f("Trek", "Domane", "domane"),
            f("Giant", "Revolt", "revolt"),
            f("Rose", "Backroad", "bac?k?road|blackroad"),
            f("Rose", "Blend", "blend"),
            f("Bergamont", "Grandurance", "gran\\s?durance"),
            f("Ridley", "Kanzo", "kanz[ou]"),
            f("Kross", "Esker", "e[sc]ker"),
            f("White", "GX", "gx"),
            f("Kona", "Rove", "rove"),
            f("Orbea", "Terra", "terra"),
            f("Triban", "GRVL", "grvl?|gravel"),
            f("Stevens", "Prestige", "prestige"),
            f("Stevens", "Supreme", "supreme"),
            f("Stevens", "Gavere", "gavere"),
            f("KTM", "X-Strada", "x[\\s-]?strada"),
            f("Romet", "Aspre", "aspre"),
            f("BMC", "URS", "urs"));

    private static Entry f(String brand, String name, String regex) {
        return new Entry(new Model(brand, name), Pattern.compile("(?<![a-z0-9])(?:" + regex + ")"));
    }

    private ModelCatalog() {
    }

    /** "Cube Nuroad" for any Nuroad. The text must name both the brand and the model. */
    public static Optional<String> family(NormalizedText names) {
        return FAMILIES.stream()
                .filter(e -> names.plain().contains(e.model.brand().toLowerCase(Locale.ROOT)))
                .filter(e -> e.pattern.matcher(names.plain()).find())
                .map(e -> e.model.brand() + " " + e.model.name())
                .findFirst();
    }

    /** Families that also have road bikes, or whose name means something else too ("GX" is a SRAM groupset). */
    private static final Set<String> NOT_ONLY_GRAVEL = Set.of("Endurace", "Speedster", "Addict", "Domane", "Supreme", "GX");

    /** True when the normalized text names the brand and a model that is always a gravel or cyclocross bike. */
    public static boolean isGravelModel(String plainText) {
        return FAMILIES.stream()
                .filter(e -> !NOT_ONLY_GRAVEL.contains(e.model.name()))
                .filter(e -> plainText.contains(e.model.brand().toLowerCase(Locale.ROOT)))
                .anyMatch(e -> e.pattern.matcher(plainText).find());
    }

    /** brandName may be null; when given, only models of that brand are considered. */
    public static Optional<Hit> find(NormalizedText text, String brandName) {
        for (Entry entry : ENTRIES) {
            if (brandName != null && !entry.model.brand().equalsIgnoreCase(brandName)) {
                continue;
            }
            Matcher m = entry.pattern.matcher(text.plain());
            if (m.find()) {
                return Optional.of(new Hit(entry.model, m.start(), m.end()));
            }
        }
        return Optional.empty();
    }
}
