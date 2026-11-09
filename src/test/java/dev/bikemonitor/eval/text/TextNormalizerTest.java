package dev.bikemonitor.eval.text;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TextNormalizerTest {

    @Test
    void foldsLithuanianDiacriticsAndKeepsTheOriginal() {
        NormalizedText t = TextNormalizer.normalize("Hidraulinės DISKINIAI stabdžiai, šakė, ūgiui");
        assertEquals("hidraulines diskiniai stabdziai, sake, ugiui", t.plain());
        assertEquals("Hidraulinės DISKINIAI stabdžiai, šakė, ūgiui", t.original());
        assertEquals(t.original().length(), t.plain().length());
        assertEquals(t.original().length(), t.lower().length());
    }

    @Test
    void decomposedLettersAreComposedFirst() {
        // "ė" written as "e" + combining dot above
        NormalizedText t = TextNormalizer.normalize("rem\u0117lis".replace("\u0117", "e\u0307"));
        assertEquals("remelis", t.plain());
        assertEquals(t.original().length(), t.plain().length());
    }

    @Test
    void matchPositionsGiveVerbatimEvidence() {
        NormalizedText t = TextNormalizer.normalize("Parduodu.\nKarboninė šakė, hidrauliniai stabdžiai!");
        int start = t.plain().indexOf("hidraulin");
        assertEquals("hidrauliniai", t.span(start, start + 12));
        assertTrue(t.snippet(start, start + 12, 10).contains("hidrauliniai stabdžiai"));
        // a snippet never crosses a line break
        assertTrue(!t.snippet(start, start + 12, 60).contains("Parduodu"));
    }

    @Test
    void normalizesQuotesDashesAndSpaces() {
        NormalizedText t = TextNormalizer.normalize("28\u2033\u00A0ratai 2\u00D710 \u2013 geri");
        assertEquals("28\" ratai 2x10 - geri", t.plain());
    }

    @Test
    void limitDoesNotSplitSurrogatePairs() {
        String s = "ab\uD83D\uDE00cd";
        assertEquals("ab", TextNormalizer.limit(s, 3));
        assertEquals("abcd", TextNormalizer.limit("abcd", 10));
    }

    @Test
    void detectsLanguage() {
        assertEquals("lt", TextNormalizer.detectLanguage("Parduodu gravel dviratį, hidrauliniai stabdžiai"));
        assertEquals("lt", TextNormalizer.detectLanguage("Parduodu dviratis, geros bukles"));
        assertEquals("en", TextNormalizer.detectLanguage("Gravel bike for sale, hydraulic brakes, good condition"));
        assertEquals("ru", TextNormalizer.detectLanguage("Продаю гравийный велосипед в хорошем состоянии"));
        assertEquals("unknown", TextNormalizer.detectLanguage("   "));
    }
}
