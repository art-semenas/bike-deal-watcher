package dev.bikemonitor.eval.attribute;

/**
 * One extracted attribute. value == null means unknown (never "bad"). evidence is a verbatim fragment of the
 * source text. conflicting is set when different sources disagree about the value.
 */
public record Fact<T>(T value, String evidence, Source source, Confidence confidence, boolean conflicting) {

    public static <T> Fact<T> unknown() {
        return new Fact<>(null, null, Source.NONE, Confidence.LOW, false);
    }

    public static <T> Fact<T> of(T value, String evidence, Source source, Confidence confidence) {
        return new Fact<>(value, evidence, source, confidence, false);
    }

    public boolean known() {
        return value != null;
    }

    public Fact<T> asConflicting() {
        return new Fact<>(value, evidence, source, confidence, true);
    }
}
