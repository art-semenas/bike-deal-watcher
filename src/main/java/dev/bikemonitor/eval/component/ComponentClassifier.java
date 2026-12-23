package dev.bikemonitor.eval.component;

import dev.bikemonitor.eval.text.NormalizedText;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Maps groupset names to the comparative levels from the scoring spec (0 lowest, 4 highest).
 * The reference lives in code, the LLM never assigns levels. Specific names are checked before general ones
 * (Apex XPLR before Apex, GRX Di2 before GRX), and a matched part of the text is not matched again.
 */
public final class ComponentClassifier {

    private enum Context { NONE, SHIMANO, SRAM, SHIMANO_OR_GRX, SHIMANO_OR_LINKGLIDE, SRAM_OR_DRIVETRAIN, SHIMANO_NEAR }

    private record Entry(String brand, String series, String model, Integer level, Pattern pattern, Context context) {
    }

    private record Found(Entry entry, int start, int end) {
    }

    private static Entry e(String brand, String series, String model, Integer level, String regex, Context context) {
        return new Entry(brand, series, model, level, Pattern.compile("(?<![a-z0-9])(?<![0-9][.,])(?:" + regex + ")"), context);
    }

    private static final Context N = Context.NONE;

    /** Order matters: first match wins and consumes its text. */
    private static final List<Entry> ENTRIES = List.of(
            // Shimano GRX
            e("Shimano", "GRX", "GRX Di2", 4, "grx[\\s-]*di2(?![a-z0-9])", N),
            e("Shimano", "GRX", "GRX RX820", 3, "(?:grx[\\s-]*)?rx[\\s-]?820(?![0-9])", Context.SHIMANO_OR_GRX),
            e("Shimano", "GRX", "GRX RX810", null, "(?:grx[\\s-]*)?rx[\\s-]?810(?![0-9])", Context.SHIMANO_OR_GRX),
            e("Shimano", "GRX", "GRX RX610", 2, "(?:grx[\\s-]*)?rx[\\s-]?610(?![0-9])", Context.SHIMANO_OR_GRX),
            e("Shimano", "GRX", "GRX RX600", 2, "(?:grx[\\s-]*)?rx[\\s-]?600(?![0-9])", Context.SHIMANO_OR_GRX),
            e("Shimano", "GRX", "GRX RX400", 1, "(?:grx[\\s-]*)?rx[\\s-]?400(?![0-9])", Context.SHIMANO_OR_GRX),
            e("Shimano", "GRX", null, null, "grx(?![a-z])", N),
            // Shimano road and mountain
            e("Shimano", "Dura-Ace", "Dura-Ace", 4, "dura[\\s-]?ace(?![a-z0-9])", N),
            e("Shimano", "Ultegra", "Ultegra", 3, "ultegra(?![a-z0-9])", N),
            e("Shimano", "105", "105", 2, "105(?:\\s*(?:r7\\d{3}|r8\\d{3}|di2))?(?![0-9])", Context.SHIMANO_NEAR),
            e("Shimano", "Tiagra", "Tiagra", 1, "tiagra(?![a-z0-9])", N),
            e("Shimano", "Sora", "Sora", 0, "sora(?![a-z0-9])", N),
            e("Shimano", "Claris", "Claris", 0, "claris(?![a-z0-9])", N),
            e("Shimano", "XTR", "XTR", 4, "xtr(?![a-z0-9])", Context.SHIMANO),
            e("Shimano", "XT", "Deore XT", 3, "deore[\\s-]*xt(?![a-z0-9])", N),
            e("Shimano", "XT", "XT", 3, "xt(?![a-z0-9])", Context.SHIMANO),
            e("Shimano", "SLX", "SLX", 3, "slx(?![a-z0-9])", Context.SHIMANO),
            e("Shimano", "Deore", "Deore", 2, "deore(?![a-z0-9])", N),
            e("Shimano", "CUES", "CUES", 1, "cues(?![a-z0-9])", Context.SHIMANO_OR_LINKGLIDE),
            e("Shimano", "Alivio", "Alivio", 1, "alivio(?![a-z0-9])", N),
            e("Shimano", "Acera", "Acera", 0, "acera(?![a-z0-9])", N),
            e("Shimano", "Altus", "Altus", 0, "altus(?![a-z0-9])", N),
            e("Shimano", "Tourney", "Tourney", 0, "tourney(?![a-z0-9])", N),
            e("Shimano", "Essa", "Essa", 0, "essa(?![a-z0-9])", Context.SHIMANO),
            // SRAM
            e("SRAM", "Apex XPLR", "Apex XPLR", 2, "apex[\\s-]*(?:1[\\s-]*)?xplr(?![a-z0-9])", N),
            e("SRAM", "Red", "Red", 4, "sram[\\s/-]*red(?![a-z0-9])", N),
            e("SRAM", "Apex", "Apex", 1, "apex(?:[\\s-]*1)?(?![a-z0-9])", Context.SRAM_OR_DRIVETRAIN),
            e("SRAM", "Rival", "Rival", 2, "rival(?![a-z0-9])", Context.SRAM),
            e("SRAM", "Force", "Force", 3, "force(?![a-z0-9])", Context.SRAM),
            e("SRAM", "GX", "GX", 2, "gx(?![a-z0-9])", Context.SRAM),
            e("SRAM", "NX", "NX", 1, "nx(?![a-z0-9])", Context.SRAM),
            e("SRAM", "SX", "SX", 0, "sx(?![a-z0-9])", Context.SRAM),
            e("SRAM", "X0", "X0", 3, "x0(?![a-z0-9])", Context.SRAM),
            e("SRAM", "XX", "XX", 4, "xx1?(?![a-z0-9])", Context.SRAM));

