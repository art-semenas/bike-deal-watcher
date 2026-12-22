package dev.bikemonitor.eval.component;

import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * Rider height ranges per brand and frame size, for gravel frames. Collected on 2026-12-22 and approximate:
 * charts for the same bike differ by a few cm between sources, model lines and years, so callers must treat
 * a near miss as "check it", not as a reject.
 *
 * Sources: merida-bikes.com frame size table (Merida); centrumrowerowe.pl (Romet, Kross);
 * bike-room.com gravel size guides (all others). GT is left out on purpose: its charts contradict each other.
 */
public final class FrameSizeCatalog {

    /** label or cm is null when the brand does not use that kind of size. Heights are in cm, inclusive. */
    public record Size(String brand, String label, Integer cm, int minHeight, int maxHeight) {
    }

    private static Size size(String brand, String label, Integer cm, int minHeight, int maxHeight) {
        return new Size(brand, label, cm, minHeight, maxHeight);
    }

    private static final List<Size> SIZES = List.of(
            size("Cube", "XXS", 47, 157, 165),
            size("Cube", "XS", 50, 163, 170),
            size("Cube", "S", 53, 170, 177),
            size("Cube", "M", 56, 176, 184),
            size("Cube", "L", 58, 183, 189),
            size("Cube", "XL", 61, 188, 196),
            size("Cube", "XXL", 64, 195, 203),

            size("Trek", null, 49, 155, 165),
            size("Trek", null, 52, 163, 172),
            size("Trek", null, 54, 170, 178),
            size("Trek", null, 56, 176, 183),
            size("Trek", null, 58, 181, 189),
            size("Trek", null, 61, 188, 196),

            size("Specialized", null, 49, 152, 163),
            size("Specialized", null, 52, 163, 170),
            size("Specialized", null, 54, 170, 178),
            size("Specialized", null, 56, 175, 183),
            size("Specialized", null, 58, 180, 188),
            size("Specialized", null, 61, 188, 196),

            size("Giant", "XS", null, 152, 165),
            size("Giant", "S", null, 159, 171),
            size("Giant", "M", null, 169, 181),
            size("Giant", "M/L", null, 174, 186),
            size("Giant", "L", null, 179, 191),
            size("Giant", "XL", null, 189, 200),

            // "2XS" and "2XL" in the maker's naming; the open ends are closed at 155 and 205
            size("Canyon", "XXS", null, 155, 166),
            size("Canyon", "XS", null, 166, 172),
            size("Canyon", "S", null, 172, 178),
            size("Canyon", "M", null, 178, 184),
            size("Canyon", "L", null, 184, 190),
            size("Canyon", "XL", null, 190, 196),
            size("Canyon", "XXL", null, 196, 205),

            // Speedster Gravel; the Addict Gravel ranges are wider
            size("Scott", "XS", 49, 158, 167),
            size("Scott", "S", 52, 162, 173),
            size("Scott", "M", 54, 170, 178),
            size("Scott", "L", 56, 178, 187),
            size("Scott", "XL", 58, 185, 197),
            size("Scott", "XXL", 61, 192, 205),

            // Topstone: the alloy frame uses letters, the carbon frame uses cm
            size("Cannondale", "XS", null, 152, 165),
            size("Cannondale", "S", null, 162, 175),
            size("Cannondale", "M", null, 170, 185),
            size("Cannondale", "L", null, 180, 193),
            size("Cannondale", "XL", null, 190, 203),
            size("Cannondale", null, 47, 149, 167),
            size("Cannondale", null, 51, 165, 175),
            size("Cannondale", null, 54, 172, 180),
            size("Cannondale", null, 56, 177, 185),
            size("Cannondale", null, 58, 182, 193),
            size("Cannondale", null, 61, 190, 200),

            size("Orbea", "XS", null, 160, 167),
            size("Orbea", "S", null, 167, 173),
            size("Orbea", "M", null, 173, 179),
            size("Orbea", "L", null, 179, 185),
            size("Orbea", "XL", null, 185, 191),
            size("Orbea", "XXL", null, 191, 198),

            // open ends of the maker's table (XS "< 167", XL "> 188") are closed at 155 and 200
            size("Merida", "XS", null, 155, 167),
            size("Merida", "S", null, 165, 177),
            size("Merida", "M", null, 173, 185),
            size("Merida", "L", null, 181, 192),
            size("Merida", "XL", null, 188, 200),

            size("Ridley", "XS", null, 166, 172),
            size("Ridley", "S", null, 172, 178),
            size("Ridley", "M", null, 178, 184),
            size("Ridley", "L", null, 184, 190),
            size("Ridley", "XL", null, 190, 198),

            // sources disagree by almost a full size (bike-components.de: M 176-185, L 186-190), so ranges are merged
            size("Focus", "XS", null, 152, 161),
            size("Focus", "S", null, 161, 175),
            size("Focus", "M", null, 170, 185),
            size("Focus", "L", null, 178, 190),
            size("Focus", "XL", null, 187, 199),

            size("Kross", "XS", null, 160, 168),
            size("Kross", "S", null, 168, 175),
            size("Kross", "M", null, 173, 180),
            size("Kross", "L", null, 178, 185),
            size("Kross", "XL", null, 183, 189),

            // Aspre, Boreas, Nyk
            size("Romet", "S", 52, 162, 172),
            size("Romet", "M", 54, 172, 178),
            size("Romet", "L", 56, 180, 188),
            size("Romet", "XL", 58, 188, 198));

    private FrameSizeCatalog() {
    }

    public static Optional<Size> byCm(String brand, int cm) {
        return SIZES.stream()
                .filter(s -> s.brand.equalsIgnoreCase(brand) && s.cm != null && s.cm == cm)
                .findFirst();
    }

    public static Optional<Size> byLabel(String brand, String label) {
        return SIZES.stream()
                .filter(s -> s.brand.equalsIgnoreCase(brand) && s.label != null && s.label.equalsIgnoreCase(label))
                .findFirst();
    }

    /** True for a listed brand that names its frames by letters only, so a cm value is somebody's measurement. */
    public static boolean usesLettersOnly(String brand) {
        List<Size> own = SIZES.stream().filter(s -> s.brand.equalsIgnoreCase(brand)).toList();
        return !own.isEmpty() && own.stream().allMatch(s -> s.cm == null);
    }

    /** The widest height range this letter covers over all brands; empty for a letter no brand uses. */
    public static Optional<Size> anyBrand(String label) {
        String wanted = label.toUpperCase(Locale.ROOT);
        List<Size> same = SIZES.stream().filter(s -> wanted.equals(s.label)).toList();
        if (same.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(new Size(null, wanted, null,
                same.stream().mapToInt(Size::minHeight).min().getAsInt(),
                same.stream().mapToInt(Size::maxHeight).max().getAsInt()));
    }
}
