package dev.bikemonitor.eval.attribute;

import dev.bikemonitor.eval.component.BrandTier;
import dev.bikemonitor.eval.component.DrivetrainParser;
import dev.bikemonitor.eval.text.TextNormalizer;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AttributeExtractorTest {

    private static BikeAttributes text(String s) {
        return AttributeExtractor.fromText(TextNormalizer.normalize(s), Source.DESCRIPTION);
    }

    @Test
    void brakes() {
        assertEquals(BrakeType.HYDRAULIC_DISC, text("Hidrauliniai diskiniai stabdžiai").brakes.value());
        assertEquals(BrakeType.HYDRAULIC_DISC, text("hidrauliniai stabdziai").brakes.value());
        assertEquals(BrakeType.MECHANICAL_DISC, text("mechaniniai diskiniai stabdžiai").brakes.value());
        assertEquals(BrakeType.MECHANICAL, text("mechaniniai stabdžiai").brakes.value());
        assertEquals(BrakeType.MECHANICAL_DISC, text("mechaninė diskinių stabdžių sistema").brakes.value());
        assertEquals(BrakeType.MECHANICAL_DISC, text("mechaninis diskinis stabdis").brakes.value());
        assertEquals(BrakeType.MECHANICAL_DISC, text("Tektro C550 mechanical disc brake").brakes.value());
        assertEquals(BrakeType.RIM, text("V-brake stabdžiai").brakes.value());
        assertEquals(BrakeType.DISC_UNSPECIFIED, text("diskiniai stabdžiai").brakes.value());
        assertFalse(text("Parduodu gravel dviratį").brakes.known());
    }

    @Test
    void negatedOrUnrelatedBrakeWordsAreNotUsed() {
        assertFalse(text("ne mechaniniai, o ne hidrauliniai").brakes.known());
        assertFalse(text("mechaninis pavarų perjungimas").brakes.known());
        // the gears are mechanical, about the brakes the seller says only "disc"
        assertEquals(BrakeType.DISC_UNSPECIFIED, text("mechaninis perjungimas, diskiniai stabdžiai").brakes.value());
        assertEquals(BrakeType.DISC_UNSPECIFIED, text("SRAM Rival 1x mechaninė grupė, diskiniai stabdžiai").brakes.value());
        assertEquals(BrakeType.DISC_UNSPECIFIED, text("mechanical shifting, disc brakes").brakes.value());
        assertEquals(BrakeType.HYDRAULIC_DISC, text("GRX mechaninė pavarų grupė, hidrauliniai diskiniai stabdžiai").brakes.value());
        assertEquals(BrakeType.HYDRAULIC_DISC, text("hidrauliniai diskiniai, nemechaniniai stabdžiai").brakes.value());
    }

    @Test
    void conflictingBrakeStatementsInOneTextGiveUnknownWithConflictFlag() {
        Fact<BrakeType> f = text("priekyje hidrauliniai stabdžiai, gale mechaniniai stabdžiai").brakes;
        assertFalse(f.known());
        assertTrue(f.conflicting());
    }

    /** The seller names only the model of the brakes. Wording from real ads. */
    @Test
    void brakeModelsThatAreAlwaysMechanicalOrHydraulic() {
        assertEquals(BrakeType.MECHANICAL_DISC, text("Stabdžiai: Tektro Spyre Disc, 160 mm").brakes.value());
        assertEquals(BrakeType.MECHANICAL_DISC, text("Fuji Jari 2.3 Gravel 58 cm / XL, Trp Spyre C").brakes.value());
        assertEquals(BrakeType.MECHANICAL_DISC, text("Stabdžių sistema TEKTRO MD-C511").brakes.value());
        assertEquals(BrakeType.HYDRAULIC_DISC, text("Stabdžių sistema (V) TEKTRO HD-R280").brakes.value());
        assertEquals(BrakeType.HYDRAULIC_DISC, text("Pavarų sistema ir stabdžiai: Shimano GRX").brakes.value());
        assertEquals(BrakeType.HYDRAULIC_DISC, text("Pavaros ir stabdžiai GRX").brakes.value());
        assertEquals(BrakeType.HYDRAULIC_DISC, text("Shimano GRX 810 bėgių sistema, Shimano GRX stabdžiai bei rankenėlės").brakes.value());
        assertEquals(BrakeType.HYDRAULIC_DISC, text("Shimano GRX stabdžių sistema").brakes.value());
        assertTrue(text("Hidrauliniai stabdžiai, TRP Spyre").brakes.conflicting());
    }

    @Test
    void grxGearsSayNothingAboutTheBrakes() {
        for (String s : List.of("Shimano GRX 2x10, diskiniai stabdžiai", "Diskiniai stabdžiai Shimano GRX 2x10 pavaros",
                "Diskiniai stabdžiai - Shimano GRX, 2x11", "Diskiniai stabdžiai\nShimano GRX", "Grupė: Shimano GRX Stabdžiai: diskiniai",
                "Diskiniai stabdžiai Shimano GRX komplektacija", "Sistema GRX 1-11 diskiniai stabdžiai")) {
            assertEquals(BrakeType.DISC_UNSPECIFIED, text(s).brakes.value(), s);
        }
        assertEquals(BrakeType.MECHANICAL_DISC, text("Pavaros Shimano GRX Stabdžiai mechaniniai diskiniai").brakes.value());
    }

    /** From a real ad: the last words are about the brakes of other bikes. */
    @Test
    void brakesInAComparisonAreNotTheBrakesOfThisBike() {
        assertEquals(BrakeType.MECHANICAL_DISC, text("Įprasta komplektacija: mechaniniai diskiniai stabdžiai ir 35 mm padangos. "
                + "Mažesnė stabdymo galia bei tikslumas, palyginti su hidrauliniais diskiniais stabdžiais.").brakes.value());
        assertEquals(BrakeType.HYDRAULIC_DISC, text("Hidrauliniai stabdžiai, lyginant su mechaniniais stabdžiais, geresni").brakes.value());
    }

    @Test
    void wheelSizes() {
        assertEquals(WheelSize.W700C, text("700c ratai").wheelSize.value());
        assertEquals(WheelSize.W700C, text("28 colių ratai").wheelSize.value());
        assertEquals(WheelSize.W700C, text("28\u2033 ratai").wheelSize.value());
        assertEquals(WheelSize.W650B, text("650b ratai").wheelSize.value());
        assertEquals(WheelSize.W29, text("29\" ratai").wheelSize.value());
        assertEquals(WheelSize.W27_5, text("27,5\" ratai").wheelSize.value());
        assertEquals(WheelSize.KIDS, text("20\" ratai").wheelSize.value());
        assertFalse(text("kaina 28 eur").wheelSize.known());
    }

    @Test
    void wheelMentionsOf700cAnd29AreNotAContradiction() {
        assertFalse(text("700c ratai, 29\" rimas").wheelSize.conflicting());
        assertTrue(text("700c ratai, taip pat 650b ratai").wheelSize.conflicting());
    }

    @Test
    void tireWidthIsTheInstalledWidth() {
        assertEquals(45, text("Schwalbe G-One Bite 45c padangos").tireWidthMm.value());
        assertEquals(38, text("700x38c padangos").tireWidthMm.value());
        assertEquals(40, text("40 mm padangos").tireWidthMm.value());
        assertEquals(35, text("tire 35-622").tireWidthMm.value());
        assertFalse(text("padangos geros").tireWidthMm.known());
    }

    @Test
    void frameSize() {
        assertEquals(56, text("Rėmo dydis: 56 cm").frameSizeCm.value());
        assertEquals(54, text("Dydis 54").frameSizeCm.value());
        assertEquals(52, text("52 cm rėmas").frameSizeCm.value());
        assertEquals("L", text("Dydis L").sizeLabel.value());
        assertEquals("XL", text("XL dydžio rėmas").sizeLabel.value());
        assertEquals("M", text("frame size M").sizeLabel.value());
        assertFalse(text("rėmas stipras").sizeLabel.known());
        assertFalse(text("Kaina 55 eur").frameSizeCm.known());
    }

    /** Wording from real ads. */
    @Test
    void frameSizeInCmNextToTheLetter() {
        BikeAttributes giant = text("mazai naudotas 57cm-XL remo dydis");
        assertEquals(57, giant.frameSizeCm.value());
        assertEquals("XL", giant.sizeLabel.value());
        BikeAttributes gt = text("Rėmas – M (55) dydžio");
        assertEquals(55, gt.frameSizeCm.value());
        assertEquals("M", gt.sizeLabel.value());
        assertEquals(57, text("Aliuminis 57cm/L dydžio rėmas").frameSizeCm.value());
        assertEquals(61, text("Rėmo dydis XL - 61 cm").frameSizeCm.value());
        assertEquals("L", text("L rėmo dydis").sizeLabel.value());

        // two sizes, a price and tyres
        assertFalse(text("Rėmo dydis S (47/51 cm)").frameSizeCm.known());
        assertFalse(text("Dydis M (54cm-56cm)").frameSizeCm.known());
        assertFalse(text("Dydis M - 50 eur").frameSizeCm.known());
        assertFalse(text("Dydis M - 45 mm padangos").frameSizeCm.known());
    }

    @Test
    void riderHeightRange() {
        HeightRange r = text("Aliuminis S dydžio rėmas, 170- 179cm ūgiui.").riderHeight.value();
        assertEquals(170, r.minCm());
        assertEquals(179, r.maxCm());
        assertTrue(text("ūgiui 175-190").riderHeight.value().contains(180));
        assertFalse(text("175-190").riderHeight.known());
    }

    @Test
    void materialsAreAssignedToTheRightPart() {
        BikeAttributes a = text("Karboninė šakė, aliuminis rėmas");
        assertEquals(Material.CARBON, a.forkMaterial.value());
        assertEquals(Material.ALUMINIUM, a.frameMaterial.value());

        BikeAttributes onlyFork = text("karboninė šakė");
        assertEquals(Material.CARBON, onlyFork.forkMaterial.value());
        assertFalse(onlyFork.frameMaterial.known());
        assertEquals(Material.CARBON, text("carbon frame, alloy fork").frameMaterial.value());
        assertEquals(Material.STEEL, text("rėmas: plienas").frameMaterial.value());
    }

    @Test
    void conditionAndNegation() {
        assertEquals(Condition.USED, text("naudotas dviratis").condition.value());
        assertEquals(Condition.NEW, text("nenaudotas").condition.value());
        assertEquals(Condition.LIKE_NEW, text("apynaujo stovio").condition.value());
        assertEquals(Condition.NEW, text("naujas dviratis, dėžėje").condition.value());
        assertFalse(text("nauja grandinė").condition.known());
    }

    @Test
    void signalsKeepNegation() {
        BikeAttributes a = text("po avarijos, be įtrūkimų, nenukrito");
        assertTrue(a.hasSignal(SignalType.CRASH));
        assertFalse(a.hasSignal(SignalType.CRACK));
        assertFalse(a.hasSignal(SignalType.FALL));
        assertTrue(text("parduodu dalims").hasSignal(SignalType.PARTS_ONLY));
        assertTrue(text("neveikia pavaros").hasSignal(SignalType.BROKEN));
        assertFalse(text("neveikia pavaros").hasSignal(SignalType.NOT_WORKING));
        assertTrue(text("yra įlenkimas ant vamzdžio").hasSignal(SignalType.DENT));
    }

    @Test
    void triStateAbsenceIsNotFalse() {
        assertNull(text("Parduodu gravel dviratį").hasReceipt.value());
        assertEquals(Boolean.TRUE, text("Čekis yra").hasReceipt.value());
        assertEquals(Boolean.FALSE, text("Čekio nėra").hasReceipt.value());
        assertEquals(Boolean.FALSE, text("be čekio").hasReceipt.value());
        assertEquals(Boolean.TRUE, text("galima derėtis").negotiable.value());
        assertEquals(Boolean.TRUE, text("galiu išsiųsti").deliveryAvailable.value());
        assertEquals(Boolean.FALSE, text("nesiunčiu").deliveryAvailable.value());
        assertEquals(Boolean.TRUE, text("pedalus pridėsiu").pedalsIncluded.value());
        assertEquals(Boolean.TRUE, text("garantija 2 metai").hasWarranty.value());
    }

    @Test
    void thruAxles() {
        assertEquals(Boolean.TRUE, text("storos ašys").thruAxles.value());
        assertEquals(Boolean.TRUE, text("ratai 12x100/12x142").thruAxles.value());
        assertEquals(Boolean.TRUE, text("Thru Axle ratai").thruAxles.value());
        assertFalse(text("ratai geri").thruAxles.known());
    }

    @Test
    void drivetrain() {
        assertEquals("2x10", text("Shimano GRX 2x10").drivetrain.value().label());
        assertEquals("1x12", text("1 x 12").drivetrain.value().label());
        assertEquals("11-speed", text("11 speed kasetė").drivetrain.value().label());
        assertEquals("2x10", text("20 pavarų").drivetrain.value().label());
        assertFalse(text("ratai 12x100/12x142").drivetrain.known());
        assertEquals(10, DrivetrainParser.fromGearCount("10 ", Source.DETAILS_TABLE).value().speeds());
        assertEquals("2x11", DrivetrainParser.fromGearCount("22", Source.DETAILS_TABLE).value().label());
    }

    @Test
    void yearBrandModelAndType() {
        assertEquals(2024, text("Scott Speedster Gravel 30 - 2024m.").modelYear.value());
        assertEquals(2025, text("modelis 2025").modelYear.value());
        assertFalse(text("kaina 2025 eur").modelYear.known());
        assertEquals(2026, AttributeExtractor.fromText(TextNormalizer.normalize("Cube Nuroad Pro 2026"),
                Source.TITLE).modelYear.value());

        BikeAttributes t = AttributeExtractor.fromText(TextNormalizer.normalize("Cube Nuroad Pro 2026 size L"), Source.TITLE);
        assertEquals("Cube", t.brand.value().name());
        assertEquals(BrandTier.TOP, t.brand.value().tier());
        assertEquals("Nuroad Pro", t.model.value());
        assertEquals("L", t.sizeLabel.value());

        assertEquals(BikeType.GRAVEL, text("gravel dviratis").bikeType.value());
        assertEquals(BikeType.CYCLOCROSS, text("krosinis dviratis").bikeType.value());
        assertEquals(BikeType.KIDS, text("vaikiškas dviratis").bikeType.value());
        assertEquals(BikeType.MTB, text("kalnų dviratis").bikeType.value());
    }

    @Test
    void weightAndMaintenance() {
        assertEquals(10.85, text("Svoris: 10,85 kg").weightKg.value());
        assertFalse(text("sveria 40 kg").weightKg.known());
        BikeAttributes a = text("Aptarnautas pernai. Nauja grandinė.");
        assertEquals(2, a.maintenanceEvidence.size());
    }

    @Test
    void structuredFieldsFromTheListingPage() {
        BikeAttributes a = AttributeExtractor.fromStructured(
                Map.of("Gamintojas", "Scott", "Rėmo dydis", "52 cm", "Rėmo medžiaga", "Aliuminis",
                        "Ratų dydis", "28\u2033", "Stabdžių tipas", "Hidrauliniai", "Pavarų skaičius", "20 ",
                        "Svoris, kg", "10,85 ", "Būklė", "Naudotas"),
                List.of());
        assertEquals("Scott", a.brand.value().name());
        assertEquals(Source.DETAILS_TABLE, a.brand.source());
        assertEquals(52, a.frameSizeCm.value());
        assertEquals(Material.ALUMINIUM, a.frameMaterial.value());
        assertEquals(WheelSize.W700C, a.wheelSize.value());
        assertEquals(BrakeType.HYDRAULIC_DISC, a.brakes.value());
        assertEquals("2x10", a.drivetrain.value().label());
        assertEquals(10.85, a.weightKg.value());
        assertEquals(Condition.USED, a.condition.value());
    }

    @Test
    void listChipsFillWhatTheTableDoesNot() {
        BikeAttributes a = AttributeExtractor.fromStructured(Map.of(),
                List.of("Scott", "Naudotas", "Rėmo dydis: 51 cm", "28\u2033"));
        assertEquals("Scott", a.brand.value().name());
        assertEquals(Source.LIST_PARAMS, a.brand.source());
        assertEquals(Condition.USED, a.condition.value());
        assertEquals(51, a.frameSizeCm.value());
        assertEquals(WheelSize.W700C, a.wheelSize.value());

        BikeAttributes other = AttributeExtractor.fromStructured(Map.of(), List.of("Kita", "Naudotas"));
        assertFalse(other.brand.known());
    }

    @Test
    void numbersFollowedByPunctuationAreStillRead() {
        assertEquals("1x11", text("Shimano CUES 1x11, hidrauliniai stabdžiai").drivetrain.value().label());
        assertEquals("2x10", text("GRX 2x10.").drivetrain.value().label());
        assertEquals(54, text("Dydis 54, nauja grandinė").frameSizeCm.value());
        assertEquals(WheelSize.W700C, text("ratai,28 colių").wheelSize.value());
        assertFalse(text("kaina 2x10.5").drivetrain.known());
        assertEquals(BrakeType.HYDRAULIC_DISC, text("GRX Di2, hidraulika diskiniai.").brakes.value());
        assertFalse(text("GRX Di2, hidraulika.").brakes.known());
    }
}
