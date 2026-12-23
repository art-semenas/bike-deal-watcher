package dev.bikemonitor.eval.component;

import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * Rider height ranges per brand and frame size, for gravel frames. Collected on 2026-12-22 and 2026-12-23 and
 * approximate: charts for the same bike differ by a few cm between sources, model lines and years, so callers must
 * treat a near miss as "check it", not as a reject. A size can be listed more than once, one entry per chart.
 *
 * Sources: the maker's own table for Merida, Rose (rosebikes.com), CTM (ctm.sk), Corratec (corratec.com), Marin and
 * Triban (decathlon.com); the maker's ranges as listed by bikeinsights.com for Trek letters, Megamo, White, Triban
 * and CTM 2026; 99spokes.com for Ghost and Diamant; centrumrowerowe.pl for Romet, Kross and Rondo; pedali.de for
 * Bergamont; jensonusa.com for Niner; sportano.lt for Kellys; bike-room.com gravel size guides for all others.
 * GT is left out on purpose: its charts contradict each other. No chart was found for Stevens, Bulls, Superior,
 * Fuji, Kona, Gekko, Mondraker and Whyte.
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
            size("Romet", "XL", 58, 188, 198),

            // Checkpoint from Gen 3 on has letters: the maker's chart, then the one for the same frames in cm (L is 58)
            size("Trek", "XS", null, 143, 158),
            size("Trek", "S", null, 158, 164),
            size("Trek", "M", null, 164, 177),
            size("Trek", "M/L", null, 177, 188),
            size("Trek", "L", null, 188, 194),
            size("Trek", "XL", null, 194, 203),
            size("Trek", "L", null, 181, 189),
            size("Trek", "XL", null, 188, 196),

            // Jakar
            size("Megamo", "XS", null, 150, 160),
            size("Megamo", "S", null, 160, 170),
            size("Megamo", "M", null, 170, 180),
            size("Megamo", "L", null, 180, 190),
            size("Megamo", "XL", null, 190, 210),

            // GRVL 520, then GRVL 120 and RC 120
            size("Triban", "XS", null, 154, 165),
            size("Triban", "S", null, 165, 173),
            size("Triban", "M", null, 173, 180),
            size("Triban", "L", null, 180, 188),
            size("Triban", "XL", null, 188, 200),
            size("Triban", "XS", null, 155, 165),
            size("Triban", "S", null, 165, 173),
            size("Triban", "M", null, 173, 182),
            size("Triban", "L", null, 182, 190),
            size("Triban", "XL", null, 190, 200),

            // GX Lite, then GX Pro: the same letter is almost a size apart
            size("White", "S", 48, 160, 170),
            size("White", "M", 51, 170, 180),
            size("White", "L", 56, 180, 190),
            size("White", "XL", 58, 190, 200),
            size("White", "S", null, 170, 177),
            size("White", "M", null, 175, 182),
            size("White", "L", null, 180, 187),

            // Road Rage
            size("Ghost", "XS", null, 154, 165),
            size("Ghost", "S", null, 160, 171),
            size("Ghost", "M", null, 169, 180),
            size("Ghost", "L", null, 178, 189),
            size("Ghost", "XL", null, 187, 198),

            // 137 and Nhoma, two generations
            size("Diamant", "S", null, 152, 168),
            size("Diamant", "M", null, 163, 178),
            size("Diamant", "L", null, 173, 188),
            size("Diamant", "XL", null, 183, 198),
            size("Diamant", "S", null, 157, 173),
            size("Diamant", "M", null, 168, 180),
            size("Diamant", "L", null, 178, 191),

            // Grandurance
            size("Bergamont", "S", 49, 156, 167),
            size("Bergamont", "M", 52, 163, 174),
            size("Bergamont", "L", 55, 173, 184),
            size("Bergamont", "XL", 58, 181, 193),
            size("Bergamont", "XXL", 61, 190, 203),

            // Gravelator, then X-Strada
            size("KTM", "XS", 49, 150, 164),
            size("KTM", "S", 52, 165, 169),
            size("KTM", "M", 55, 170, 179),
            size("KTM", "L", 57, 180, 187),
            size("KTM", "XL", 59, 187, 194),
            size("KTM", "XS", 49, 159, 167),
            size("KTM", "S", 52, 167, 175),
            size("KTM", "M", 55, 175, 182),
            size("KTM", "L", 57, 182, 189),
            size("KTM", "XL", 59, 189, 197),

            // Backroad AL; in 2024 there was no M/L (M is the Backroad FF, L comes from an inseam of 86-90 cm)
            size("Rose", "XXS", null, 151, 162),
            size("Rose", "XS", null, 162, 167),
            size("Rose", "S", null, 168, 173),
            size("Rose", "M", null, 174, 179),
            size("Rose", "M/L", null, 180, 184),
            size("Rose", "L", null, 185, 191),
            size("Rose", "XL", null, 192, 195),
            size("Rose", "XXL", null, 195, 200),
            size("Rose", "M", null, 174, 181),
            size("Rose", "L", null, 183, 191),

            // URS uses letters, Kaius cm; for the URS two charts of the same shop
            size("BMC", "XS", null, 158, 167),
            size("BMC", "S", null, 166, 172),
            size("BMC", "M", null, 172, 180),
            size("BMC", "L", null, 178, 186),
            size("BMC", "XL", null, 190, 198),
            size("BMC", "S", null, 165, 170),
            size("BMC", "M", null, 168, 178),
            size("BMC", "L", null, 176, 188),
            size("BMC", "XL", null, 188, 198),
            size("BMC", null, 47, 158, 167),
            size("BMC", null, 51, 166, 174),
            size("BMC", null, 54, 172, 180),
            size("BMC", null, 56, 178, 186),
            size("BMC", null, 58, 184, 192),
            size("BMC", null, 61, 190, 198),

            // Koyuk 2024, then 2026
            size("CTM", null, 50, 155, 170),
            size("CTM", null, 52, 165, 175),
            size("CTM", null, 54, 170, 180),
            size("CTM", null, 56, 175, 185),
            size("CTM", null, 58, 180, 195),
            size("CTM", null, 52, 160, 170),
            size("CTM", null, 54, 165, 175),
            size("CTM", null, 56, 175, 185),
            size("CTM", null, 58, 185, 190),
            size("CTM", null, 60, 190, 200),

            // Allroad: alloy, carbon up to 2025, carbon since
            size("Corratec", null, 46, 148, 159),
            size("Corratec", null, 49, 155, 167),
            size("Corratec", null, 52, 163, 179),
            size("Corratec", null, 55, 175, 182),
            size("Corratec", null, 58, 178, 189),
            size("Corratec", null, 61, 185, 197),
            size("Corratec", null, 47, 148, 159),
            size("Corratec", null, 54, 175, 182),
            size("Corratec", null, 56, 178, 189),
            size("Corratec", null, 58, 185, 197),
            size("Corratec", null, 44, 148, 159),
            size("Corratec", null, 46, 155, 167),
            size("Corratec", null, 48, 163, 179),
            size("Corratec", null, 50, 175, 182),
            size("Corratec", null, 52, 178, 189),

            // Gestalt, converted from feet and inches
            size("Marin", null, 50, 152, 160),
            size("Marin", null, 52, 160, 168),
            size("Marin", null, 54, 168, 175),
            size("Marin", null, 56, 175, 183),
            size("Marin", null, 58, 183, 188),
            size("Marin", null, 60, 188, 195),

            // RLT 9; its frames have no letters
            size("Niner", null, 53, 165, 175),
            size("Niner", null, 56, 173, 183),
            size("Niner", null, 59, 180, 191),

            // Ruut
            size("Rondo", "S", null, 165, 173),
            size("Rondo", "M", null, 172, 180),
            size("Rondo", "L", null, 179, 187),
            size("Rondo", "XL", null, 186, 194),

            // Soot
            size("Kellys", "S", null, 160, 175),
            size("Kellys", "M", null, 170, 185),
            size("Kellys", "L", null, 180, 190),
            size("Kellys", "XL", null, 185, 195),

            // GravelX
            size("BH", "XS", null, 150, 168),
            size("BH", "S", null, 158, 176),
            size("BH", "M", null, 173, 183),
            size("BH", "L", null, 182, 188),
            size("BH", "XL", null, 187, 210),

            // Arcadex and Impulso; an estimate of the shop, the maker has no chart
            size("Bianchi", "XS", null, 160, 168),
            size("Bianchi", "S", null, 167, 175),
            size("Bianchi", "M", null, 174, 182),
            size("Bianchi", "L", null, 180, 188),
            size("Bianchi", "XL", null, 186, 198),

            // Crosshill; an estimate of the shop
            size("Lapierre", "XS", null, 153, 162),
            size("Lapierre", "S", null, 162, 171),
            size("Lapierre", "M", null, 171, 181),
            size("Lapierre", "L", null, 181, 189),
            size("Lapierre", "XL", null, 188, 195),
            size("Lapierre", "XXL", null, 194, 200));

    private FrameSizeCatalog() {
    }

    /** One entry per chart, empty when the brand or the size is not listed. */
    public static List<Size> byCm(String brand, int cm) {
        return SIZES.stream()
                .filter(s -> s.brand.equalsIgnoreCase(brand) && s.cm != null && s.cm == cm)
                .toList();
    }

    /** One entry per chart, empty when the brand or the size is not listed. */
    public static List<Size> byLabel(String brand, String label) {
        return SIZES.stream()
                .filter(s -> s.brand.equalsIgnoreCase(brand) && s.label != null && s.label.equalsIgnoreCase(label))
                .toList();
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
