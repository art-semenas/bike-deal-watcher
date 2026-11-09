package dev.bikemonitor.eval.text;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class KeywordRuleTest {

    private static List<KeywordRule.Hit> hits(KeywordRule rule, String text) {
        return rule.find(TextNormalizer.normalize(text));
    }

    @Test
    void findsStemsWithAndWithoutDiacritics() {
        assertEquals(1, hits(Keywords.HYDRAULIC, "hidrauliniai stabdžiai").size());
        assertEquals(1, hits(Keywords.HYDRAULIC, "HIDRAULINIAI stabdziai").size());
        assertEquals(1, hits(Keywords.HYDRAULIC, "hidraulinis diskinis stabdis").size());
        assertEquals(1, hits(Keywords.THRU_AXLE, "Storos ašys").size());
        assertEquals(1, hits(Keywords.THRU_AXLE, "storos asys").size());
    }

    @Test
    void doesNotMatchInsideOtherWords() {
        assertTrue(hits(Keywords.RECEIPT, "pacekis").isEmpty());
        assertTrue(hits(Keywords.GRAVEL, "Kross Esker").isEmpty());
    }

    @Test
    void gluedNePrefixNegates() {
        List<KeywordRule.Hit> h = hits(Keywords.FALL, "dviratis nenukrito");
        assertEquals(1, h.size());
        assertTrue(h.get(0).negated());
        assertFalse(hits(Keywords.FALL, "dviratis nukrito").get(0).negated());
    }

    @Test
    void beAndNeraNearTheWordNegate() {
        assertTrue(hits(Keywords.CRACK, "be įtrūkimų").get(0).negated());
        assertTrue(hits(Keywords.CRASH, "nebuvo avarijų").get(0).negated());
        assertTrue(hits(Keywords.RECEIPT, "čekio nėra").get(0).negated());
        assertFalse(hits(Keywords.RECEIPT, "čekis yra").get(0).negated());
        assertFalse(hits(Keywords.RECEIPT, "čekis, nėra garantijos").get(0).negated());
    }

    @Test
    void commonCrashNegationsAreRecognised() {
        assertTrue(hits(Keywords.CRASH, "avarijose nedalyvavęs").get(0).negated());
        assertTrue(hits(Keywords.CRASH, "į avarijas nepateko").get(0).negated());
        assertTrue(hits(Keywords.CRASH, "never crashed").get(0).negated());
        assertTrue(hits(Keywords.CRASH, "accident-free").get(0).negated());
        assertTrue(hits(Keywords.CRASH, "no accidents").get(0).negated());
        assertFalse(hits(Keywords.CRASH, "buvo avarija").get(0).negated());
        assertFalse(hits(Keywords.CRASH, "never mind, buvo avarija").get(0).negated());
        assertFalse(hits(Keywords.CRASH, "po avarijos nebuvo remontuotas").get(0).negated());
        assertFalse(hits(Keywords.CRASH, "after the accident it was not repaired").get(0).negated());
    }

    @Test
    void firstPositiveSkipsNegatedHits() {
        NormalizedText t = TextNormalizer.normalize("be įtrūkimų, bet yra itrukimas ant vamzdžio");
        assertEquals(2, Keywords.CRACK.find(t).size());
        assertTrue(Keywords.CRACK.firstPositive(t) != null);
        assertNull(Keywords.CRACK.firstPositive(TextNormalizer.normalize("be įtrūkimų")));
    }
}
