package dev.bikemonitor.eval.attribute;

import dev.bikemonitor.eval.component.Brand;
import dev.bikemonitor.eval.component.BrandCatalog;
import dev.bikemonitor.eval.component.ComponentClassifier;
import dev.bikemonitor.eval.component.DrivetrainParser;
import dev.bikemonitor.eval.component.GroupsetInfo;
import dev.bikemonitor.eval.component.ModelCatalog;
import dev.bikemonitor.eval.text.KeywordRule;
import dev.bikemonitor.eval.text.Keywords;
import dev.bikemonitor.eval.text.NormalizedText;
import dev.bikemonitor.eval.text.TextNormalizer;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads bike attributes from one piece of text (title or description) or from the structured fields of a
 * listing. Nothing is guessed: what is not stated stays unknown. Evidence is always verbatim text.
 */
public final class AttributeExtractor {

    private static final int PAD = 12;

    private static final Pattern W700 = Pattern.compile("(?<![a-z0-9])(?<![0-9][.,])(?:700\\s*c(?![a-z0-9])|700\\s*x\\s*\\d{2})");
    private static final Pattern W650 = Pattern.compile("(?<![a-z0-9])(?<![0-9][.,])650\\s*b(?![a-z0-9])");
    private static final String UNIT = "\\s*(?:\"|coli\\w*|inch|in(?![a-z]))";
    private static final Pattern W275 = Pattern.compile("(?<![0-9])(?<![0-9][.,])27[.,]5(?:" + UNIT + "|er(?![a-z]))");
    private static final Pattern W29 = Pattern.compile("(?<![0-9])(?<![0-9][.,])29(?:" + UNIT + "|er(?![a-z]))");
    private static final Pattern W28 = Pattern.compile("(?<![0-9])(?<![0-9][.,])28" + UNIT);
    private static final Pattern W26 = Pattern.compile("(?<![0-9])(?<![0-9][.,])26" + UNIT);
    private static final Pattern WKIDS = Pattern.compile("(?<![0-9])(?<![0-9][.,])(?:12|14|16|18|20|24)\\s*(?:\"|coli\\w*|inch)");

    private static final Pattern TIRE_700X = Pattern.compile("(?<![a-z0-9])(?<![0-9][.,])700\\s*x\\s*(\\d{2})\\s*c?(?![a-z0-9])");
    private static final Pattern TIRE_ETRTO = Pattern.compile("(?<![0-9])(?<![0-9][.,])(\\d{2})\\s*-\\s*622(?![0-9])");
    private static final Pattern TIRE_MM = Pattern.compile(
            "(?<![0-9])(?<![0-9][.,])(\\d{2})\\s*mm\\s*(?:padang\\w*|tyres?|tires?)");
    private static final Pattern TIRE_AFTER = Pattern.compile("padang\\w*\\s*[:=-]?\\s*(\\d{2})\\s*(?:mm|c)?(?![0-9a-z])");
    private static final Pattern TIRE_C = Pattern.compile("(?<![0-9])(?<![0-9][.,])(2[89]|[3-5]\\d|60)\\s?c(?![a-z0-9])");

