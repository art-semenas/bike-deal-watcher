package dev.bikemonitor.eval.score;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.util.stream.IntStream;

/** Weights of the score blocks (score.*). Only their proportions matter. 0 switches a block off. */
@ConfigurationProperties(prefix = "score")
public record ScoreProperties(
        @DefaultValue("25") int price,
        @DefaultValue("20") int components,
        @DefaultValue("20") int frame,
        @DefaultValue("15") int condition,
        @DefaultValue("10") int brand,
        @DefaultValue("5") int logistics) {

    public ScoreProperties {
        int[] all = {price, components, frame, condition, brand, logistics};
        if (IntStream.of(all).anyMatch(w -> w < 0) || IntStream.of(all).sum() == 0) {
            throw new IllegalArgumentException("score.* weights must not be negative, and at least one must be above 0");
        }
    }
}
