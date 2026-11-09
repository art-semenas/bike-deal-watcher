package dev.bikemonitor.skelbiu;

import dev.bikemonitor.listing.ListingDetails;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class SkelbiuDetailParserTest {

    private final SkelbiuDetailParser parser = new SkelbiuDetailParser();

    private static String sample() throws Exception {
        try (var in = SkelbiuDetailParserTest.class.getResourceAsStream("/listing-sample.html")) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    @Test
    void parsesDetailsAndDescription() throws Exception {
        ListingDetails d = parser.parse(sample());

        assertEquals(8, d.details().size());
        assertEquals("52 cm", d.details().get("Rėmo dydis"));
        assertEquals("Hidrauliniai", d.details().get("Stabdžių tipas"));
        assertEquals("20", d.details().get("Pavarų skaičius"));
        assertEquals("10,85", d.details().get("Svoris, kg"));

        String[] lines = d.description().split("\n");
        assertEquals(9, lines.length);
        assertEquals("Aliuminis S dydžio rėmas, 170- 179cm ūgiui.", lines[0]);
        assertEquals("Shimano GRX, 2x10 pavaros, carbon šakė.", lines[2]);
        assertEquals("Nauja grandinė.", lines[8]);
    }

    @Test
    void rejectsPageThatIsNotAListing() {
        assertThrows(IllegalStateException.class,
                () -> parser.parse("<html><body>Please confirm you are human</body></html>"));
    }
}