    private static final String REM = "rem(?:as|o|u|ai|us|e)";
    private static final String LABELS = "xxs|xs|s/m|s|m/l|m|l|xl|xxl";
    private static final String LABEL = "(" + LABELS + ")";
    private static final String SIZE_WORD = "(?<![a-z0-9])(?:(?:" + REM + "\\s+)?dydis\\w*|dydzio|size|frame(?:\\s*size)?|" + REM + ")";
    private static final Pattern SIZE_CM_A = Pattern.compile(SIZE_WORD
            + "\\s*[:=-]?\\s*(4[4-9]|5\\d|6[0-3])(?:\\s*cm)?(?![0-9])(?![.,][0-9])");
    /** "52 cm remas", "57cm-XL remo dydis". */
    private static final Pattern SIZE_CM_B = Pattern.compile("(?<![0-9])(?<![0-9][.,])(4[4-9]|5\\d|6[0-3])\\s*cm\\s*(?:[(/-]\\s*(?:"
            + LABELS + ")\\s*\\)?\\s*)?(?:" + REM + "|frame|dydz\\w*|size)(?![a-z0-9])");
    /** The number next to the letter: "remas - M (55) dydzio", "dydis XL - 61 cm". */
    private static final Pattern SIZE_CM_C = Pattern.compile(SIZE_WORD + "\\s*[:=-]?\\s*(?:" + LABELS
            + ")\\s*[(/-]\\s*(4[4-9]|5\\d|6[0-3])(?:\\s*cm)?+(?![0-9])(?![.,][0-9])(?!\\s*(?:[/-]\\s*\\d|mm|eur|\u20ac))");
    private static final Pattern SIZE_LABEL_A = Pattern.compile("(?<![a-z0-9])(?:dydis|dydzio|size|frame\\s*size|" + REM
            + ")\\s*[:=-]?\\s*" + LABEL + "(?![a-z0-9])");
    private static final Pattern SIZE_LABEL_B = Pattern.compile("(?<![a-z0-9])" + LABEL
            + "\\s*(?:remo\\s+)?(?:size|dydzio|dydis)(?![a-z0-9])");
    private static final Pattern HEIGHT_A = Pattern.compile(
            "(?<![0-9])(1[5-9]\\d)\\s*-\\s*(1[5-9]\\d)\\s*(?:cm)?\\s*(?:ugi\\w*|height|rider)");
    private static final Pattern HEIGHT_B = Pattern.compile(
            "(?:ugi\\w*|height)\\s*[:=-]?\\s*(?:(?:nuo|apie|mazdaug)\\s*)?~?\\s*(1[5-9]\\d)\\s*(?:-|iki|to)\\s*(1[5-9]\\d)");
    /**
     * A range right after a size word, no height word: "dydis M (169-179)", "tinka ~174-186 cm", "L dydis (180-190cm)",
     * "dydis S rekomenduojamas nuo 165-175cm".
     */
    private static final Pattern HEIGHT_C = Pattern.compile(
            "(?<![a-z0-9])(?:dyd[iz]\\w*|size|" + REM + "|tinka\\w*|tiktu)[\\s:(~+-]*(?:(?:xxs|xs|s|m|l|xl|xxl)(?![a-z0-9]))?"
                    + "[\\s:(~+-]*(?:(?:" + REM + "|tinka|rekomenduojam\\w*|mazdaug|apie|nuo)[\\s:(~+-]*){0,3}"
                    + "(1[5-9]\\d)\\s*-\\s*(1[5-9]\\d)(?![0-9])(?!\\s*(?:mm|eur|e(?![a-z])|\u20ac))");

    private static final String MAT = "(karbonin\\w*|carbon\\w*|aliumin\\w*|alumin\\w*|alloy|alu(?![a-z0-9])|plien\\w*|steel|chromoly|titan\\w*)";
    private static final Pattern FRAME_A = Pattern.compile("(?<![a-z0-9])(?:" + REM + "|frame)(?![a-z0-9])\\s*(?:is|-|:|=)?\\s*" + MAT);
    private static final Pattern FRAME_B = Pattern.compile("(?<![a-z0-9])" + MAT + "\\s+(?:" + REM + "|frame)(?![a-z0-9])");
    private static final String FORK_NOUN = "(?:sak(?:e|es|ei|a)|fork)(?![a-z0-9])";
    private static final Pattern FORK_A = Pattern.compile("(?<![a-z0-9])" + MAT + "\\s+" + FORK_NOUN);
    private static final Pattern FORK_B = Pattern.compile("(?<![a-z0-9])" + FORK_NOUN + "\\s*[:=-]?\\s*" + MAT);

    private static final Pattern YEAR_A = Pattern.compile(
            "(?<![0-9])(?<![0-9][.,])(20[12]\\d)\\s*(?:m\\.?|metu|metai|model\\w*|year)(?![a-z0-9])");
    private static final Pattern YEAR_B = Pattern.compile("(?:model\\w*|metai|metu|year|mod\\.?)\\s*[:\\-]?\\s*(20[12]\\d)(?![0-9])");
    private static final Pattern YEAR_C = Pattern.compile("(?<![0-9/-])(?<![0-9][.,])(20[12]\\d)(?![0-9])(?!\\s*(?:\u20ac|eur))");

