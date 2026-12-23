package dev.bikemonitor.skelbiu;

import dev.bikemonitor.listing.ListingDetails;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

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

    /** Markup copied from real pages of 22 December 2026. */
    private static String withStatus(String classes, String text) throws Exception {
        String page = sample().replace("<div class=\"item-title-container item-card \">",
                "<div class=\"item-title-container item-card disabled\"><div class=\"" + classes + "\">" + text + "</div>");
        assertTrue(page.contains(text));
        return page;
    }

    @Test
    void recognisesListingsThatAreNotForSaleAnyMore() throws Exception {
        for (String html : new String[]{
                withStatus("ad-status removed", "Skelbimas pašalintas."),
                withStatus("ad-status expired", "Skelbimo nr. 86981740 galiojimo laikas pasibaigęs."),
                withStatus("ad-status hidden", "Skelbimas paslėptas."),
                "<h1>Skelbimas yra blokuotas.</h1><p>Skelbimas Nr. 85849546 buvo blokuotas, kadangi skelbimo autorius "
                        + "pažeidė skelbimų talpinimo <a>taisykles</a>.</p>"}) {
            assertThrows(PageGoneException.class, () -> parser.parse(html), html);
        }
    }

    @Test
    void unknownStatusIsReportedNotTreatedAsGone() throws Exception {
        String html = withStatus("ad-status reserved", "Rezervuota");
        var e = assertThrows(IllegalStateException.class, () -> parser.parse(html));
        assertTrue(e.getMessage().contains("Rezervuota"));
    }

    @Test
    void sellerWritingTheSameWordsDoesNotCount() throws Exception {
        String html = sample().replace("Nauja grandinė.",
                "Skelbimas pašalintas. Skelbimas Nr. 123 buvo blokuotas, todėl keliu iš naujo.");
        assertTrue(parser.parse(html).description().contains("keliu iš naujo"));
    }

    @Test
    void rejectsPageThatIsNotAListing() {
        assertThrows(IllegalStateException.class,
                () -> parser.parse("<html><body>Please confirm you are human</body></html>"));
    }
}
