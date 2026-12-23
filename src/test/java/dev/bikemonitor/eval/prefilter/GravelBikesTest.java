package dev.bikemonitor.eval.prefilter;

import dev.bikemonitor.eval.attribute.ListingInput;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Real titles from the mountain, city, hybrid, road and electric categories. */
class GravelBikesTest {

    private static boolean looks(String title, String... params) {
        return GravelBikes.looksGravel(title, List.of(params));
    }

    @Test
    void findsGravelBikesByWordOrModel() {
        assertTrue(looks("Steven Gavere dviratis (beveik nevažinėtas)", "Stevens Gavere", "Naudotas"));
        assertTrue(looks("Lengvas Gravel dviratis Orro Terra", "Kita"));
        assertTrue(looks("Marin Four Corners Gravelis", "Marin Marin four corners"));
        assertTrue(looks("White CX Pro plento / cyclocross dviratis", "WHITE"));
        assertTrue(looks("Cube Cross Race Pro", "Cube"));
        assertTrue(looks("Plento dviratis", "Giant Revolt", "Naudotas"));
        assertTrue(looks("Canyon Grizl CF SL 8 Carbon, M", "Canyon Grizl CF SL 8"));
    }

    @Test
    void leavesOutOtherBikes() {
        assertFalse(looks("Haibike full suspension, Bosch CX", "Haibike"));
        assertFalse(looks("Vyriskas Carrera dviratis crossbike", "Carrera CROSSFIRE II"));
        assertFalse(looks("Kettler Globe Traveller 29\" turistinis dviratis", "Krosinis"));
        assertFalse(looks("Originalus Ferrari CX-60 kalnu dviratis", "Kita CX-60"));
        assertFalse(looks("Naudotas puikus dviratis Univega Rover350", "Kita UNIVEGA ROVER-35"));
        assertFalse(looks("Dviratis tinka iki 170 ugiui", "Universalios Dviratis ST 26\" Discovery PRESTIGE MAN"));
        // road models of brands that also make gravel bikes
        assertFalse(looks("Scott Speedster 20", "Scott Speedster"));
        assertFalse(looks("Canyon Endurace CF 7", "Canyon"));
        assertFalse(looks("Trek Domane AL 2", "Trek Domane"));
    }

    @Test
    void leavesOutElectricBikesAndWantedAds() {
        assertFalse(looks("Elektrinis gravel dviratis Merida esilex+600", "Merida esilex+600"));
        assertFalse(looks("Prophete Graveler Big&fast E-MTB", "Prophete Graveler E-MTB"));
        assertFalse(looks("Canyon Grail:on", "Canyon GRAIL:ON R068"));
        assertFalse(looks("Cannondale Topstone Neo Sl2", "Cannondale"));
        assertFalse(looks("Perku dviračius MTB, gravel, miesto, hibridai", "Naudotas"));
    }

    @Test
    void modelIsEnoughForTheTypeOutsideTheGravelCategory() {
        PreFilter filter = new PreFilter(BuyerProfile.defaults());
        String good = "Hidrauliniai diskiniai stabdžiai, 700c, tinka 175-185 cm ūgiui";
        ListingInput gavere = new ListingInput(1, null, "Steven Gavere dviratis (beveik nevažinėtas)", good,
                new BigDecimal("700"), "EUR", "Vilnius", null, List.of("Stevens Gavere", "Naudotas"), Map.of());
        assertEquals(CheckStatus.PASS, filter.evaluate(gavere).overall());

        // the seller calls it a road bike
        ListingInput revolt = new ListingInput(2, null, "Plento dviratis", good, new BigDecimal("650"), "EUR", "Vilnius",
                null, List.of("Giant Revolt", "Naudotas"), Map.of());
        assertEquals(CheckStatus.PASS, filter.evaluate(revolt).overall());

        ListingInput onlyInModelField = new ListingInput(3, null, "Dviratis 2025m", good, new BigDecimal("700"), "EUR",
                "Vilnius", null, List.of("Kita Gravel", "Naudotas"), Map.of());
        assertEquals(CheckStatus.PASS, filter.evaluate(onlyInModelField).overall());
    }
}