    private static final Pattern SHIMANO = Pattern.compile("(?<![a-z])shimano");
    private static final Pattern SRAM = Pattern.compile("(?<![a-z])sram");
    private static final Pattern GRX = Pattern.compile("(?<![a-z])grx");
    private static final Pattern LINKGLIDE = Pattern.compile("linkglide");
    private static final Pattern SRAM_HINT = Pattern.compile("xplr|(?<![a-z])axs|(?<![\\d])(?<![\\d][.,])1\\s*x\\s*1[0-2](?![\\d])(?![.,][\\d])");
    private static final Pattern UNIT_AFTER = Pattern.compile("^\\s*(?:cm|mm|km|kg|g|eur|psi|nm|w|v|a)(?![a-z])|^\\s*(?:\u20ac)");
    private static final Pattern PART_WORDS = Pattern.compile("manet|shifter|lever|rankenel|rankenos");

    private ComponentClassifier() {
    }

    public static GroupsetInfo classify(NormalizedText t) {
        String s = t.plain();
        boolean[] used = new boolean[s.length()];
        List<Found> found = new ArrayList<>();

        for (Entry entry : ENTRIES) {
            Matcher m = entry.pattern.matcher(s);
            while (m.find()) {
                if (overlaps(used, m.start(), m.end())) {
                    continue;
                }
                if (!contextOk(entry, s, m.start(), m.end())) {
                    continue;
                }
                for (int i = m.start(); i < m.end(); i++) {
                    used[i] = true;
                }
                found.add(new Found(entry, m.start(), m.end()));
            }
        }
        if (found.isEmpty()) {
            return GroupsetInfo.unknown();
        }
        found.sort(Comparator.comparingInt(Found::start));

        Entry first = found.get(0).entry;
        String brand = first.brand;
        String series = first.series;
        String model = null;
        Integer min = null;
        Integer max = null;
        boolean mixed = false;
        boolean partial = false;
        Map<String, Integer> mentions = new LinkedHashMap<>();
        List<String> evidence = new ArrayList<>();

        for (Found f : found) {
            mentions.merge(f.entry.brand + " " + f.entry.series, 1, Integer::sum);
            Integer lo = f.entry.level != null ? f.entry.level : seriesMin(f.entry.series);
            Integer hi = f.entry.level != null ? f.entry.level : seriesMax(f.entry.series);
            if (lo != null) {
                min = min == null ? lo : Math.min(min, lo);
                max = max == null ? hi : Math.max(max, hi);
            }
            if (!f.entry.series.equals(series)) {
                mixed = true;
            }
            if (model == null && f.entry.model != null && f.entry.series.equals(series)) {
                model = f.entry.model;
            }
            if (f.entry.series.equals("GRX") && partWordNear(s, f.start, f.end)) {
                partial = true;
            }
            evidence.add(t.snippet(f.start, f.end, 10));
        }
        if (mixed) {
            model = null;
        }
        // a stable sort: groupsets mentioned equally often stay in the order of the text
        List<String> mentioned = mentions.entrySet().stream()
                .sorted(Map.Entry.<String, Integer>comparingByValue().reversed()).map(Map.Entry::getKey).toList();
        return new GroupsetInfo(brand, series, model, min, max, false, mixed, partial, mentioned, evidence);
    }

