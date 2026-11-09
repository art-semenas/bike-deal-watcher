package dev.bikemonitor.skelbiu;

import dev.bikemonitor.listing.Listing;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SkelbiuParserTest {

    private static String sample() throws Exception {
        try (var in = SkelbiuParserTest.class.getResourceAsStream("/sample.html")) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    @Test
    void parsesSampleCard() throws Exception {
        List<Listing> listings = new SkelbiuParser().parse(sample());

        assertEquals(1, listings.size());
        Listing l = listings.get(0);
        assertEquals(87038192L, l.externalId());
        assertEquals("https://www.skelbiu.lt/skelbimai/stellar-gravel-dviratis-87038192.html", l.url());
        assertEquals("Stellar Gravel dviratis", l.title());
        assertEquals(0, new BigDecimal("980").compareTo(l.price()));
        assertEquals("EUR", l.currency());
        assertEquals("Kaunas", l.city());
        assertEquals("prieš 8 val.", l.postedRelative());
        assertTrue(l.params().contains("Rėmo dydis: 51 cm"));
        assertEquals("https://skelbiu-img.dgn.lt/1_23_5163983240/stellar-gravel-dviratis.jpg", l.imageUrl());
    }

    @Test
    void keywordMatchIsCaseInsensitive() throws Exception {
        Listing l = new SkelbiuParser().parse(sample()).get(0);
        assertTrue(l.matches("GRAVEL"));
    }
}
