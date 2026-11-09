package dev.bikemonitor.eval.attribute;

/** Two sources of the same listing state different values for one attribute. Both are kept. */
public record Contradiction(String attribute,
                            Source sourceA, String valueA, String evidenceA,
                            Source sourceB, String valueB, String evidenceB) {
}
