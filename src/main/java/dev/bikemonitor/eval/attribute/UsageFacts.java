package dev.bikemonitor.eval.attribute;

import dev.bikemonitor.eval.text.KeywordRule;
import dev.bikemonitor.eval.text.NormalizedText;
import dev.bikemonitor.eval.text.TextNormalizer;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * How used a bike is, as far as the ad says. Fields with evidence are null when nothing was found.
 * mileage: km of the whole bike, not of new tyres or since a service. changedParts: a swapped handlebar, stem, fork,
 * frame, wheels or crank, or a conversion; worn parts such as chain and pads are normal service and do not count.
 */
public record UsageFacts(Integer mileageKm, String mileage, boolean yearStated, boolean documents,
                         boolean drivetrainReplaced, String changedParts, String oldGroupset) {

    private static final String KM = "(\\d{1,3}(?:[ .,]\\d{3})+|\\d+)(?:\\s*-\\s*\\d+)?\\s*(k(?![a-z])|tukst\\w*\\.?)?\\s*";
    private static final Pattern[] MILEAGE = {
            Pattern.compile("(?<![a-z0-9])(?:rida|mileage)(?![a-z])[^\\n\\d]{0,20}?" + KM + "(?:km(?![a-z/]))?"),
            Pattern.compile("(?<![a-z0-9])(?!pravaziuoja)(?:nuvaz\\w*|pravaz\\w*|vaziuot\\w*|vaziavau|prasuk\\w*|pramint\\w*|numint\\w*|driven)"
                    + "([^\\n\\d.]{0,45}?)" + KM + "km(?![a-z/])"),
            Pattern.compile("(?<![0-9.,])" + KM + "km\\s+rida(?![a-z])")};
    /** The distance belongs to a part or to the time since a service. */
    private static final Pattern PART_CONTEXT = Pattern.compile(
            "servis|aptarnav|padang|galine|priekin|kasete|grandin|su j(?:ais|om)|ratais|atstum");

    private static final Pattern YEAR = Pattern.compile(
            "(?:pirkt\\w*|pirkim\\w*|isigyt\\w*|gamyb\\w*|bought|purchased)[^\\n]{0,25}?(?<![0-9])20[12]\\d(?![0-9])"
                    + "|(?<![0-9])20[12]\\d(?![0-9])[^\\n]{0,12}?(?:pirkt|gamyb)");
    private static final KeywordRule DOCUMENTS = KeywordRule.negatable(
            "dokument\\w*|saskait\\w*|kvit(?:as|a|ai|us|o)(?![a-z])|cek(?:is|i|iai|ius|io)(?![a-z])|dviracio\\s+pas\\w*"
                    + "|bike\\s+passport|receipt\\w*|invoice\\w*|garantij\\w*|warranty");

    private static final String BIG_PART = "(?:vair(?:as|a|ai)|iskys\\w*|stem\\w*|sak(?:e|es)|rem(?:as|a)|rat(?:ai|us)"
            + "|svaistikl\\w*)(?![a-z])";
    private static final Pattern[] CHANGED = {
            Pattern.compile("(?<![a-z])(?:pakeis\\w*|pakeic\\w*|keist\\w*)\\s+(?:[^\\s.,;:*\\n]+\\s+){0,3}?" + BIG_PART),
            Pattern.compile("(?<![a-z])" + BIG_PART + " +(?:(?:buvo|bus|yra) +)?pakeist\\w*"),
            Pattern.compile("(?<![a-z])(?:prides\\w*|prided\\w*|atiduod\\w*|grazin\\w*)\\s+(?:[^\\s.;:*\\n]+\\s+){0,3}?original"
                    + "\\w*+(?!(?:\\s+[^\\s.;*\\n]+){0,4}?\\s+(?:padang|pedal|krep|dez|krovik|pakrov|balnel|laikikl|gertuv))"
                    + "(?: +[^\\s.,;*]+){0,2}"),
            Pattern.compile("(?<![a-z])(?:perdaryt\\w*(?![^\\n]{0,8}tubeless)|modifikuot\\w*)")};

    private static final Pattern GEAR_CHAIN = Pattern.compile(
            "(?:pakeis\\w*|pakeic\\w*|keist\\w*|nauj\\w*)\\s+(?:[^\\s.;*\\n]+\\s+){0,2}?(?:grandin|kaset)"
                    + "|(?:grandin\\w*|kaset\\w*)\\s+(?:[^\\s.;*\\n]+\\s+){0,2}?(?:pakeist|keist|nauj)");
    private static final Pattern ROAD_GROUPSET = Pattern.compile(
            "(?<![a-z0-9])(?:ultegra|dura[\\s-]?ace|105(?![0-9])(?!\\s*(?:mm|cm|psi|kg|km|eur|\u20ac)))");

    public static UsageFacts read(ListingInput in, BikeAttributes a) {
        NormalizedText t = TextNormalizer.normalize(
                in.title() + "\n" + (in.description() == null ? "" : in.description()));
        String s = t.plain();

        Integer km = null;
        String kmText = null;
        for (Pattern p : MILEAGE) {
            Matcher m = p.matcher(s);
            while (km == null && m.find()) {
                if (PART_CONTEXT.matcher(s.substring(lineStart(s, m.start(), 30), m.end())).find()) {
                    continue;
                }
                int g = m.groupCount() - 1;
                int value = Integer.parseInt(m.group(g).replaceAll("[ .,]", ""));
                km = m.group(g + 1) == null ? value : value * 1000;
                kmText = oneLine(t.span(m.start(), m.end()));
            }
        }

        String changed = null;
        for (Pattern p : CHANGED) {
            Matcher m = p.matcher(s);
            if (changed == null && m.find()) {
                changed = oneLine(t.snippet(m.start(), m.end(), 0));
            }
        }
        return new UsageFacts(km, kmText, a.modelYear.known() || YEAR.matcher(s).find(),
                DOCUMENTS.firstPositive(t) != null, GEAR_CHAIN.matcher(s).find(), changed, oldGroupset(s, t, a));
    }

    /** Shimano moved Ultegra to 12 gears in 2021 and 105 in 2022; the 10-speed versions ended around 2014. */
    private static String oldGroupset(String s, NormalizedText t, BikeAttributes a) {
        Integer speeds = a.drivetrain.known() ? a.drivetrain.value().speeds() : null;
        Matcher m = ROAD_GROUPSET.matcher(s);
        if (speeds == null || (speeds != 10 && speeds != 11) || s.contains("grx") || s.contains("tiagra") || !m.find()) {
            return null;
        }
        return t.span(m.start(), m.end()) + ", " + a.drivetrain.value().label();
    }

    private static int lineStart(String s, int at, int max) {
        int from = Math.max(0, at - max);
        for (char stop : new char[]{'\n', '.', ';'}) {
            from = Math.max(from, s.lastIndexOf(stop, at - 1) + 1);
        }
        return Math.min(from, at);
    }

    private static String oneLine(String evidence) {
        return evidence.replaceAll("\\s+", " ").strip();
    }
}
