package dev.bikemonitor.eval.attribute;

/** A condition-related phrase found in the text. negated is true for "be itrukimu", "nenukrito" and similar. */
public record Signal(SignalType type, boolean negated, String evidence, Source source) {
}