    private static final Pattern WEIGHT = Pattern.compile(
            "(?:svoris|weight|sveria|weighs)\\s*[:=-]?\\s*(\\d{1,2}(?:[.,]\\d{1,2})?)\\s*kg");
    /** The brakes of other bikes: "mazesne stabdymo galia, palyginti su hidrauliniais stabdziais". */
    private static final Pattern COMPARED_WITH = Pattern.compile(
            "(?<![a-z])(?:(?:palygint\\w*|lyginant)\\s+su|compared\\s+(?:to|with)|than)\\s+(?:[a-z]+\\s+){0,2}$");
    /** "Priekiniai hidrauliniai diskiniai stabdziai", "hidraulinis priekinis stabdis". */
    private static final Pattern FRONT_BEFORE = Pattern.compile("(?<![a-z])priekin\\w*\\s+(?:(?:diskin|stabd)\\w*\\s+){0,2}$");
    private static final Pattern FRONT_AFTER = Pattern.compile("^\\s+priekin\\w*\\s+(?:diskin\\w*\\s+)?stabd");
    private static final Pattern REAR_BRAKE = Pattern.compile(
            "(?<![a-z])(?:galin\\w*|gale(?![a-z]))[^.,;\\n]{0,30}(?:stabd|hidraul)");
    private static final Pattern REPLACED = Pattern.compile(
            "(?:pakeist\\w*|keist\\w*|nauj\\w*|new)\\s+(?:grandin\\w*|kasete\\w*|kaladel\\w*|padang\\w*|tross\\w*|chain|cassette|pads?|tyres?|tires?)");

    private AttributeExtractor() {
    }

    // ---------------------------------------------------------------- text

    public static BikeAttributes fromText(NormalizedText t, Source src) {
        BikeAttributes a = new BikeAttributes();
        a.bikeType = bikeType(t, src);
        a.brand = brand(t, src);
        a.model = model(t, a.brand.known() ? a.brand.value().name() : null, src);
        a.modelYear = year(t, src);
        a.frameSizeCm = sizeCm(t, src);
        a.sizeLabel = sizeLabel(t, src);
        a.riderHeight = height(t, src);
        a.frameMaterial = material(t, src, FRAME_A, FRAME_B);
        a.forkMaterial = material(t, src, FORK_A, FORK_B);
        a.drivetrain = DrivetrainParser.parse(t, src);
        GroupsetInfo g = ComponentClassifier.classify(t);
        a.groupset = g.isKnown()
                ? Fact.of(g, g.evidence().get(0), src, Confidence.MEDIUM) : Fact.unknown();
        a.brakes = brakes(t, src);
        a.wheelSize = wheel(t, src);
        a.thruAxles = tri(t, Keywords.THRU_AXLE, src);
        a.tireWidthMm = tire(t, src);
        a.condition = condition(t, src);
        a.weightKg = weight(t, src);
        a.hasReceipt = tri(t, Keywords.RECEIPT, src);
        a.hasWarranty = tri(t, Keywords.WARRANTY, src);
        a.negotiable = tri(t, Keywords.NEGOTIABLE, src);
        a.deliveryAvailable = tri(t, Keywords.DELIVERY, src);
        KeywordRule.Hit pedals = Keywords.PEDALS.firstPositive(t);
        if (pedals != null) {
            a.pedalsIncluded = Fact.of(true, snip(t, pedals), src, Confidence.MEDIUM);
        }
        addSignals(a.signals, t, src);
        a.maintenanceEvidence = maintenance(t);
        return a;
    }

    static String snip(NormalizedText t, KeywordRule.Hit h) {
        return t.snippet(h.start(), h.end(), PAD);
    }

    private static Fact<Boolean> tri(NormalizedText t, KeywordRule rule, Source src) {
        KeywordRule.Hit positive = rule.firstPositive(t);
        if (positive != null) {
            return Fact.of(true, snip(t, positive), src, Confidence.MEDIUM);
        }
        for (KeywordRule.Hit h : rule.find(t)) {
            if (h.negated()) {
                return Fact.of(false, snip(t, h), src, Confidence.MEDIUM);
            }
        }
        return Fact.unknown();
    }

    /** The model may stand in between: "Stabdziai: Shimano GRX RX400, hidrauliniai". */
    private static boolean nearBrakeWord(NormalizedText t, KeywordRule.Hit h) {
        String s = t.plain();
        String window = s.substring(Math.max(0, h.start() - 40), Math.min(s.length(), h.end() + 25));
        return window.contains("stabd") || window.contains("brake") || window.contains("disk") || window.contains("disc");
    }

