package dev.bikemonitor.eval.prefilter;

import dev.bikemonitor.eval.attribute.ListingInput;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PreFilterTest {

    private static final String GRAVEL = "gravel-krosiniai-dviraciai";
    private final PreFilter filter = new PreFilter(BuyerProfile.defaults());

    private PreFilterResult run(String title, String description, String price, String category) {
        return filter.evaluate(ListingInput.of(title, description, price, category));
    }

    private static PreFilterResult.Check check(PreFilterResult r, String name) {
        return r.checks().stream().filter(c -> c.name().equals(name)).findFirst().orElseThrow();
    }

    @Test
    void priceBounds() {
        assertEquals("PRICE_BELOW_MIN", check(run("Gravel", null, "250", GRAVEL), "price").reasonCode());
        assertEquals("PRICE_ABOVE_MAX", check(run("Gravel", null, "1200", GRAVEL), "price").reasonCode());
        assertEquals(CheckStatus.PASS, check(run("Gravel", null, "300", GRAVEL), "price").status());
        assertEquals(CheckStatus.PASS, check(run("Gravel", null, "1000", GRAVEL), "price").status());
        assertEquals(CheckStatus.UNKNOWN, check(run("Gravel", null, null, GRAVEL), "price").status());
        assertFalse(run("Gravel", null, "1200", GRAVEL).shouldExtract());
    }

    @Test
    void unknownIsNotFail() {
        PreFilterResult r = run("Gravel dviratis", null, "700", GRAVEL);
        assertEquals(CheckStatus.UNKNOWN, check(r, "brakes").status());
        assertEquals(CheckStatus.UNKNOWN, r.overall());
        assertTrue(r.shouldExtract());
    }

    @Test
    void mechanicalAndRimBrakesFail() {
        assertEquals(CheckStatus.FAIL, check(run("Gravel", "mechaniniai diskiniai stabdžiai", "700", GRAVEL), "brakes").status());
        assertEquals(CheckStatus.FAIL, check(run("Gravel", "v-brake stabdžiai", "700", GRAVEL), "brakes").status());
        assertEquals(CheckStatus.PASS, check(run("Gravel", "hidrauliniai diskiniai stabdžiai", "700", GRAVEL), "brakes").status());
        assertEquals(CheckStatus.UNKNOWN, check(run("Gravel", "diskiniai stabdžiai", "700", GRAVEL), "brakes").status());
    }

    @Test
    void conflictingBrakesAreUnknownNotFail() {
        PreFilterResult r = run("Gravel hidrauliniai diskiniai stabdžiai", "mechaniniai diskiniai stabdžiai", "700", GRAVEL);
        assertEquals("BRAKES_CONFLICT", check(r, "brakes").reasonCode());
        assertTrue(r.shouldExtract());
        assertTrue(r.warnings().contains("CONTRADICTION_BRAKES"));
    }

    @Test
    void wheels() {
        PreFilterResult w650 = run("Gravel", "650b ratai", "700", GRAVEL);
        assertEquals(CheckStatus.PASS, check(w650, "wheels").status());
        assertTrue(w650.warnings().contains("WHEEL_650B"));

        PreFilterResult w29 = run("Gravel", "29\" ratai", "700", GRAVEL);
        assertEquals(CheckStatus.UNKNOWN, check(w29, "wheels").status());
        assertTrue(w29.shouldExtract());

        assertEquals(CheckStatus.PASS, check(run("Gravel", "700c ratai", "700", GRAVEL), "wheels").status());
        assertEquals(CheckStatus.FAIL, check(run("Gravel", "20\" ratai", "700", GRAVEL), "wheels").status());
    }

    @Test
    void kidsWheelWithAdultFrameIsDataErrorNotFail() {
        ListingInput adult = new ListingInput(1, null, "Scott Speedster gravel", "Tvarkingas",
                new BigDecimal("550"), "EUR", "Vilnius", GRAVEL, List.of(),
                Map.of("Ratų dydis", "24″", "Rėmo dydis", "56 cm"));
        PreFilterResult r = filter.evaluate(adult);
        assertEquals("WHEELS_KIDS_SIZE_CONFLICT", check(r, "wheels").reasonCode());
        assertTrue(r.warnings().contains("WHEEL_SIZE_CONFLICT"));
        assertTrue(r.shouldExtract());

        ListingInput kid = new ListingInput(2, null, "Vaikiškas gravel", "Tvarkingas",
                new BigDecimal("250"), "EUR", "Vilnius", GRAVEL, List.of(),
                Map.of("Ratų dydis", "24″", "Rėmo dydis", "37 cm"));
        assertEquals("WHEELS_KIDS_SIZE", check(filter.evaluate(kid), "wheels").reasonCode());
    }

    @Test
    void conditionFailsAndWarnings() {
        assertEquals("CONDITION_PARTS_ONLY", check(run("Gravel", "parduodu dalims", "700", GRAVEL), "condition").reasonCode());
        assertEquals("CONDITION_NOT_WORKING", check(run("Gravel", "dviratis neveikia", "700", GRAVEL), "condition").reasonCode());
        assertEquals("CONDITION_ACCIDENT", check(run("Gravel", "po avarijos", "700", GRAVEL), "condition").reasonCode());

        PreFilterResult negated = run("Gravel", "nebuvo avarijų, be įtrūkimų, naudotas", "700", GRAVEL);
        assertEquals(CheckStatus.PASS, check(negated, "condition").status());
        assertTrue(negated.warnings().stream().noneMatch(w -> w.startsWith("CRACK")));

        PreFilterResult fall = run("Gravel", "kartą nukrito, naudotas", "700", GRAVEL);
        assertEquals(CheckStatus.PASS, check(fall, "condition").status());
        assertTrue(fall.warnings().contains("FALL_MENTIONED"));
    }

    @Test
    void brokenPartNeedsAQuestionAndIsNoReject() {
        for (String text : List.of("naudotas, neveikia pavaros", "Dviračio pavaros neveikia", "Dviratis turi sugadintą sriegį",
                "Dviračių arena nurodo remonto kainą 20 eur: Sugadinto švaistiklio sriegio remontas.")) {
            PreFilterResult.Check c = check(run("Gravel", text, "700", GRAVEL), "condition");
            assertEquals("CONDITION_BROKEN_PART", c.reasonCode(), text);
            assertEquals(CheckStatus.UNKNOWN, c.status());
        }
        for (String text : List.of("Dviratis yra sugedęs", "sugadintas dviratis", "The bike is not working")) {
            assertEquals("CONDITION_NOT_WORKING", check(run("Gravel", text, "700", GRAVEL), "condition").reasonCode(), text);
        }
    }

    @Test
    void typeByCategoryAndKeywords() {
        assertEquals("TYPE_BY_CATEGORY", check(run("Dviratis", null, "700", GRAVEL), "type").reasonCode());
        assertEquals("TYPE_OTHER_CATEGORY", check(run("Dviratis", null, "700", "miesto-dviraciai"), "type").reasonCode());
        // gravel bikes are found in other categories when the text says so
        assertEquals("TYPE_GRAVEL_KEYWORD",
                check(run("Cube Nuroad gravel", null, "700", "plento-sportiniai-dviraciai"), "type").reasonCode());
        assertEquals("TYPE_OTHER_KEYWORD", check(run("Vaikiškas dviratis", null, "700", GRAVEL), "type").reasonCode());
        assertEquals(CheckStatus.UNKNOWN, check(run("Dviratis", null, "700", null), "type").status());
        // an MTB word in the description does not override the gravel category
        assertEquals("TYPE_BY_CATEGORY", check(run("Dviratis", "tinka ir MTB trasoms", "700", GRAVEL), "type").reasonCode());
    }

    @Test
    void sizeLWithoutBrandIsNotFilteredHere() {
        PreFilterResult r = run("Gravel dydis L", "hidrauliniai diskiniai stabdžiai, 700c", "700", GRAVEL);
        assertTrue(r.shouldExtract());
        assertEquals("L", r.attributes().sizeLabel.value());
    }

    @Test
    void passWhenEverythingIsKnownAndFits() {
        ListingInput in = new ListingInput(1, null, "Cube Nuroad Pro gravel", "Hidrauliniai diskiniai stabdžiai, 700c, naudotas",
                new BigDecimal("770"), "EUR", "Kaunas", GRAVEL, List.of(), Map.of("Rėmo dydis", "56 cm"));
        PreFilterResult r = filter.evaluate(in);
        assertEquals(CheckStatus.PASS, r.overall());
        assertTrue(r.firstFail().isEmpty());
    }

    @Test
    void wheelSizeAloneDoesNotMakeAGravelBikeUnclear() {
        String good = "Hidrauliniai diskiniai stabdžiai, naudotas, dydis 56 cm";
        PreFilterResult missing = run("Cube Nuroad gravel", good, "700", GRAVEL);
        assertEquals("WHEELS_UNKNOWN", check(missing, "wheels").reasonCode());
        assertEquals(CheckStatus.PASS, missing.overall());

        PreFilterResult w29 = run("Cube Nuroad gravel", good + ", 29 colių ratai", "700", GRAVEL);
        assertEquals("WHEELS_29_NEEDS_CHECK", check(w29, "wheels").reasonCode());
        assertEquals(CheckStatus.PASS, w29.overall());

        assertEquals(CheckStatus.UNKNOWN, run("Cube Nuroad gravel", good, "700", "miesto-dviraciai").overall());
        assertEquals(CheckStatus.UNKNOWN, run("Cube Nuroad gravel", "naudotas, dydis 56 cm", "700", GRAVEL).overall());
    }

    @Test
    void firstFailIsReported() {
        PreFilterResult r = run("Gravel", "mechaniniai stabdžiai", "1500", GRAVEL);
        assertEquals(CheckStatus.FAIL, r.overall());
        assertEquals("price", r.firstFail().orElseThrow().name());
    }
}
