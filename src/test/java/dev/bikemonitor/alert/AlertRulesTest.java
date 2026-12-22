package dev.bikemonitor.alert;

import dev.bikemonitor.crawl.CrawlProperties;
import dev.bikemonitor.telegram.TelegramProperties;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.List;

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
        return new AlertRules(tp, cp);
    }

    private static AlertRepository.Candidate candidate(String price, List<String> params,
                                                       String description, boolean detailsFetched) {
        return new AlertRepository.Candidate(1, "new", "https://www.skelbiu.lt/skelbimai/x-1.html", "Scott Gravel",
                price == null ? null : new BigDecimal(price), null, "EUR", "Kaunas", params, description,
                List.of("miesto-dviraciai", "gravel-krosiniai-dviraciai"), detailsFetched);
    }

    @Test
    void rejectsPriceAboveMax() {
        AlertRules r = rules(new BigDecimal("800"), null, null, List.of(), List.of());
        assertTrue(r.matches(candidate("780", List.of(), null, false)));
        assertFalse(r.matches(candidate("801", List.of(), null, false)));
        assertTrue(r.matches(candidate(null, List.of(), null, false)));
    }

    @Test
    void appliesFrameRangeOnlyWhenFrameIsKnown() {
        AlertRules r = rules(null, 54, 57, List.of(), List.of());
        assertFalse(r.matches(candidate("700", List.of("Rėmo dydis: 52 cm"), null, false)));
        assertTrue(r.matches(candidate("700", List.of("Rėmo dydis: 56 cm"), null, false)));
        assertTrue(r.matches(candidate("700", List.of("Naudotas"), null, false)));
        assertEquals(56, AlertRules.frameCm(candidate("700", List.of("Rėmo dydis: 56 cm"), null, false)).getAsInt());
    }

    @Test
    void keywordsLookAtTitleParamsAndDescription() {
        AlertRules r = rules(null, null, null, List.of("GRX"), List.of());
        assertFalse(r.matches(candidate("700", List.of(), "Shimano 105", true)));
        assertTrue(r.matches(candidate("700", List.of(), "Shimano GRX 2x10", true)));
    }

    @Test
    void excludeKeywordsReject() {
        AlertRules r = rules(null, null, null, List.of(), List.of("carbon"));
        assertFalse(r.matches(candidate("700", List.of(), "carbon šakė", true)));
        assertTrue(r.matches(candidate("700", List.of(), "aliuminio šakė", true)));
    }

    @Test
    void waitsForDescriptionOnlyWhenTextFiltersAreUsed() {
        AlertRules withKeywords = rules(null, null, null, List.of("grx"), List.of());
        assertTrue(withKeywords.mustWaitForDetails(candidate("700", List.of(), null, false)));
        assertFalse(withKeywords.mustWaitForDetails(candidate("700", List.of(), "GRX", true)));

        AlertRules noText = rules(new BigDecimal("900"), null, null, List.of(), List.of());
        assertFalse(noText.mustWaitForDetails(candidate("700", List.of(), null, false)));
    }
}
