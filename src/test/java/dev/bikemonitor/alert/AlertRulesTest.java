package dev.bikemonitor.alert;

import dev.bikemonitor.crawl.CrawlProperties;
import dev.bikemonitor.eval.prefilter.BuyerProfile;
import dev.bikemonitor.eval.prefilter.PreFilter;
import dev.bikemonitor.telegram.TelegramProperties;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AlertRulesTest {

    private static AlertRules rules(BigDecimal maxPrice, Integer minCm, Integer maxCm,
                                    List<String> keywords, List<String> exclude) {
        TelegramProperties tp = new TelegramProperties(true, "t", "c",
                List.of("gravel-krosiniai-dviraciai"), maxPrice, minCm, maxCm, keywords, exclude,
                Duration.ofHours(3), 5, 10);
        CrawlProperties cp = new CrawlProperties(2, 10, 200, 8000, List.of(),
                List.of("gravel-krosiniai-dviraciai"), 50, Duration.ofHours(24), 20, Duration.ofDays(3));
        return new AlertRules(tp, cp, new PreFilter(BuyerProfile.defaults()));
    }

    private static AlertRepository.Candidate candidate(String price, List<String> params,
                                                       String description, boolean detailsReady) {
        return new AlertRepository.Candidate(1, "new", "https://www.skelbiu.lt/skelbimai/x-1.html", "Scott Gravel",
                price == null ? null : new BigDecimal(price), null, "EUR", "Kaunas", params, description,
                List.of("miesto-dviraciai", "gravel-krosiniai-dviraciai"), detailsReady, Map.of(), null, null);
    }

    private static final String GOOD = "Hidrauliniai diskiniai stabdžiai, 700c ratai, tinka 175-185 cm ūgiui, puikios būklės";

    private static boolean passes(AlertRules r, AlertRepository.Candidate c) {
        AlertRules.Outcome o = r.decide(c).outcome();
        return o == AlertRules.Outcome.SEND || o == AlertRules.Outcome.REVIEW;
    }

    @Test
    void rejectsPriceAboveMax() {
        AlertRules r = rules(new BigDecimal("800"), null, null, List.of(), List.of());
        assertTrue(passes(r, candidate("780", List.of(), null, true)));
        assertFalse(passes(r, candidate("801", List.of(), null, true)));
        assertTrue(passes(r, candidate(null, List.of(), null, true)));
    }

    @Test
    void appliesFrameRangeOnlyWhenFrameIsKnown() {
        AlertRules r = rules(null, 54, 57, List.of(), List.of());
        assertFalse(passes(r, candidate("700", List.of("Rėmo dydis: 52 cm"), null, true)));
        assertTrue(passes(r, candidate("700", List.of("Rėmo dydis: 56 cm"), null, true)));
        assertTrue(passes(r, candidate("700", List.of("Naudotas"), null, true)));
    }

    @Test
    void keywordsLookAtTitleParamsAndDescription() {
        AlertRules r = rules(null, null, null, List.of("GRX"), List.of());
        assertFalse(passes(r, candidate("700", List.of(), "Shimano 105", true)));
        assertTrue(passes(r, candidate("700", List.of(), "Shimano GRX 2x10", true)));
    }

    @Test
    void excludeKeywordsReject() {
        AlertRules r = rules(null, null, null, List.of(), List.of("carbon"));
        assertFalse(passes(r, candidate("700", List.of(), "carbon šakė", true)));
        assertTrue(passes(r, candidate("700", List.of(), "aliuminio šakė", true)));
    }

    @Test
    void waitsForDescriptionUntilItIsReadOrReadingFailedForGood() {
        AlertRules r = rules(null, null, null, List.of(), List.of());
        assertEquals(AlertRules.Outcome.WAIT, r.decide(candidate("700", List.of(), null, false)).outcome());
        assertEquals(AlertRules.Outcome.REVIEW, r.decide(candidate("700", List.of(), null, true)).outcome());
    }

    @Test
    void buyerProfileDecides() {
        AlertRules r = rules(null, null, null, List.of(), List.of());
        assertEquals(AlertRules.Outcome.SEND, r.decide(candidate("700", List.of("Naudotas"), GOOD, true)).outcome());
        assertEquals(AlertRules.Outcome.REVIEW, r.decide(candidate("700", List.of("Naudotas"),
                GOOD.replace("Hidrauliniai diskiniai", "Geri"), true)).outcome());

        AlertRules.Decision drop = r.decide(candidate("1500", List.of("Naudotas"),
                GOOD.replace("Hidrauliniai", "Mechaniniai"), true));
        assertEquals(AlertRules.Outcome.DROP, drop.outcome());
        assertTrue(drop.reason().contains("PRICE_ABOVE_MAX (1500)") && drop.reason().contains("BRAKES_MECHANICAL"),
                drop.reason());
    }

    @Test
    void factsFromTheParameterTableAreUsed() {
        AlertRules r = rules(null, null, null, List.of(), List.of());
        var c = new AlertRepository.Candidate(1, "new", "u", "Scott Gravel", new BigDecimal("700"), null, "EUR", null,
                List.of(), null, List.of("gravel-krosiniai-dviraciai"), true, Map.of("Stabdžių tipas", "Mechaniniai"), null, null);
        assertTrue(r.decide(c).reason().contains("BRAKES_MECHANICAL"));
    }
}
