package dev.bikemonitor.alert;

import dev.bikemonitor.eval.attribute.Material;
import dev.bikemonitor.eval.price.PriceComparison;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;

class PriceNoteTest {

    @Test
    void aComponentLevelIsNotTakenForTheGroupsetOfTheBike() {
        assertEquals("цена примерно как у похожих: обычно просят 780 € (64 объявления с оборудованием похожего уровня: "
                        + "CUES, Tiagra, GRX 400, SRAM Apex; алюминий)",
                PriceNote.text(new PriceComparison(null, 1, Material.ALUMINIUM, 64, new BigDecimal("780"), -4)));
    }

    @Test
    void theSameModelIsNamed() {
        assertEquals("на 25% дешевле похожих: обычно просят 825 € (18 объявлений, Cube Nuroad, алюминий)",
                PriceNote.text(new PriceComparison("Cube Nuroad", null, Material.ALUMINIUM, 18, new BigDecimal("825"), -25)));
    }
}
