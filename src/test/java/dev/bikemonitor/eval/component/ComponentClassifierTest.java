package dev.bikemonitor.eval.component;

import dev.bikemonitor.eval.text.TextNormalizer;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ComponentClassifierTest {

    private static GroupsetInfo classify(String text) {
        return ComponentClassifier.classify(TextNormalizer.normalize(text));
    }

    @Test
    void shimanoGrxModels() {
        GroupsetInfo g = classify("Shimano GRX RX400 2x10, hidraulika");
        assertEquals("GRX", g.series());
        assertEquals("GRX RX400", g.model());
        assertEquals(1, g.exactLevel());
        assertEquals(2, classify("GRX RX610 1x12").exactLevel());
        assertEquals(3, classify("GRX RX820").exactLevel());
        assertEquals(2, classify("Shimano RX-600 priekinis").exactLevel());
    }

    @Test
    void grxDi2IsCheckedBeforeGrx() {
        GroupsetInfo g = classify("Shimano GRX Di2 elektroninė");
        assertEquals("GRX Di2", g.model());
        assertEquals(4, g.exactLevel());
        assertFalse(g.mixed());
    }

    @Test
    void grxWithoutModelHasNoExactLevel() {
        GroupsetInfo g = classify("Shimano GRX");
        assertEquals("GRX", g.series());
        assertNull(g.model());
        assertNull(g.exactLevel());
        assertEquals(1, g.levelMin());
        assertEquals(4, g.levelMax());
    }

    @Test
    void grxInferenceFromSpeedsIsMarkedAsInferred() {
        Drivetrain x10 = new Drivetrain(2, 10);
        GroupsetInfo g = ComponentClassifier.infer(classify("Shimano GRX"), x10);
        assertEquals("GRX RX400", g.model());
        assertEquals(1, g.exactLevel());
        assertTrue(g.inferred());

        GroupsetInfo twelve = ComponentClassifier.infer(classify("Shimano GRX"), new Drivetrain(1, 12));
        assertNull(twelve.exactLevel());
        assertEquals(2, twelve.levelMin());
        assertEquals(3, twelve.levelMax());
        assertTrue(twelve.inferred());

        GroupsetInfo eleven = ComponentClassifier.infer(classify("Shimano GRX"), new Drivetrain(2, 11));
        assertFalse(eleven.inferred());
    }

    @Test
    void apexXplrIsCheckedBeforeApex() {
        GroupsetInfo xplr = classify("SRAM Apex XPLR 12sp");
        assertEquals("Apex XPLR", xplr.model());
        assertEquals(2, xplr.exactLevel());
        GroupsetInfo apex = classify("SRAM Apex 1x10");
        assertEquals("Apex", apex.model());
        assertEquals(1, apex.exactLevel());
        assertEquals("Apex", classify("Apex 1x11 transmisija").model());
        assertEquals("Apex", classify("Sram Apex1 11-pavarų sistema").model());
    }

    @Test
    void shimano105NeedsShimanoContext() {
        assertEquals(2, classify("Shimano 105 R7000").exactLevel());
        assertEquals(2, classify("105 R7000 grupė").exactLevel());
        assertEquals(2, classify("Shimano 105permetejai").exactLevel());
        assertFalse(classify("Rėmo dydis 105 cm").isKnown());
        assertFalse(classify("Kaina 1105 eur").isKnown());
        assertFalse(classify("Shimano pedalai, kaina 105 eur").isKnown());
        assertFalse(classify("Atstumas 105 km").isKnown());
    }

    @Test
    void deoreXtIsCheckedBeforeDeore() {
        assertEquals(3, classify("Shimano Deore XT 1x11").exactLevel());
        assertEquals(2, classify("Shimano Deore 1x10").exactLevel());
        assertEquals(3, classify("Shimano SLX").exactLevel());
        assertFalse(classify("SLX").isKnown());
    }

    @Test
    void sramNeedsSramContext() {
        assertFalse(classify("Rival spalva").isKnown());
        assertEquals(2, classify("SRAM Rival AXS").exactLevel());
        assertEquals(3, classify("SRAM Force eTap").exactLevel());
        assertEquals(4, classify("SRAM Red AXS").exactLevel());
        assertEquals(4, classify("sram/red/etape/axs-1x11-speed").exactLevel());
        assertFalse(classify("red color frame").isKnown());
        assertEquals(2, classify("SRAM GX Eagle").exactLevel());
    }

    @Test
    void lowEndShimano() {
        assertEquals(0, classify("Shimano Claris 2x8").exactLevel());
        assertEquals(0, classify("Sora 2x9").exactLevel());
        assertEquals(1, classify("Shimano Tiagra").exactLevel());
        assertEquals(3, classify("Ultegra R8000").exactLevel());
        assertEquals(4, classify("Dura-Ace").exactLevel());
        assertEquals(1, classify("Shimano CUES 1x11").exactLevel());
    }

    @Test
    void mixedGroupsetsKeepTheRangeAndAreFlagged() {
        GroupsetInfo g = classify("GRX manetės ir Tiagra pavarų perjungėjas");
        assertTrue(g.mixed());
        assertTrue(g.partial());
        assertNull(g.exactLevel());
        assertEquals(1, g.levelMin());
        assertEquals(4, g.levelMax());
    }

    @Test
    void unknownIsNotGuessed() {
        assertFalse(classify("Trek Domane, Shimano pavaros").isKnown());
        assertFalse(classify("").isKnown());
    }
}