    private static KeywordRule.Hit brakeHit(NormalizedText t, KeywordRule rule) {
        for (KeywordRule.Hit h : rule.find(t)) {
            boolean ofOtherBikes = COMPARED_WITH.matcher(t.plain().substring(Math.max(0, h.start() - 40), h.start())).find();
            if (!h.negated() && !ofOtherBikes && nearBrakeWord(t, h)) {
                return h;
            }
        }
        return null;
    }

    /** Every "hydraulic" is said of the front brake, and the rear brake is not mentioned at all. */
    private static boolean onlyFrontHydraulic(NormalizedText t) {
        String s = t.plain();
        return !REAR_BRAKE.matcher(s).find() && Keywords.HYDRAULIC.find(t).stream()
                .filter(h -> !h.negated() && nearBrakeWord(t, h))
                .allMatch(h -> FRONT_BEFORE.matcher(s.substring(0, h.start())).find()
                        || FRONT_AFTER.matcher(s.substring(h.end())).find());
    }

    static Fact<BrakeType> brakes(NormalizedText t, Source src) {
        KeywordRule.Hit hydModel = Keywords.HYDRAULIC_MODEL.firstPositive(t);
        KeywordRule.Hit mechModel = Keywords.MECHANICAL_MODEL.firstPositive(t);
        KeywordRule.Hit hydWord = brakeHit(t, Keywords.HYDRAULIC);
        KeywordRule.Hit mechWord = brakeHit(t, Keywords.MECHANICAL);
        KeywordRule.Hit hyd = hydWord != null ? hydWord : hydModel;
        KeywordRule.Hit mech = mechWord != null ? mechWord : mechModel;
        KeywordRule.Hit rim = Keywords.RIM.firstPositive(t);
        KeywordRule.Hit disc = Keywords.DISC.firstPositive(t);
        boolean isDisc = disc != null || hydModel != null || mechModel != null;
        if (hyd != null && mech != null) {
            return new Fact<>(null, snip(t, hyd) + " | " + snip(t, mech), src, Confidence.LOW, true);
        }
        if (hyd != null) {
            if (rim != null && !isDisc) {
                return Fact.of(BrakeType.RIM, snip(t, rim), src, Confidence.LOW);
            }
            if (hydModel == null && onlyFrontHydraulic(t)) {
                return Fact.of(BrakeType.FRONT_HYDRAULIC, snip(t, hyd), src, Confidence.MEDIUM);
            }
            return Fact.of(BrakeType.HYDRAULIC_DISC, snip(t, hyd), src,
                    isDisc ? Confidence.HIGH : Confidence.MEDIUM);
        }
        if (mech != null) {
            return Fact.of(isDisc ? BrakeType.MECHANICAL_DISC : BrakeType.MECHANICAL, snip(t, mech), src,
                    Confidence.MEDIUM);
        }
        if (rim != null) {
            return Fact.of(BrakeType.RIM, snip(t, rim), src, Confidence.MEDIUM);
        }
        if (disc != null) {
            return Fact.of(BrakeType.DISC_UNSPECIFIED, snip(t, disc), src, Confidence.MEDIUM);
        }
        return Fact.unknown();
    }

    static Fact<BrakeType> brakesFromValue(String value, Source src) {
        String v = TextNormalizer.normalize(value).plain();
        Confidence c = src == Source.DETAILS_TABLE ? Confidence.HIGH : Confidence.MEDIUM;
        if (v.contains("hidraulin") || v.contains("hydraulic")) {
            return Fact.of(BrakeType.HYDRAULIC_DISC, value.strip(), src, c);
        }
        if (v.contains("mechanin") || v.contains("mechanical")) {
            return Fact.of(BrakeType.MECHANICAL, value.strip(), src, c);
        }
        if (v.contains("ratlank") || v.contains("v-brake") || v.contains("v brake")) {
            return Fact.of(BrakeType.RIM, value.strip(), src, c);
        }
        if (v.contains("disk") || v.contains("disc")) {
            return Fact.of(BrakeType.DISC_UNSPECIFIED, value.strip(), src, c);
        }
        return Fact.unknown();
    }

    private record WheelHit(WheelSize size, int start, int end) {
    }

