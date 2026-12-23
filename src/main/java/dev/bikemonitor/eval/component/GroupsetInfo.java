package dev.bikemonitor.eval.component;

import java.util.List;

/**
 * A groupset found in the text. Levels are 0-4 (see ComponentClassifier). When the exact model is not
 * known, levelMin and levelMax give the possible range instead of a guess.
 * inferred: the model was deduced (for example GRX with 10 speeds). mixed: several groupsets of different series
 * are mentioned. partial: the mention may describe a single component (for example only the shifters).
 * mentioned: every groupset in the text with its brand ("Shimano GRX"), the most often mentioned first.
 */
public record GroupsetInfo(String brand, String series, String model, Integer levelMin, Integer levelMax,
                           boolean inferred, boolean mixed, boolean partial, List<String> mentioned,
                           List<String> evidence) {

    public static GroupsetInfo unknown() {
        return new GroupsetInfo(null, null, null, null, null, false, false, false, List.of(), List.of());
    }

    public boolean isKnown() {
        return series != null;
    }

    public boolean levelKnown() {
        return levelMin != null && levelMax != null;
    }

    /** The level when it is certain, otherwise null. */
    public Integer exactLevel() {
        return levelKnown() && levelMin.equals(levelMax) ? levelMin : null;
    }
}