    /**
     * Narrows a generic GRX mention with what is known about the drivetrain. This is an inference and is
     * marked as such: GRX with 10 speeds is read as RX400, GRX with 12 speeds as RX610 or RX820.
     */
    public static GroupsetInfo infer(GroupsetInfo g, Drivetrain dt) {
        if (g == null || !g.isKnown() || dt == null || dt.speeds() == null) {
            return g;
        }
        if (!"GRX".equals(g.series()) || g.model() != null || g.mixed()) {
            return g;
        }
        if (dt.speeds() == 10) {
            return new GroupsetInfo(g.brand(), g.series(), "GRX RX400", 1, 1, true, false, g.partial(),
                    g.mentioned(), g.evidence());
        }
        if (dt.speeds() == 12) {
            return new GroupsetInfo(g.brand(), g.series(), null, 2, 3, true, false, g.partial(),
                    g.mentioned(), g.evidence());
        }
        return g;
    }

    private static Integer seriesMin(String series) {
        return "GRX".equals(series) ? Integer.valueOf(1) : null;
    }

    private static Integer seriesMax(String series) {
        return "GRX".equals(series) ? Integer.valueOf(4) : null;
    }

    private static boolean partWordNear(String s, int start, int end) {
        String window = s.substring(Math.max(0, start - 30), Math.min(s.length(), end + 30));
        return PART_WORDS.matcher(window).find();
    }

    private static boolean overlaps(boolean[] used, int start, int end) {
        for (int i = start; i < end; i++) {
            if (used[i]) {
                return true;
            }
        }
        return false;
    }

    private static boolean contextOk(Entry entry, String s, int start, int end) {
        switch (entry.context) {
            case NONE:
                return true;
            case SHIMANO:
                return SHIMANO.matcher(s).find();
            case SRAM:
                return SRAM.matcher(s).find();
            case SHIMANO_OR_GRX:
                return SHIMANO.matcher(s).find() || GRX.matcher(s).find();
            case SHIMANO_OR_LINKGLIDE:
                return SHIMANO.matcher(s).find() || LINKGLIDE.matcher(s).find();
            case SRAM_OR_DRIVETRAIN:
                return SRAM.matcher(s).find() || SRAM_HINT.matcher(s).find();
            case SHIMANO_NEAR:
                if (UNIT_AFTER.matcher(s.substring(end, Math.min(s.length(), end + 6))).find()) {
                    return false;
                }
                String matched = s.substring(start, end);
                if (matched.length() > 3) {
                    return true; // has a model suffix such as r7000 or di2
                }
                String window = s.substring(Math.max(0, start - 30), Math.min(s.length(), end + 30));
                return SHIMANO.matcher(window).find();
            default:
                return false;
        }
    }
}
