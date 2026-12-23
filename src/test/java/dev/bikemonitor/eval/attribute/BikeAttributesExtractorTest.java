package dev.bikemonitor.eval.attribute;

import dev.bikemonitor.eval.component.Brand;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BikeAttributesExtractorTest {

    private final BikeAttributesExtractor extractor = new BikeAttributesExtractor();

    /** The brakes of an ad whose field "Stabdžių tipas" says field. */
    private Fact<BrakeType> brakes(String field, String title, String description) {
        return extractor.extract(new ListingInput(1, null, title, description, new BigDecimal("700"), "EUR", null,
                "gravel-krosiniai-dviraciai", List.of(), Map.of("Stabdžių tipas", field))).brakes;
    }

    private static ListingInput listing(String title, String description) {
        return new ListingInput(1, "https://www.skelbiu.lt/skelbimai/x-1.html", title, description,
                new BigDecimal("780"), "EUR", "Šiauliai", "gravel-krosiniai-dviraciai", List.of(), Map.of());
    }

    @Test
    void realListingExample() {
        String description = """
                Aliuminis S dydžio rėmas, 170- 179cm ūgiui.
                Scott Speedster Gravel 30 - 2024m.
                Shimano GRX, 2x10 pavaros, carbon šakė.
                Syncros X25, 12x100/12x142 Thru Axle ratai.
                Diskiniai hidrauliniai Shimano GRX stabdžiai.
                Schwalbe G-One Bite 45c padangos.
                Naujas galinis žvaigždžių blokas.
                Naujos stabdžių kaladėlės.
                Nauja grandinė.""";
        ListingInput in = new ListingInput(1, null, "Scott Gravel", description, new BigDecimal("780"), "EUR",
                "Šiauliai", "gravel-krosiniai-dviraciai", List.of("Scott", "Naudotas", "Rėmo dydis: 52 cm", "28\u2033"),
                Map.of("Gamintojas", "Scott", "Rėmo dydis", "52 cm", "Rėmo medžiaga", "Aliuminis",
                        "Ratų dydis", "28\u2033", "Stabdžių tipas", "Hidrauliniai", "Pavarų skaičius", "20 ",
                        "Svoris, kg", "10,85 ", "Būklė", "Naudotas"));

        BikeAttributes a = extractor.extract(in);

        assertEquals("Scott", a.brand.value().name());
        assertEquals("Speedster Gravel 30", a.model.value());
        assertEquals(2024, a.modelYear.value());
        assertEquals(52, a.frameSizeCm.value());
        assertEquals(170, a.riderHeight.value().minCm());
        assertEquals(Material.ALUMINIUM, a.frameMaterial.value());
        assertEquals(Material.CARBON, a.forkMaterial.value());
        assertEquals(BrakeType.HYDRAULIC_DISC, a.brakes.value());
        assertEquals(WheelSize.W700C, a.wheelSize.value());
        assertEquals(45, a.tireWidthMm.value());
        assertEquals(Boolean.TRUE, a.thruAxles.value());
        assertEquals("2x10", a.drivetrain.value().label());
        assertEquals("GRX RX400", a.groupset.value().model());
        assertTrue(a.groupset.value().inferred());
        assertEquals(10.85, a.weightKg.value());
        assertEquals(Condition.USED, a.condition.value());
        assertEquals(BikeType.GRAVEL, a.bikeType.value());
        assertTrue(a.maintenanceEvidence.size() >= 1);
        assertTrue(a.contradictions.isEmpty(), a.contradictions.toString());
        // evidence is verbatim text from the listing
        assertTrue(description.contains(a.tireWidthMm.evidence()), a.tireWidthMm.evidence());
    }

    /** The brand of an ad whose field "Gamintojas" says maker. */
    private Fact<Brand> brand(String maker, String title, String description) {
        return extractor.extract(new ListingInput(1, null, title, description, new BigDecimal("700"), "EUR", null,
                "gravel-krosiniai-dviraciai", List.of(), Map.of("Gamintojas", maker))).brand;
    }

    @Test
    void brandOfAPartInTheDescriptionDoesNotMatter() {
        Fact<Brand> b = brand("Rondo", "Rondo Mylc XL", "Parduodu gravel dviratį. Cube Acid platforminiai pedalai.");
        assertEquals("Rondo", b.value().name());
        assertFalse(b.conflicting());
    }

    @Test
    void brandInTheDescriptionCountsWhenTheTitleHasNone() {
        assertTrue(brand("Specialized", "Dydis", "Tvarkingas BMC Streetracer SR01 dviratis.").conflicting());
    }

    /** A real ad: the maker is wrong, the model field names the right one. */
    @Test
    void anotherBrandInTheModelFieldMakesTheMakerUnclear() {
        assertTrue(brandWithModel("Canyon", "Gekko FORCE GRV").conflicting());
        assertFalse(brandWithModel("Canyon", "Canyon Grail").conflicting());
        assertFalse(brandWithModel("Scott", "Speedster Gravel 30").conflicting());
        Fact<Brand> diamant = brandWithModel("Trek", "Diamant 137");
        assertEquals("Diamant", diamant.value().name());
        assertFalse(diamant.conflicting());
    }

    private Fact<Brand> brandWithModel(String maker, String model) {
        return extractor.extract(new ListingInput(1, null, "Gravel dviratis", "Naudotas", new BigDecimal("700"), "EUR", null,
                "gravel-krosiniai-dviraciai", List.of(), Map.of("Gamintojas", maker, "Modelis", model))).brand;
    }

    @Test
    void brakeTypeAfterTheModelIsRead() {
        assertEquals(BrakeType.HYDRAULIC_DISC, brakes("Diskiniai", "Canyon Grail AL 6",
                "Rėmas: Canyon Grail AL Disc. Stabdžiai: Shimano GRX RX400, hidrauliniai").value());
        // the word is about the fork here
        assertEquals(BrakeType.DISC_UNSPECIFIED, brakes("Diskiniai", "Gravel",
                "Stabdžiai geri. Ratai 28, naujos padangos ir grandinė. Šakė hidraulinė.").value());
    }

    @Test
    void diamantIsSoldAsTrek() {
        Fact<Brand> b = brand("Trek", "Trek Diamant Nhoma Pro GRX 2x12 2026", "Labai mažai naudotas");
        assertEquals("Diamant", b.value().name());
        assertFalse(b.conflicting());
        assertTrue(brand("Trek", "Cube Nuroad", "Labai mažai naudotas").conflicting());
    }

    @Test
    void titleAndDescriptionDisagreeAboutSize() {
        BikeAttributes a = extractor.extract(listing("Cube Nuroad Pro size M", "Gerai prižiūrėtas. Dydis L."));
        assertEquals("L", a.sizeLabel.value()); // the description has priority
        assertTrue(a.sizeLabel.conflicting());
        assertEquals(1, a.contradictions.stream().filter(c -> c.attribute().equals("size_label")).count());
        Contradiction c = a.contradictions.get(0);
        assertEquals(Source.DESCRIPTION, c.sourceA());
        assertEquals(Source.TITLE, c.sourceB());
    }

    @Test
    void hydraulicInTitleAndMechanicalInDescriptionIsAContradiction() {
        BikeAttributes a = extractor.extract(listing("Gravel hidrauliniai diskiniai stabdžiai",
                "Aprašymas: mechaniniai diskiniai stabdžiai"));
        assertTrue(a.brakes.conflicting());
        assertTrue(a.contradictions.stream().anyMatch(c -> c.attribute().equals("brakes")));
    }

    @Test
    void genericDiscMentionIsCompatibleWithHydraulic() {
        BikeAttributes a = extractor.extract(listing("Gravel su diskiniais stabdžiais", "hidrauliniai diskiniai stabdžiai"));
        assertEquals(BrakeType.HYDRAULIC_DISC, a.brakes.value());
        assertFalse(a.brakes.conflicting());
    }

    @Test
    void tableValueBeatsTheTextButTheDisagreementIsKept() {
        ListingInput in = new ListingInput(1, null, "Gravel", "Hidrauliniai diskiniai stabdžiai",
                new BigDecimal("700"), "EUR", null, "gravel-krosiniai-dviraciai", List.of(),
                Map.of("Stabdžių tipas", "Mechaniniai"));
        BikeAttributes a = extractor.extract(in);
        assertEquals(BrakeType.MECHANICAL, a.brakes.value());
        assertEquals(Source.DETAILS_TABLE, a.brakes.source());
        assertTrue(a.brakes.conflicting());
    }

    @Test
    void textMakesTheDiscFieldExact() {
        Fact<BrakeType> hydraulic = brakes("Diskiniai", "Gravel Lapierre Crosshil 5.0",
                "Shimano GRX pavarų sistema * Hidrauliniai diskiniai stabdžiai");
        assertEquals(BrakeType.HYDRAULIC_DISC, hydraulic.value());
        assertEquals(Source.DESCRIPTION, hydraulic.source());
        assertTrue(hydraulic.evidence().contains("Hidrauliniai"), hydraulic.evidence());
        assertFalse(hydraulic.conflicting());

        assertEquals(BrakeType.MECHANICAL_DISC, brakes("Diskiniai", "Kona Rove Gravel 54cm",
                "Shimano Claris Mechaniniai diskiniai stabdžiai.").value());
        assertEquals(BrakeType.MECHANICAL_DISC, brakes("Mechaniniai", "Cube Nuroad One 28er M 1x10s 2025",
                "Shimano mechaniniai diskiniai stabdžiai").value());
        // nothing more exact in the text: still to be asked
        assertEquals(BrakeType.DISC_UNSPECIFIED, brakes("Diskiniai", "Marin Gestalt", "Diskiniai stabdžiai").value());
    }

    @Test
    void discFieldAndMechanicalTextAgree() {
        Fact<BrakeType> b = brakes("Diskiniai", "Merida Cx100, L, dydis, aliumas", "Stabdžiai mechaniniai. Priekine žvaigžde 40");
        assertEquals(BrakeType.MECHANICAL_DISC, b.value());
        assertFalse(b.conflicting());
    }

    @Test
    void discFieldDoesNotHideADisagreementBetweenTextAndTitle() {
        assertTrue(brakes("Diskiniai", "Gravel, mechaniniai diskiniai stabdžiai", "Hidrauliniai diskiniai stabdžiai").conflicting());
        assertTrue(brakes("Diskiniai", "Gravel", "V-brake stabdžiai").conflicting());
        assertTrue(brakes("Hidrauliniai", "Kona Ouroboros 28er S 1x10s 2026", "TRP mechaniniai diskiniai stabdžiai").conflicting());
    }

    @Test
    void mechanicalGearsAreNotMechanicalBrakes() {
        assertEquals(BrakeType.DISC_UNSPECIFIED, brakes("Diskiniai", "Cannondale Topstone Carbon 4 2023",
                "Pavaros: Shimano GRX 400 (mechaninės), FSA švaistikliai Stabdžiai: diskiniai").value());
        // the real ad also names the brakes, and GRX brakes are always hydraulic
        assertEquals(BrakeType.HYDRAULIC_DISC, brakes("Diskiniai", "Cannondale Topstone Carbon 4 2023",
                "Pavaros: Shimano GRX 400 (mechaninės), FSA švaistikliai Stabdžiai: Shimano GRX 400 diskiniai").value());
    }

    @Test
    void brakeModelThatContradictsTheFieldIsAContradiction() {
        assertTrue(brakes("Hidrauliniai", "Gravel", "Stabdžiai: TRP Spyre").conflicting());
        assertTrue(brakes("Mechaniniai", "Gravel", "Stabdžiai: Shimano GRX").conflicting());
        assertEquals(BrakeType.MECHANICAL_DISC, brakes("Diskiniai", "Gravel Corratec Allroad Travel 2 28\"",
                "Stabdžiai: Tektro Spyre Disc, 160 mm").value());
    }

    @Test
    void grxInTitleAndTiagraInDescriptionDoNotOverlap() {
        BikeAttributes a = extractor.extract(listing("Gravel Shimano Tiagra", "Pavaros Shimano Tiagra 2x10"));
        assertEquals(1, a.groupset.value().exactLevel());
        BikeAttributes b = extractor.extract(listing("Gravel Shimano Ultegra", "Pavaros Shimano Sora 2x9"));
        assertTrue(b.contradictions.stream().anyMatch(c -> c.attribute().equals("groupset")));
    }

    @Test
    void grxIsInferredFromTheDrivetrainOfAnotherSource() {
        BikeAttributes a = extractor.extract(listing("Gravel Shimano GRX", "2x10 pavaros"));
        assertEquals("GRX RX400", a.groupset.value().model());
        assertTrue(a.groupset.value().inferred());
    }

    @Test
    void gravelAnywhereBeatsOtherTypeWords() {
        BikeAttributes a = extractor.extract(listing("Dviratis", "Gravel, tinka ir MTB trasoms"));
        assertEquals(BikeType.GRAVEL, a.bikeType.value());
    }

    @Test
    void missingTextIsHandled() {
        BikeAttributes a = extractor.extract(new ListingInput(1, null, "Dviratis", null, null, null, null, null,
                null, null));
        assertFalse(a.brakes.known());
        assertNull(a.condition.value());
        assertTrue(a.signals.isEmpty());
    }
}
