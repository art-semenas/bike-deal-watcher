package dev.bikemonitor.eval.component;

import dev.bikemonitor.eval.attribute.Confidence;
import dev.bikemonitor.eval.attribute.Fact;
import dev.bikemonitor.eval.attribute.Source;
import dev.bikemonitor.eval.text.NormalizedText;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Reads "2x10", "1x12", "11 speed", "10 pavaru" and total gear counts. */
public final class DrivetrainParser {

    private static final Pattern X_SPEEDS = Pattern.compile("(?<![\\dx])(?<![\\d][.,])([12])\\s*x\\s*(\\d{1,2})(?![\\d])(?![.,][\\d])");
    private static final Pattern SPEED_WORD = Pattern.compile(
            "(?<![\\d])(?<![\\d][.,])(\\d{1,2})\\s*-?\\s*(?:speed|spd|pavar\\w*|greic\\w*)");
    private static final Pattern RINGS_ONLY = Pattern.compile("(?<![\\dx])(?<![\\d][.,])([12])\\s*x(?![a-z0-9])");

    private DrivetrainParser() {
    }

    public static Fact<Drivetrain> parse(NormalizedText t, Source source) {
        String s = t.plain();
        Matcher m = X_SPEEDS.matcher(s);
        while (m.find()) {
            int speeds = Integer.parseInt(m.group(2));
            if (speeds >= 7 && speeds <= 13) {
                return Fact.of(new Drivetrain(Integer.parseInt(m.group(1)), speeds),
                        t.snippet(m.start(), m.end(), 6), source, Confidence.MEDIUM);
            }
        }
        m = SPEED_WORD.matcher(s);
        while (m.find()) {
            int n = Integer.parseInt(m.group(1));
            String evidence = t.snippet(m.start(), m.end(), 6);
            if (n >= 7 && n <= 13) {
                Integer rings = ringsOnly(s);
                return Fact.of(new Drivetrain(rings, n), evidence, source, Confidence.MEDIUM);
            }
            if (n == 20 || n == 22 || n == 24) {
                return Fact.of(new Drivetrain(2, n / 2), evidence, source, Confidence.LOW);
            }
        }
        Integer rings = ringsOnly(s);
        if (rings != null) {
            Matcher r = RINGS_ONLY.matcher(s);
            r.find();
            return Fact.of(new Drivetrain(rings, null), t.snippet(r.start(), r.end(), 6), source, Confidence.LOW);
        }
        return Fact.unknown();
    }

    /** From a "number of gears" table field: 10-13 is read as rear speeds, 20/22/24 as 2 x speeds. */
    public static Fact<Drivetrain> fromGearCount(String value, Source source) {
        if (value == null) {
            return Fact.unknown();
        }
        Matcher m = Pattern.compile("(\\d{1,2})").matcher(value);
        if (!m.find()) {
            return Fact.unknown();
        }
        int n = Integer.parseInt(m.group(1));
        if (n >= 7 && n <= 13) {
            return Fact.of(new Drivetrain(null, n), value.strip(), source, Confidence.LOW);
        }
        if (n == 20 || n == 22 || n == 24) {
            return Fact.of(new Drivetrain(2, n / 2), value.strip(), source, Confidence.LOW);
        }
        return Fact.unknown();
    }

    private static Integer ringsOnly(String s) {
        Matcher m = RINGS_ONLY.matcher(s);
        return m.find() ? Integer.valueOf(m.group(1)) : null;
    }
}
