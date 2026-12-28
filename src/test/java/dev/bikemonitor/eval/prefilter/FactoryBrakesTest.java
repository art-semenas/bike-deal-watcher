package dev.bikemonitor.eval.prefilter;

import dev.bikemonitor.eval.attribute.ListingInput;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Brakes taken from the model when the seller only says "disc". Titles and texts are from real ads. */
class FactoryBrakesTest {

    private static final String GRAVEL = "gravel-krosiniai-dviraciai";

    private static PreFilterResult.Check brakes(MechanicalDiscPolicy policy, String title, String description,
                                                Map<String, String> details) {
        BuyerProfile p = new BuyerProfile(180, 3, new BigDecimal("300"), new BigDecimal("600"), new BigDecimal("800"),
                policy, MechanicalDiscPolicy.ACCEPT, MechanicalDiscPolicy.REVIEW, List.of(GRAVEL));
        ListingInput in = new ListingInput(0, null, title, description, new BigDecimal("700"), "EUR", null, GRAVEL,
                List.of(), details);
        return new PreFilter(p).evaluate(in).checks().stream().filter(c -> c.name().equals("brakes"))
                .findFirst().orElseThrow();
    }

    private static PreFilterResult.Check disc(String title, String description) {
        return brakes(MechanicalDiscPolicy.REJECT, title, description, Map.of("Stabdžių tipas", "Diskiniai"));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "Triban Grvl 120 Gravel dviratis           | 2024 metų Triban GRVL 120 dviratis, L dydis",
            "Triban Rc500                              | Įdėtas Shimano 105 priekinis pavarų perjungiklis",
            "Bergamont Gran Durance Rd 5               | bėgių permetėjas Shimano SORA, bėgiai 2x9, dydis 57",
            "Bergamont gran durance 4 gravel dviratis. | Pavaros 2x9",
            "Cube Nuroad (L)                           | Shimano Claris 2x8 pavaros",
            "Cube Nuroad Pro FE                        | Shimano Tiagra 2x10",
            "Cube Cross Race Gravel Superlite 56 dydis | 2024 metų modelis. Shimano Tiagra 2x10 grupė",
            "Trek domane 2026m. XL dydis               | 2x8s shimano claris bėgių sistema",
            "Scott Contessa Speedster Gravel 25 Eq     | Pravažiuota apie 5000 km",
            "Marin gestalt 2025 dviratis               | Shimano Claris 2x8 pavarų sistema",
            "Kona Rove Al650 Gravel dviratis           | geros būklės",
            "Kona Jake the Snake Vilnius               | Shimano 105 mechanizmai, 2017 metų modelis",
            "Dviratis Specialized 2018 Crux E5 ‘58     | 58 dydis",
            "Gravel Romet Boreas 1 su treniruokliu     | Sram Apex, 11-32T 10 speed",
            "Gravelis Bulls Grinder 1 58 cm            | Shimano Claris grupė",
            "Merida Silex 200 L. Karboninė šakė        | Shimano Sora, 2x9",
            "Cannondale Topstone                       | Shimano Sora 2x9"})
    void mechanicalModels(String title, String description) {
        PreFilterResult.Check c = disc(title, description);
        assertEquals("FAIL BRAKES_FACTORY_MECHANICAL", c.status() + " " + c.reasonCode());
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "Trek Checkpoint Alr 4               | 2024 m. Tvarkingas, prižiūrėtas dviratis",
            "Trek Domane AL 4                    | Viskas sutvarkyta, servisas padarytas",
            "KTM gravelator 25, 2026metu M dydis | Mazai naudotas be ibrezimu Kaunas",
            "Canyon inflite AL                   | SRAM Apex 1x11 pavarų grupė",
            "Cube Nuroad Pro dviratis            | Shimano Cues sistema 1x11",
            "Scott speedster gravel 30           | Shimano GRX 2x10"})
    void hydraulicModels(String title, String description) {
        PreFilterResult.Check c = disc(title, description);
        assertEquals("PASS BRAKES_FACTORY_HYDRAULIC", c.status() + " " + c.reasonCode());
    }

    /** Another version or another bike, or the ad leaves open which version it is. */
    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "Cube Nuroad Pro Fe gravelis               | Originalios priekinė ir galinė lempos",
            "Cube Nuroad Pro                           | Shimano Tiagra ir GRX pavaros",
            "Cube Nuroad One                           | 1x10",
            "Cube Cross Race                           | Shimano Tiagra 2x10",
            "Cube Cross Race 2015 m.                   | Shimano Tiagra 2x10",
            "Bergamont gran durance 4                  | geros būklės",
            "Bergamont Gran Durance Rd 5               | Shimano GRX 2x10",
            "Specialized 2018 Crux E5 Sport            | 58 dydis",
            "Specialized Crux E5                       | 58 dydis",
            "Kona Jake the Snake                       | 2018 metų modelis",
            "Kona Rove                                 | geros būklės",
            "Bulls Daily Grinder 1                     | Shimano Claris grupė",
            "Bulls Grinder 10                          | Shimano Claris grupė",
            "Cannondale Topstone Carbon                | Shimano Sora 2x9",
            "Giant Revolt 2                            | Shimano Sora 2x9",
            "Gravel dviratis Steven's Gavere           | Grx svaistikliai",
            "Scott speedster gravel 30                 | po pilno serviso",
            "Romet Boreas 1                            | Sram Apex 1x11",
            "Parduodu White GX dviratį                 | Shimano Claris",
            "Gravel dviratis                           | Panašus į Triban GRVL 120",
            "Triban Grvl 120                           | Uždėti nauji stabdžiai, L dydis",
            "Triban Grvl 120                           | Pakeisti galiniai diskiniai stabdžiai"})
    void staysUnclear(String title, String description) {
        PreFilterResult.Check c = disc(title, description);
        assertEquals("UNKNOWN BRAKES_DISC_TYPE_UNKNOWN", c.status() + " " + c.reasonCode());
    }

    @Test
    void theWordsOfTheSellerCountFirst() {
        assertEquals("BRAKES_HYDRAULIC_DISC", disc("Triban Grvl 120", "Hidrauliniai diskiniai stabdžiai").reasonCode());
        assertEquals("BRAKES_MECHANICAL", disc("Trek Checkpoint Alr 4", "Mechaniniai diskiniai stabdžiai").reasonCode());
    }

    /** TRP HY/RD: sellers call them hydraulic, mechanical or both. The model decides, unless the brakes were replaced. */
    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "Triban Grvl 520 – M dydis | Shimano 105 2x11 drivetrain",
            "Triban Grvl520            | Sram apex 1x11 TRP mechaniniai - hidrauliniai stabdžiai",
            "Triban Grvl 520           | Mechaniniai diskiniai stabdžiai",
            "Triban Rc520              | TRP diskiniai hidrauliniai stabdžiai Shimano 105 2x10"})
    void cableHydraulicBrakesHaveTheirOwnSetting(String title, String description) {
        PreFilterResult.Check c = brakes(MechanicalDiscPolicy.REJECT, title, description, Map.of());
        assertEquals("PASS BRAKES_FACTORY_CABLE_HYDRAULIC", c.status() + " " + c.reasonCode());
    }

    @Test
    void otherBrakesOnAModelWithCableHydraulicOnes() {
        assertEquals("BRAKES_HYDRAULIC_DISC", brakes(MechanicalDiscPolicy.REJECT, "Triban Grvl 520",
                "Uždėti nauji hidrauliniai stabdžiai", Map.of()).reasonCode());
        // an older road bike with rim brakes
        assertEquals("BRAKES_UNKNOWN", brakes(MechanicalDiscPolicy.REJECT, "Triban 520", "geras", Map.of()).reasonCode());
        assertEquals("BRAKES_RIM", brakes(MechanicalDiscPolicy.REJECT, "Triban Rc 520", "geras",
                Map.of("Stabdžių tipas", "Ratlankiniai")).reasonCode());
    }

    /** New pads, rotors or cables are service, the brakes are still the original ones. */
    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "Stabdžių diskai geros būklės, reikia pakeisti priekines ir galines stabdžių kaladėles",
            "Nauji stabdžių diskai",
            "Pakeista grandinė. Sureguliuoti stabdžiai"})
    void serviceIsNotAChange(String description) {
        assertEquals("BRAKES_FACTORY_MECHANICAL", disc("Triban Rc500", description).reasonCode());
    }

    @Test
    void theModelFieldCounts() {
        var details = Map.of("Modelis", "Carver Gravel 100 Street", "Gamintojas", "Kita", "Stabdžių tipas", "Diskiniai");
        assertEquals(CheckStatus.FAIL, brakes(MechanicalDiscPolicy.REJECT, "Gravel M dydis",
                "2024 metų modelis. 2x10 Shimano Tiagra grupė", details).status());
        assertEquals(CheckStatus.PASS, brakes(MechanicalDiscPolicy.REJECT, "Gravel dviratis", "geras",
                Map.of("Modelis", "Checkpoint ALR 4", "Gamintojas", "Trek")).status());
    }

    @Test
    void theNumberOfAllGearsTellsTheVersion() {
        assertEquals("BRAKES_FACTORY_MECHANICAL", brakes(MechanicalDiscPolicy.REJECT, "Bergamont gran durance 4 gravel dviratis.",
                "Nedaug naudotas", Map.of("Stabdžių tipas", "Diskiniai", "Pavarų skaičius", "18")).reasonCode());
        assertEquals("BRAKES_DISC_TYPE_UNKNOWN", brakes(MechanicalDiscPolicy.REJECT, "Bergamont gran durance 4 gravel dviratis.",
                "Nedaug naudotas", Map.of("Stabdžių tipas", "Diskiniai", "Pavarų skaičius", "20")).reasonCode());
    }

    /** Older ones have rim brakes, so without the word "disc" the type stays open. */
    @Test
    void modelWithARimVersionNeedsTheWordDisc() {
        assertEquals("BRAKES_UNKNOWN",
                brakes(MechanicalDiscPolicy.REJECT, "Trek Domane AL 4", "geras", Map.of()).reasonCode());
        assertEquals("BRAKES_FACTORY_MECHANICAL",
                brakes(MechanicalDiscPolicy.REJECT, "Triban Grvl 120", "geras", Map.of()).reasonCode());
    }

    @ParameterizedTest
    @CsvSource({"REJECT, FAIL", "REVIEW, UNKNOWN", "ACCEPT, PASS"})
    void theBuyerDecidesAboutMechanicalBrakes(MechanicalDiscPolicy policy, CheckStatus expected) {
        assertEquals(expected, brakes(policy, "Triban Grvl 120", "geras", Map.of()).status());
    }
}