    static Fact<WheelSize> wheel(NormalizedText t, Source src) {
        String s = t.plain();
        List<WheelHit> hits = new ArrayList<>();
        collect(hits, W700, s, WheelSize.W700C);
        collect(hits, W28, s, WheelSize.W700C);
        collect(hits, W650, s, WheelSize.W650B);
        collect(hits, W275, s, WheelSize.W27_5);
        collect(hits, W29, s, WheelSize.W29);
        collect(hits, W26, s, WheelSize.W26);
        collect(hits, WKIDS, s, WheelSize.KIDS);
        if (hits.isEmpty()) {
            return Fact.unknown();
        }
        hits.sort((x, y) -> Integer.compare(x.start, y.start));
        WheelHit first = hits.get(0);
        boolean conflict = false;
        for (WheelHit h : hits) {
            if (!wheelCompatible(first.size, h.size)) {
                conflict = true;
            }
        }
        Fact<WheelSize> f = Fact.of(first.size, t.snippet(first.start, first.end, PAD), src, Confidence.MEDIUM);
        return conflict ? f.asConflicting() : f;
    }

    static boolean wheelCompatible(WheelSize a, WheelSize b) {
        if (a == b) {
            return true;
        }
        // 29" and 700c have the same rim diameter (622 mm), so a mention of one does not exclude the other
        return (a == WheelSize.W700C && b == WheelSize.W29) || (a == WheelSize.W29 && b == WheelSize.W700C);
    }

    private static void collect(List<WheelHit> out, Pattern p, String s, WheelSize size) {
        Matcher m = p.matcher(s);
        while (m.find()) {
            out.add(new WheelHit(size, m.start(), m.end()));
        }
    }

    static Fact<WheelSize> wheelFromValue(String value, Source src) {
        String v = TextNormalizer.normalize(value).plain().strip();
        Confidence c = src == Source.DETAILS_TABLE ? Confidence.HIGH : Confidence.MEDIUM;
        WheelSize size = null;
        if (v.matches(".*700\\s*c.*")) {
            size = WheelSize.W700C;
        } else if (v.matches(".*650\\s*b.*")) {
            size = WheelSize.W650B;
        } else {
            Matcher m = Pattern.compile("^(\\d{2})(?:[.,](\\d))?").matcher(v);
            if (m.find()) {
                int n = Integer.parseInt(m.group(1));
                boolean half = m.group(2) != null;
                if (n == 28 && !half) {
                    size = WheelSize.W700C;
                } else if (n == 29 && !half) {
                    size = WheelSize.W29;
                } else if (n == 27 && half) {
                    size = WheelSize.W27_5;
                } else if (n == 26 && !half) {
                    size = WheelSize.W26;
                } else if (n <= 24 && !half) {
                    size = WheelSize.KIDS;
                }
            }
        }
        return size == null ? Fact.unknown() : Fact.of(size, value.strip(), src, c);
    }

    static Fact<Integer> tire(NormalizedText t, Source src) {
        String s = t.plain();
        Pattern[] patterns = {TIRE_700X, TIRE_ETRTO, TIRE_MM, TIRE_AFTER, TIRE_C};
        int bestStart = Integer.MAX_VALUE;
        Integer bestWidth = null;
        String evidence = null;
        for (Pattern p : patterns) {
            Matcher m = p.matcher(s);
            while (m.find()) {
                int w = Integer.parseInt(m.group(1));
                if (w >= 28 && w <= 65 && m.start() < bestStart) {
                    bestStart = m.start();
                    bestWidth = w;
                    evidence = t.snippet(m.start(), m.end(), PAD);
                }
            }
        }
        return bestWidth == null ? Fact.unknown() : Fact.of(bestWidth, evidence, src, Confidence.MEDIUM);
    }

    static Fact<Integer> sizeCm(NormalizedText t, Source src) {
        String s = t.plain();
        Integer value = null;
        int start = Integer.MAX_VALUE;
        int end = 0;
        boolean conflict = false;
        for (Pattern p : new Pattern[]{SIZE_CM_A, SIZE_CM_B, SIZE_CM_C}) {
            Matcher m = p.matcher(s);
            while (m.find()) {
                int v = Integer.parseInt(m.group(1));
                if (value != null && value != v) {
                    conflict = true;
                }
                if (m.start() < start) {
                    start = m.start();
                    end = m.end();
                    value = v;
                }
            }
        }
        if (value == null) {
            return Fact.unknown();
        }
        Fact<Integer> f = Fact.of(value, t.snippet(start, end, 4), src, Confidence.MEDIUM);
        return conflict ? f.asConflicting() : f;
    }

