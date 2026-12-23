package dev.bikemonitor.eval.component;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

/**
 * Rider height ranges per brand and frame size, for gravel frames, read from frame-sizes.csv. That file has one line per
 * size and chart, with the model and the source. The model is only a note: the rules use every chart of the brand.
 *
 * The ranges are approximate: charts for the same bike differ by a few cm between sources, model lines and years, so
 * callers must treat a near miss as "check it", not as a reject.
 *
 * GT is left out on purpose: its charts contradict each other. No chart was found for Stevens, Bulls, Superior, Fuji,
 * Kona, Gekko, Mondraker and Whyte.
 */
public final class FrameSizeCatalog {

    /** label or cm is null when the brand does not use that kind of size. Heights are in cm, inclusive. */
    public record Size(String brand, String label, Integer cm, int minHeight, int maxHeight) {
    }

    private static final String FILE = "frame-sizes.csv";
    private static final String HEADER = "brand,model,label,cm,min_height,max_height,note,source";
    private static final Set<String> LABELS = Set.of("XXS", "XS", "S", "S/M", "M", "M/L", "L", "XL", "XXL");

    private static final List<Size> SIZES = parse(read());

    private FrameSizeCatalog() {
    }

    public static List<Size> all() {
        return SIZES;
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

    private static String read() {
        try (InputStream in = FrameSizeCatalog.class.getResourceAsStream("/" + FILE)) {
            if (in == null) {
                throw new IllegalStateException(FILE + " is missing");
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** A line that cannot be right stops the start of the app: a silently wrong size would hide good bikes. */
    static List<Size> parse(String csv) {
        List<String> lines = csv.replace("\uFEFF", "").lines().toList(); // Excel may add the mark at the start
        if (lines.isEmpty() || !lines.get(0).strip().equals(HEADER)) {
            throw new IllegalStateException(FILE + ": the first line must be " + HEADER);
        }
        List<Size> sizes = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (int i = 1; i < lines.size(); i++) {
            String line = lines.get(i);
            if (line.replace(",", "").isBlank()) {
                continue;
            }
            try {
                String[] v = line.split(",", -1);
                sizes.add(size(v));
                if (!seen.add(String.join(",", v[0].strip(), v[1].strip(), v[2].strip(), v[3].strip()))) {
                    throw new IllegalArgumentException("this size of this model is already listed");
                }
            } catch (IllegalArgumentException e) {
                throw new IllegalStateException(FILE + ", line " + (i + 1) + ": " + e.getMessage() + ": " + line, e);
            }
        }
        return List.copyOf(sizes);
    }

    private static Size size(String[] v) {
        require(v.length == 8, "8 values are needed, without commas inside a value");
        String brand = v[0].strip();
        String label = v[2].isBlank() ? null : v[2].strip();
        Integer cm = v[3].isBlank() ? null : number(v[3]);
        int min = number(v[4]);
        int max = number(v[5]);
        require(!brand.isEmpty(), "the brand is missing");
        require(label != null || cm != null, "label or cm is needed");
        require(label == null || LABELS.contains(label), "the label must be one of " + LABELS.stream().sorted().toList());
        require(cm == null || cm >= 40 && cm <= 70, "cm must be 40-70");
        require(min >= 130 && min < max && max <= 220, "the heights must be 130-220 and the smaller one first");
        require(!v[7].isBlank(), "the source is missing");
        return new Size(brand, label, cm, min, max);
    }

    private static int number(String value) {
        try {
            return Integer.parseInt(value.strip());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("\"" + value + "\" is not a whole number");
        }
    }

    private static void require(boolean ok, String message) {
        if (!ok) {
            throw new IllegalArgumentException(message);
        }
    }
}
