package dev.bikemonitor.eval.component;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Brakes a model leaves the factory with, read from factory-brakes.csv, for ads that name the model but not the brakes.
 * A line belongs there only when every version it covers has the same kind of brakes. What tells the versions apart
 * goes into the other columns, and the ad must then state it: groupset, rear speeds, years, or "disc" for a model that
 * also has a rim brake version. A model that cannot be told apart is left out, and so is one without a good source: a
 * wrong "mechanical" silently hides a good bike.
 *
 * Left out on purpose: Giant Revolt 2, Stevens Gavere, Kross Esker 4.0, Romet Aspre 2, Cube Nuroad One and Scott
 * Speedster Gravel 40 changed brakes between years. White GX and Serious Gravix have no maker's specification.
 */
public final class FactoryBrakeCatalog {

    /** CABLE_HYDRAULIC: a hydraulic caliper pulled by a cable, such as TRP HY/RD. Sellers call it either of the two. */
    public enum Brakes {
        HYDRAULIC, MECHANICAL, CABLE_HYDRAULIC
    }

    /** groupset, speeds and the years are null when they do not matter. Years are inclusive. */
    public record Entry(String brand, String model, List<String> without, String groupset, Integer speeds,
                        Integer fromYear, Integer toYear, boolean discOnly, Brakes brakes) {

        /** names: the title and the maker and model fields as plain text. */
        public boolean isNamedIn(String names) {
            return names.contains(brand.toLowerCase(Locale.ROOT)) && words(brand).matcher(names).find() && words(model).matcher(names).find()
                    && without.stream().noneMatch(w -> words(w).matcher(names).find());
        }

        /** "gran durance 4" also stands for "Grandurance 4" and "gran-durance4", but not for "Grandurance 40". */
        private static Pattern words(String value) {
            return Pattern.compile("(?<![a-z0-9])" + value.toLowerCase(Locale.ROOT).replace(" ", "[\\s-]*")
                    + "(?![a-z0-9]|[.,][0-9])");
        }
    }

    private static final String FILE = "factory-brakes.csv";
    private static final String HEADER =
            "brand,model,without,groupset,speeds,from_year,to_year,disc_only,brakes,note,source";
    private static final Pattern WORDS = Pattern.compile("[a-z0-9]+(?: [a-z0-9]+)*");
    /** As ComponentClassifier names them: another spelling would never match. */
    private static final Set<String> GROUPSETS = Set.of("Claris", "Sora", "Tiagra", "105", "GRX", "CUES", "Apex", "Rival");

    private static final Map<String, Brakes> BRAKES = Map.of("hydraulic", Brakes.HYDRAULIC,
            "mechanical", Brakes.MECHANICAL, "cable-hydraulic", Brakes.CABLE_HYDRAULIC);

    private static final List<Entry> ENTRIES = parse(read());

    private FactoryBrakeCatalog() {
    }

    public static List<Entry> all() {
        return ENTRIES;
    }

    private static String read() {
        try (InputStream in = FactoryBrakeCatalog.class.getResourceAsStream("/" + FILE)) {
            if (in == null) {
                throw new IllegalStateException(FILE + " is missing");
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** As with the frame sizes, a line that cannot be right stops the start of the app. */
    static List<Entry> parse(String csv) {
        List<String> lines = csv.replace("\uFEFF", "").lines().toList(); // Excel may add the mark at the start
        if (lines.isEmpty() || !lines.get(0).strip().equals(HEADER)) {
            throw new IllegalStateException(FILE + ": the first line must be " + HEADER);
        }
        List<Entry> entries = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (int i = 1; i < lines.size(); i++) {
            String line = lines.get(i);
            if (line.replace(",", "").isBlank()) {
                continue;
            }
            try {
                Entry e = entry(line.split(",", -1));
                entries.add(e);
                if (!seen.add(e.brand + "," + e.model + "," + e.groupset + "," + e.speeds + "," + e.fromYear)) {
                    throw new IllegalArgumentException("this version of this model is already listed");
                }
            } catch (IllegalArgumentException e) {
                throw new IllegalStateException(FILE + ", line " + (i + 1) + ": " + e.getMessage() + ": " + line, e);
            }
        }
        return List.copyOf(entries);
    }

    private static Entry entry(String[] v) {
        require(v.length == 11, "11 values are needed, without commas inside a value");
        for (int i = 0; i < v.length; i++) {
            v[i] = v[i].strip();
        }
        require(!v[0].isEmpty(), "the brand is missing");
        require(WORDS.matcher(v[1]).matches(), "the model must be small letters and numbers with single spaces");
        require(v[2].isEmpty() || WORDS.matcher(v[2]).matches(), "without must be small letters and numbers");
        require(v[3].isEmpty() || GROUPSETS.contains(v[3]), "the groupset must be one of " + GROUPSETS.stream().sorted().toList());
        Integer speeds = number(v[4]);
        Integer from = number(v[5]);
        Integer to = number(v[6]);
        require(speeds == null || speeds >= 7 && speeds <= 13, "speeds must be the rear gears, 7-13");
        require((from == null) == (to == null), "both years are needed, or none");
        require(from == null || from >= 2010 && from <= to && to <= 2040, "the years must be 2010-2040 and the earlier one first");
        require(v[7].isEmpty() || v[7].equals("yes"), "disc_only must be yes or empty");
        require(BRAKES.containsKey(v[8]), "brakes must be one of " + BRAKES.keySet().stream().sorted().toList());
        require(!v[10].isEmpty(), "the source is missing");
        return new Entry(v[0], v[1], v[2].isEmpty() ? List.of() : List.of(v[2].split(" ")), v[3].isEmpty() ? null : v[3],
                speeds, from, to, !v[7].isEmpty(), BRAKES.get(v[8]));
    }

    private static Integer number(String value) {
        try {
            return value.isEmpty() ? null : Integer.valueOf(value);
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
