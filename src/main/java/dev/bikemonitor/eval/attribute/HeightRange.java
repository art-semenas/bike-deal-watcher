package dev.bikemonitor.eval.attribute;

/** Rider height range the seller states for the frame, in cm. */
public record HeightRange(int minCm, int maxCm) {

    public boolean contains(int heightCm) {
        return heightCm >= minCm && heightCm <= maxCm;
    }
}
