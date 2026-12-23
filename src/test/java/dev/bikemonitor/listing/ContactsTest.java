package dev.bikemonitor.listing;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/** The numbers are made up, the surrounding texts and the part codes are real. */
class ContactsTest {

    @ParameterizedTest
    @ValueSource(strings = {"+37060000000", "+370 600 00000", "+370 600 00 000", "+370600 00000", "+370 (600) 00-000",
            "0037060000000", "370 600 00000", "8 600 00000", "860000000", "8-600-00000", "(8 600) 00000", "060000000", "O60000000",
            "60000000", "600 00000", "(8 5) 200 0000", "(8-37) 200000", "+49 151 00000000", "someone.1@example.com"})
    void removesPhonesAndEmails(String contact) {
        assertEquals("Vilnius. Tel.: [kontaktas]", Contacts.remove("Vilnius. Tel.: " + contact));
        assertEquals("[kontaktas], galima derėtis", Contacts.remove(contact + ", galima derėtis"));
    }

    @Test
    void unusualGroupingNeedsAWordBefore() {
        assertEquals("Skambinti [kontaktas]", Contacts.remove("Skambinti 600 00 000"));
        assertEquals("https://wa.me/[kontaktas]", Contacts.remove("https://wa.me/37060000000"));
        assertEquals("grupė 600 10 420", Contacts.remove("grupė 600 10 420"));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "Shimano GRX RX600 2x11, kasetė 11-42T, ratai 700x40C",
            "Shimano GRX 600/810, 2x11 pavarų",
            "Pavaros 11,13,15,17,19,21,24,28,32",
            "Garantija iki 2027-05-14, pirktas 2025.06.12",
            "Rida 8 600 km, kaina 650 €, 2026-2027 metų",
            "L dydis (tinka apie 175–185 cm ūgiui), rėmas 56 cm",
            "Merida Silex+ 6000 (2020) - Dydis M",
            "https://www.canyon.com/en/gravel/60000000.html?article=299000000",
            "https://www.ktm-bikes.at/bikes/detail/x-strada-master-12-g-2022",
            "Padangos 40-622, 45-622 / 28x1.75, SM-RT 64 160/160"})
    void keepsOtherNumbers(String text) {
        assertEquals(text, Contacts.remove(text));
    }

    @Test
    void missingTextStaysMissing() {
        assertNull(Contacts.remove(null));
    }
}
