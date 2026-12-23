package dev.bikemonitor.alert;

import dev.bikemonitor.eval.attribute.BikeAttributesExtractor;
import dev.bikemonitor.eval.attribute.ListingInput;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class EquipmentNoteTest {

    /** gears is the field "Pavarų skaičius" of the site, null when the seller left it empty. */
    private static String note(String gears, String title, String description) {
        return EquipmentNote.text(new BikeAttributesExtractor().extract(new ListingInput(1, null, title, description,
                new BigDecimal("700"), "EUR", null, "gravel-krosiniai-dviraciai", List.of(),
                gears == null ? Map.of() : Map.of("Pavarų skaičius", gears))));
    }

    @Test
    void namesTheGroupsetOfTheAd() {
        assertEquals("Shimano CUES 2x10", note("20", "Canyon Endurace Allroad 2025",
                "Shimano CUES pavaru sistema 2x10.Stabdžiai diskiniai hidrauliniai Shimano CUES."));
        assertEquals("Shimano Claris", note(null, "Gravelis Bulls Grinder 1 58 cm", "Shimano Claris grupė."));
        assertEquals("Shimano GRX 2x12", note(null, "Connondale Topstone", "Pavarų sistema Shimano GRX 2x12"));
    }

    @Test
    void theTextSaysMoreAboutGearsThanTheField() {
        assertEquals("Shimano CUES 1x11", note("11", "Cube Nuroad", "Shimano Cues 1x11 pavarų sistema"));
        assertEquals("Shimano 105, 9 скоростей", note("9", "Triban Rc500", "Shimano 105 priekinis perjungiklis"));
        // the field and the text disagree
        assertEquals("Shimano CUES", note("12", "Cube Nuroad", "Shimano Cues 1x11 pavarų sistema"));
    }

    @Test
    void aGuessIsMarked() {
        assertEquals("Shimano GRX 2x10, вероятно GRX 400",
                note(null, "Kross Gravel", "Shimano GRX, 2x10 pavaros, hidrauliniai Shimano GRX stabdžiai"));
        assertEquals("Shimano GRX 400 2x10", note(null, "Kross Gravel", "Shimano GRX RX400, 2x10 pavaros"));
    }

    @Test
    void namesEveryGroupsetTheMostMentionedFirst() {
        assertEquals("Shimano GRX, SLX, 1x12", note(null, "Trek Diamant Nhoma Pro", """
                Kasetė: Shimano SLX M7100, 1x12
                Galinis perjungiklis: Shimano GRX RX822
                Rankenėlės: Shimano GRX RX610"""));
        assertEquals("SRAM Rival, GX, Shimano Deore",
                note(null, "Gravel dviratis", "Sram Rival rankenėlės, Sram GX perjungiklis, Shimano Deore kasetė"));
    }

    @Test
    void withoutAGroupsetOnlyTheGearsAreShown() {
        assertEquals("2x11", note(null, "Scott speedster gravel 30", "2x11 pavaros"));
        assertEquals("10 скоростей", note("10", "Triban Grvl 120 Gravel dviratis", "Puikios būklės"));
        assertNull(note(null, "Gravel dviratis", "Puikios būklės"));
    }
}