    static Fact<String> sizeLabel(NormalizedText t, Source src) {
        String s = t.plain();
        for (Pattern p : new Pattern[]{SIZE_LABEL_A, SIZE_LABEL_B}) {
            Matcher m = p.matcher(s);
            if (m.find()) {
                return Fact.of(m.group(1).toUpperCase(), t.snippet(m.start(), m.end(), 4), src, Confidence.MEDIUM);
            }
        }
        return Fact.unknown();
    }

    static Fact<HeightRange> height(NormalizedText t, Source src) {
        String s = t.plain();
        for (Pattern p : new Pattern[]{HEIGHT_A, HEIGHT_B, HEIGHT_C}) {
            Matcher m = p.matcher(s);
            if (m.find()) {
                int a = Integer.parseInt(m.group(1));
                int b = Integer.parseInt(m.group(2));
                return Fact.of(new HeightRange(Math.min(a, b), Math.max(a, b)),
                        t.snippet(m.start(), m.end(), 4), src, p == HEIGHT_C ? Confidence.MEDIUM : Confidence.HIGH);
            }
        }
        return Fact.unknown();
    }

    static Material materialFromWord(String word) {
        String w = word.toLowerCase();
        if (w.startsWith("karbon") || w.startsWith("carbon")) {
            return Material.CARBON;
        }
        if (w.startsWith("alumin") || w.startsWith("aliumin") || w.startsWith("alloy") || w.equals("alu")) {
            return Material.ALUMINIUM;
        }
        if (w.startsWith("plien") || w.startsWith("steel") || w.startsWith("chromoly")) {
            return Material.STEEL;
        }
        if (w.startsWith("titan")) {
            return Material.TITANIUM;
        }
        return null;
    }

    private static Fact<Material> material(NormalizedText t, Source src, Pattern a, Pattern b) {
        String s = t.plain();
        for (Pattern p : new Pattern[]{a, b}) {
            Matcher m = p.matcher(s);
            while (m.find()) {
                Material material = materialFromWord(m.group(1));
                if (material != null) {
                    return Fact.of(material, t.snippet(m.start(), m.end(), 4), src, Confidence.MEDIUM);
                }
            }
        }
        return Fact.unknown();
    }

    static Fact<Integer> year(NormalizedText t, Source src) {
        String s = t.plain();
        List<Pattern> patterns = new ArrayList<>(List.of(YEAR_A, YEAR_B));
        if (src == Source.TITLE) {
            patterns.add(YEAR_C);
        }
        for (Pattern p : patterns) {
            Matcher m = p.matcher(s);
            if (m.find()) {
                return Fact.of(Integer.parseInt(m.group(1)), t.snippet(m.start(), m.end(), 4), src,
                        p == YEAR_C ? Confidence.LOW : Confidence.MEDIUM);
            }
        }
        return Fact.unknown();
    }

    static Fact<Condition> condition(NormalizedText t, Source src) {
        KeywordRule.Hit likeNew = Keywords.LIKE_NEW.firstPositive(t);
        if (likeNew != null) {
            return Fact.of(Condition.LIKE_NEW, snip(t, likeNew), src, Confidence.MEDIUM);
        }
        KeywordRule.Hit isNew = Keywords.NEW_BIKE.firstPositive(t);
        if (isNew != null) {
            return Fact.of(Condition.NEW, snip(t, isNew), src, Confidence.MEDIUM);
        }
        for (KeywordRule.Hit h : Keywords.USED.find(t)) {
            // "nenaudotas" (unused) is a negated "naudotas"
            return Fact.of(h.negated() ? Condition.NEW : Condition.USED, snip(t, h), src, Confidence.MEDIUM);
        }
        return Fact.unknown();
    }

    static Fact<Double> weight(NormalizedText t, Source src) {
        Matcher m = WEIGHT.matcher(t.plain());
        if (m.find()) {
            double kg = Double.parseDouble(m.group(1).replace(',', '.'));
            if (kg >= 5 && kg <= 25) {
                return Fact.of(kg, t.snippet(m.start(), m.end(), 2), src, Confidence.MEDIUM);
            }
        }
        return Fact.unknown();
    }

