package dev.bikemonitor.eval.attribute;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Phrases are taken from real ads. */
class UsageFactsTest {

    private static UsageFacts read(String text) {
        ListingInput in = ListingInput.of("Gravel dviratis", text, "700", null);
        return UsageFacts.read(in, new BikeAttributesExtractor().extract(in));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "Pravažiuota apie 5000 km, pirktas naujas | 5000",
            "Rida: apie 3 800 km | 3800",
            "Rida – apie 1 000 km. | 1000",
            "rida iki 2k (puse ant treniruoklio) | 2000",
            "Rida 1800-1900km | 1800",
            "Važinėtas sezoną, prasukta apie 1k km | 1000",
            "Bendrai numinti apie 6500 km | 6500",
            "Ypač retas. 1400km rida | 1400",
            "Rida – tik 722 km | 722",
            "važiavau per pastaruosius du metus apie 10,000km~ | 10000",
            "Rida 2000 | 2000"})
    void readsMileageOfTheBike(String text, int km) {
        assertEquals(km, read(text).mileageKm());
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "geros būklės, po pilno serviso pravažiuota ~500km",
            "Pakeistos padangos, kuriomis dabar pravaziuota 50km",
            "Padangos naujos, su galine pravažiuota 100-200km",
            "dedame naują grandinę, kasetę. Pravažiuota su jais iki 100km",
            "neseniai pirktos naujos ir pravažiuoja apie 1200km su jomis",
            "Prieš 500 km keista grandinė ir kasetė",
            "naujos padangos (nenuvažiavusios 500km)",
            "elektrinį dviratį gaunate - 100km GARANTIJA"})
    void mileageOfPartsIsNotTheBikes(String text) {
        assertNull(read(text).mileage(), text);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "Pakeistas vairas į labai patogų gravelinį vairą",
            "Vairas 46cm, Gianto, bet pridesiu originalu Syncrosso 42cm",
            "Prikinė šakė pakeista pagal BMC recall",
            "Perdarytas Niner RLT į flatbar vairą",
            "Pakeistas vasarą švaistiklis iš Praxis į Shimano GRX"})
    void findsChangedParts(String text) {
        assertNotNull(read(text).changedParts(), text);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "Pakeista grandinė, kasetė ir stabdžių kaladėlės",
            "Pakeisti vairo ir pėdalinės guoliai",
            "Pakeista vairo juosta",
            "Rėmas 56\nNesenai pakeisti galiniai guoliai",
            "Rėmas 56 Nesenai pakeisti galiniai guoliai",
            "Kartu pridedu ir originalias gravel padangas",
            "padangos perdarytos į „Tubeless“",
            "Taip pat pridedama originali dėžutė su priedais",
            "Niekas nekeista ir neperdaryta"})
    void normalServiceIsNotAChange(String text) {
        assertNull(read(text).changedParts(), text);
    }

    @Test
    void readsYearDocumentsAndGroupsetAge() {
        assertTrue(read("Pirktas naujas 2025-06").yearStated());
        assertFalse(read("2026-06 pakeista grandinė").yearStated());
        assertTrue(read("Yra pirkimo čekis").documents());
        assertFalse(read("Dokumentų nėra").documents());
        assertNotNull(read("Shimano 105 2x11").oldGroupset());
        assertNull(read("Shimano 105 2x12").oldGroupset());
        assertNull(read("Shimano GRX, Ultegra 2x11").oldGroupset());
        assertNull(read("Iškyša 105 mm, 2x11").oldGroupset());
    }
}
