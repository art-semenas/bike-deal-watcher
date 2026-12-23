package dev.bikemonitor.eval.score;

import dev.bikemonitor.eval.attribute.ListingInput;
import dev.bikemonitor.eval.attribute.Material;
import dev.bikemonitor.eval.prefilter.BuyerProfile;
import dev.bikemonitor.eval.prefilter.PreFilter;
import dev.bikemonitor.eval.price.PriceComparison;
import dev.bikemonitor.eval.score.Score.Criterion;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ScorerTest {

    private static final String GRAVEL = "gravel-krosiniai-dviraciai";
    private static final String GOOD = "Shimano GRX RX600, karboninė šakė, svoris 9.9 kg, 2025 m., rida 500 km, yra dokumentai";

    private final PreFilter preFilter = new PreFilter(BuyerProfile.defaults());

    private static ScoreProperties weights() {
        return new ScoreProperties(25, 20, 20, 15, 10, 5);
    }

    private static PriceComparison price(int difference) {
        return new PriceComparison("Cube Nuroad", null, Material.ALUMINIUM, 9, new BigDecimal("800"), difference);
    }

    private Optional<Score> score(ScoreProperties w, String title, String city, String text, PriceComparison p, String maker) {
        ListingInput in = new ListingInput(1, null, title, text, new BigDecimal("700"), "EUR", city, GRAVEL,
                List.of("Naudotas"), maker == null ? Map.of() : Map.of("Gamintojas", maker));
        return new Scorer(w).score(in, preFilter.evaluate(in), p, 2026);
    }

    private Score score(String title, String city, String text, PriceComparison p) {
        return score(weights(), title, city, text, p, null).orElseThrow();
    }

    private static double value(Score s, Criterion c) {
        return s.parts().stream().filter(p -> p.criterion() == c).findFirst().orElseThrow().value();
    }

    private static boolean has(Score s, Criterion c) {
        return s.parts().stream().anyMatch(p -> p.criterion() == c);
    }

    @Test
    void goodBikeScoresAboveOldAndExpensiveOne() {
        Score good = score("Cube Nuroad", "Vilnius", GOOD, price(-20));
        Score bad = score("Cube Nuroad", "Klaipėda", "Shimano Claris, 2016 m., svoris 13 kg, rida 9000 km", price(25));
        assertTrue(good.points() >= 80 && good.knownPercent() >= 80, good.toString());
        assertTrue(bad.points() <= 35, bad.toString());
        assertEquals(Criterion.PRICE, good.strengths(3).get(0).criterion());
        assertEquals(3, good.strengths(3).size());
        assertTrue(bad.weaknesses(3).stream().anyMatch(p -> p.criterion() == Criterion.PRICE), bad.toString());
    }

    @Test
    void unknownFactsLowerOnlyTheKnownPart() {
        Score full = score("Cube Nuroad", "Vilnius", GOOD, price(-20));
        Score noPrice = score("Cube Nuroad", "Vilnius", GOOD, null);
        assertTrue(noPrice.knownPercent() < full.knownPercent());
        assertFalse(has(noPrice, Criterion.PRICE));

        Score almostNothing = score("Gravel dviratis", null, null, null);
        assertFalse(almostNothing.reliable(), almostNothing.toString());
        assertFalse(has(almostNothing, Criterion.DOCUMENTS), "silence about documents is not a missing document");
        assertFalse(has(almostNothing, Criterion.DISTANCE));
    }

    @ParameterizedTest
    @CsvSource({"30, 0", "15, 0.25", "4, 0.5", "-4, 0.5", "-15, 0.75", "-30, 1", "-45, 0.75", "-70, 0.5"})
    void muchCheaperThanSimilarIsNotTheBest(int difference, double expected) {
        assertEquals(expected, value(score("Cube Nuroad", "Vilnius", null, price(difference)), Criterion.PRICE), 0.001);
    }

    @Test
    void roughComparisonCountsHalf() {
        PriceComparison byLevel = new PriceComparison(null, 1, Material.ALUMINIUM, 60, new BigDecimal("800"), -30);
        assertEquals(12.5, score("Gravel", "Vilnius", null, byLevel).parts().get(0).weight());
        assertEquals(25, score("Gravel", "Vilnius", null, price(-30)).parts().get(0).weight());
    }

    @Test
    void wellKnownBikeRanksAboveALuckyGuess() {
        assertTrue(new Score(70, 89, List.of(), false).rank() > new Score(75, 41, List.of(), false).rank());
        assertTrue(new Score(30, 89, List.of(), false).rank() < new Score(30, 41, List.of(), false).rank());
    }

    @Test
    void damageTakesPointsOff() {
        Score fine = score("Cube Nuroad", "Vilnius", GOOD, price(-20));
        Score dented = score("Cube Nuroad", "Vilnius", GOOD + ", yra įlenkimas", price(-20));
        assertTrue(dented.damageMentioned());
        assertEquals(10, fine.points() - dented.points(), 1);
    }

    @Test
    void modelNameCorrectsAWrongMaker() {
        Score s = score(weights(), "Bergamont Grandurance 6 GRX", "Kaunas", null, null, "Scott").orElseThrow();
        assertFalse(has(s, Criterion.BRAND), s.toString());
        assertEquals(1, value(score(weights(), "Dviratis", "Kaunas", null, null, "Scott").orElseThrow(), Criterion.BRAND));
    }

    @ParameterizedTest
    @CsvSource({"Vilnius, , 1", "Kaunas, , 0.7", "Šiauliai, , 0.2", "Šiauliai, Galiu išsiųsti, 0.7"})
    void distanceOrDelivery(String city, String text, double expected) {
        assertEquals(expected, value(score("Gravel", city, text, null), Criterion.DISTANCE));
    }

    @Test
    void severalBikesGetNoScoreAndZeroWeightSwitchesABlockOff() {
        assertTrue(score(weights(), "Cube Nuroad L ir XL", "Vilnius", GOOD, null, null).isEmpty());
        Score noBrand = score(new ScoreProperties(25, 20, 20, 15, 0, 5), "Cube Nuroad", "Vilnius", GOOD, price(-20), null)
                .orElseThrow();
        assertFalse(has(noBrand, Criterion.BRAND));
    }
}