    static Fact<BikeType> bikeType(NormalizedText t, Source src) {
        KeywordRule.Hit gravel = Keywords.GRAVEL.firstPositive(t);
        if (gravel != null) {
            String word = t.plain().substring(gravel.start(), gravel.end());
            boolean onlyCx = !word.startsWith("gravel") && Keywords.GRAVEL.find(t).stream()
                    .noneMatch(h -> t.plain().startsWith("gravel", h.start()));
            return Fact.of(onlyCx ? BikeType.CYCLOCROSS : BikeType.GRAVEL, snip(t, gravel), src, Confidence.MEDIUM);
        }
        Object[][] others = {
                {Keywords.KIDS, BikeType.KIDS}, {Keywords.BMX, BikeType.BMX}, {Keywords.TRIKE, BikeType.TRIKE},
                {Keywords.FOLDING, BikeType.FOLDING}, {Keywords.EBIKE, BikeType.EBIKE}, {Keywords.MTB, BikeType.MTB},
                {Keywords.CITY, BikeType.CITY}, {Keywords.ROAD, BikeType.ROAD}};
        for (Object[] o : others) {
            KeywordRule.Hit h = ((KeywordRule) o[0]).firstPositive(t);
            if (h != null) {
                return Fact.of((BikeType) o[1], snip(t, h), src, Confidence.MEDIUM);
            }
        }
        return Fact.unknown();
    }

    static Fact<Brand> brand(NormalizedText t, Source src) {
        return BrandCatalog.find(t, src == Source.DESCRIPTION)
                .map(h -> Fact.of(h.brand(), t.span(h.start(), h.end()), src, Confidence.MEDIUM))
                .orElseGet(Fact::unknown);
    }

    static Fact<String> model(NormalizedText t, String brandName, Source src) {
        return ModelCatalog.find(t, brandName)
                .map(h -> Fact.of(h.model().name(), t.span(h.start(), h.end()), src, Confidence.MEDIUM))
                .orElseGet(Fact::unknown);
    }

    private static void addSignals(List<Signal> out, NormalizedText t, Source src) {
        Object[][] rules = {
                {Keywords.PARTS_ONLY, SignalType.PARTS_ONLY}, {Keywords.NOT_WORKING, SignalType.NOT_WORKING},
                {Keywords.BROKEN, SignalType.BROKEN},
                {Keywords.CRASH, SignalType.CRASH}, {Keywords.FALL, SignalType.FALL},
                {Keywords.DENT, SignalType.DENT}, {Keywords.CRACK, SignalType.CRACK}};
        for (Object[] r : rules) {
            for (KeywordRule.Hit h : ((KeywordRule) r[0]).find(t)) {
                out.add(new Signal((SignalType) r[1], h.negated(), snip(t, h), src));
            }
        }
    }

    private static List<String> maintenance(NormalizedText t) {
        List<String> out = new ArrayList<>();
        for (KeywordRule.Hit h : Keywords.MAINTENANCE.find(t)) {
            if (!h.negated() && out.size() < 6) {
                out.add(snip(t, h));
            }
        }
        Matcher m = REPLACED.matcher(t.plain());
        while (m.find() && out.size() < 6) {
            out.add(t.snippet(m.start(), m.end(), 6));
        }
        return out;
    }

    // ---------------------------------------------------------------- structured fields

    /** Reads the parameter table of the listing page and the chips of the list card. */
    public static BikeAttributes fromStructured(Map<String, String> details, List<String> params) {
        BikeAttributes a = new BikeAttributes();
        if (details != null) {
            details.forEach((k, v) -> applyPair(a, k, v, Source.DETAILS_TABLE));
        }
        if (params != null) {
            for (int i = 0; i < params.size(); i++) {
                String p = params.get(i);
                if (p == null || p.isBlank()) {
                    continue;
                }
                int colon = p.indexOf(':');
                if (colon > 0) {
                    applyPair(a, p.substring(0, colon), p.substring(colon + 1), Source.LIST_PARAMS);
                } else {
                    applyStandalone(a, p, i, Source.LIST_PARAMS);
                }
            }
        }
        return a;
    }

    private static Confidence structuredConfidence(Source src) {
        return src == Source.DETAILS_TABLE ? Confidence.HIGH : Confidence.MEDIUM;
    }

