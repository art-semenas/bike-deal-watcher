package dev.bikemonitor.eval.score;

import java.util.Comparator;
import java.util.List;

/**
 * points: 0-100, from the known facts only. knownPercent: how much of the total weight those facts cover.
 * Few known facts can give a high or a low score by chance, so always look at both.
 */
public record Score(int points, int knownPercent, List<Part> parts, boolean damageMentioned) {

    public enum Criterion {
        PRICE, GROUPSET, THRU_AXLES, YEAR, FORK, WEIGHT, TYRES, CONDITION, MILEAGE, DOCUMENTS, BRAND, DISTANCE
    }

    /** One known fact. value: 0 bad, 1 good. detail: what was read, for the explanation. */
    public record Part(Criterion criterion, double weight, double value, String detail) {

        /** Positive when it raises the score, negative when it lowers it. */
        double impact() {
            return weight * (value - 0.5);
        }
    }

    /** Below this the number says too little to be shown. */
    public static final int MIN_KNOWN_PERCENT = 40;
    private static final double NOTICEABLE = 1.0;

    public boolean reliable() {
        return knownPercent >= MIN_KNOWN_PERCENT;
    }

    /** For sorting: the less is known, the closer to the middle, so that a lucky guess does not win. */
    public double rank() {
        return 50 + (points - 50) * knownPercent / 100.0;
    }

    public List<Part> strengths(int max) {
        return parts.stream().filter(p -> p.impact() >= NOTICEABLE)
                .sorted(Comparator.comparingDouble(Part::impact).reversed()).limit(max).toList();
    }

    public List<Part> weaknesses(int max) {
        return parts.stream().filter(p -> p.impact() <= -NOTICEABLE)
                .sorted(Comparator.comparingDouble(Part::impact)).limit(max).toList();
    }
}