    private static void applyPair(BikeAttributes a, String key, String value, Source src) {
        if (key == null || value == null || value.isBlank()) {
            return;
        }
        String k = TextNormalizer.normalize(key).plain().strip();
        String v = value.strip();
        Confidence c = structuredConfidence(src);

        if (k.contains("gamintoj")) {
            if (!a.brand.known()) {
                BrandCatalog.fromManufacturer(v).ifPresent(b -> a.brand = Fact.of(b, v, src, c));
            }
        } else if (k.equals("modelis") || k.equals("model")) {
            if (!a.model.known()) {
                a.model = Fact.of(v, v, src, c);
            }
        } else if (k.contains("remo dydis")) {
            applyFrameSize(a, v, src);
        } else if (k.contains("remo medziaga")) {
            Material m = materialFromWord(TextNormalizer.normalize(v).plain().strip());
            if (m != null && !a.frameMaterial.known()) {
                a.frameMaterial = Fact.of(m, v, src, c);
            }
        } else if (k.contains("ratu dydis")) {
            if (!a.wheelSize.known()) {
                a.wheelSize = wheelFromValue(v, src);
            }
        } else if (k.contains("stabdziu tipas") || k.equals("stabdziai")) {
            if (!a.brakes.known()) {
                a.brakes = brakesFromValue(v, src);
            }
        } else if (k.contains("pavaru skaicius")) {
            if (!a.drivetrain.known()) {
                a.drivetrain = DrivetrainParser.fromGearCount(v, src);
            }
        } else if (k.startsWith("svoris")) {
            Matcher m = Pattern.compile("(\\d{1,2}(?:[.,]\\d{1,2})?)").matcher(v);
            if (m.find() && !a.weightKg.known()) {
                double kg = Double.parseDouble(m.group(1).replace(',', '.'));
                if (kg >= 5 && kg <= 25) {
                    a.weightKg = Fact.of(kg, v, src, c);
                }
            }
        } else if (k.contains("bukle")) {
            applyCondition(a, v, src);
        } else if (k.contains("metai") || k.contains("gamybos")) {
            Matcher m = Pattern.compile("(20[12]\\d)").matcher(v);
            if (m.find() && !a.modelYear.known()) {
                a.modelYear = Fact.of(Integer.parseInt(m.group(1)), v, src, c);
            }
        }
    }

    private static void applyStandalone(BikeAttributes a, String p, int index, Source src) {
        String plain = TextNormalizer.normalize(p).plain().strip();
        if (plain.matches("^\\d{2}(?:[.,]\\d)?\\s*\".*") || plain.matches("^(?:700\\s*c|650\\s*b)$")) {
            if (!a.wheelSize.known()) {
                a.wheelSize = wheelFromValue(p, src);
            }
        } else if (plain.contains("naudot") || plain.startsWith("naujas") || plain.startsWith("nauja")) {
            applyCondition(a, p, src);
        } else if (index == 0 && !a.brand.known() && !plain.matches(".*\\d.*")) {
            BrandCatalog.fromManufacturer(p).ifPresent(b -> a.brand = Fact.of(b, p.strip(), src, Confidence.MEDIUM));
        }
    }

    private static void applyCondition(BikeAttributes a, String v, Source src) {
        if (a.condition.known()) {
            return;
        }
        String plain = TextNormalizer.normalize(v).plain();
        Confidence c = structuredConfidence(src);
        if (plain.contains("naudot")) {
            a.condition = Fact.of(Condition.USED, v.strip(), src, c);
        } else if (plain.contains("nauj")) {
            a.condition = Fact.of(Condition.NEW, v.strip(), src, c);
        }
    }

    private static void applyFrameSize(BikeAttributes a, String v, Source src) {
        Confidence c = structuredConfidence(src);
        String plain = TextNormalizer.normalize(v).plain();
        Matcher cm = Pattern.compile("(\\d{2})\\s*cm").matcher(plain);
        if (cm.find() && !a.frameSizeCm.known()) {
            int n = Integer.parseInt(cm.group(1));
            if (n >= 40 && n <= 65) {
                a.frameSizeCm = Fact.of(n, v.strip(), src, c);
            }
        }
        Matcher label = Pattern.compile("(?<![a-z0-9])" + LABEL + "(?![a-z0-9])").matcher(plain);
        if (label.find() && !a.sizeLabel.known()) {
            a.sizeLabel = Fact.of(label.group(1).toUpperCase(), v.strip(), src, c);
        }
    }
}
