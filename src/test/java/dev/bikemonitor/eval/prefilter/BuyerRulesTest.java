package dev.bikemonitor.eval.prefilter;

import dev.bikemonitor.eval.attribute.HeightRange;
import dev.bikemonitor.eval.attribute.ListingInput;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Rules that depend on the buyer profile: frame size by height and brand, brake policy, market numbers. */
class BuyerRulesTest {

    private static final String GRAVEL = "gravel-krosiniai-dviraciai";

    private static BuyerProfile profile(int height, MechanicalDiscPolicy brakes) {
        return new BuyerProfile(height, 3, new BigDecimal("300"), new BigDecimal("600"), new BigDecimal("800"),
                brakes, MechanicalDiscPolicy.ACCEPT, MechanicalDiscPolicy.REVIEW, List.of(GRAVEL));
    }

    private static PreFilterResult run(BuyerProfile p, String title, String description, String price) {
        return new PreFilter(p).evaluate(ListingInput.of(title, description, price, GRAVEL));
    }

    private static PreFilterResult.Check check(PreFilterResult r, String name) {
        return r.checks().stream().filter(c -> c.name().equals(name)).findFirst().orElseThrow();
    }

    @ParameterizedTest
    @CsvSource({
            // the same letter means different things
            "180, Merida Silex dydis M, PASS, SIZE_BRAND_CHART",
            "180, Merida Silex dydis L, UNKNOWN, SIZE_BRAND_CHART",
            "180, Canyon Grizl dydis M, PASS, SIZE_BRAND_CHART",
            "180, Canyon Grizl dydis L, FAIL, SIZE_BRAND_CHART",
            "180, Orbea Terra dydis L, PASS, SIZE_BRAND_CHART",
            "180, Giant Revolt dydis M/L, PASS, SIZE_BRAND_CHART",
            "188, Giant Revolt dydis M/L, UNKNOWN, SIZE_BRAND_CHART",
            "180, Canyon dydis XXL, FAIL, SIZE_BRAND_CHART",
            // brands with sizes in cm
            "180, Trek Checkpoint dydis 56 cm, PASS, SIZE_BRAND_CHART",
            "180, Trek Checkpoint dydis 52 cm, FAIL, SIZE_BRAND_CHART",
            "168, Trek Checkpoint dydis 52 cm, PASS, SIZE_BRAND_CHART",
            "180, Ctm Gravel Dviratis 56cm rėmas ( Shimano GRX ), PASS, SIZE_BRAND_CHART",
            "180, Marin gestalt dydis 58 cm, UNKNOWN, SIZE_BRAND_CHART",
            // brands known only for their size chart
            "180, Megamo Jakar Shimano GRX dydis L, PASS, SIZE_BRAND_CHART",
            "180, Ghost road rage gravel dviratis dydis L 2x10grx, PASS, SIZE_BRAND_CHART",
            "180, Gravel dviratis Ghost Road Rage Eq (2022) dydis S, FAIL, SIZE_BRAND_CHART",
            "180, Bergamont gran durance 4 gravel dviratis dydis L, PASS, SIZE_BRAND_CHART",
            "180, Triban Grvl 520 – M dydis, PASS, SIZE_BRAND_CHART",
            "180, White GX Ltd Gravelis dydis M, PASS, SIZE_BRAND_CHART",
            "180, Gravel white spalvos dydis M, UNKNOWN, SIZE_LETTER_ONLY",
            // the maker is Diamant, which belongs to Trek
            "180, Trek Diamant Nhoma Pro GRX 2x12 2026 dydis L, PASS, SIZE_BRAND_CHART",
            // two charts of one brand: one rejects, the other does not
            "180, Trek Checkpoint Alr 4 dydis L, UNKNOWN, SIZE_BRAND_CHART",
            "180, White GX Ltd dydis S, UNKNOWN, SIZE_BRAND_CHART",
            "180, Rose Backroad 2024 dydis L, UNKNOWN, SIZE_BRAND_CHART",
            "180, Ridley L dydis Shimano GRX, UNKNOWN, SIZE_BRAND_CHART",
            // both charts reject
            "180, Gravel Dviratis Ridley dydis XL, FAIL, SIZE_BRAND_CHART",
            "180, Trek checkpoint alr 4 gen 3 2026m dydis XL, FAIL, SIZE_BRAND_CHART",
            // one fits, the other is a near miss
            "180, KTM gravelator 25 dydis M, PASS, SIZE_BRAND_CHART",
            // no chart for the brand
            "180, Gravel dydis 56 cm, PASS, SIZE_CM_ESTIMATE",
            "180, Gravel dydis 58 cm, UNKNOWN, SIZE_CM_ESTIMATE",
            "180, Gravel dydis 49 cm, FAIL, SIZE_CM_ESTIMATE",
            "180, Canyon Grizl dydis 49 cm, UNKNOWN, SIZE_CM_ESTIMATE",
            "180, Gravel dydis L, UNKNOWN, SIZE_LETTER_ONLY",
            "180, Gravel dydis XS, FAIL, SIZE_LETTER_ONLY",
            "180, Gravel dydis XL, FAIL, SIZE_LETTER_ONLY",
            "180, Norco gravel dydis XL, FAIL, SIZE_LETTER_ONLY",
            "180, Gravel dydis XXL, FAIL, SIZE_LETTER_ONLY",
            "188, Gravel dydis XL, UNKNOWN, SIZE_LETTER_ONLY",
            "180, Gravel dviratis, UNKNOWN, SIZE_UNKNOWN"})
    void frameSizeDependsOnHeightAndBrand(int height, String title, CheckStatus status, String code) {
        PreFilterResult.Check c = check(run(profile(height, MechanicalDiscPolicy.REJECT), title, null, "700"), "size");
        assertEquals(code, c.reasonCode());
        assertEquals(status, c.status());
    }

    @Test
    void heightRangeInTheListingBeatsTheChart() {
        BuyerProfile p = profile(180, MechanicalDiscPolicy.REJECT);
        PreFilterResult.Check fits = check(run(p, "Canyon dydis L", "175-189 ūgiui", "700"), "size");
        assertEquals("SIZE_LISTING_RANGE", fits.reasonCode());
        assertEquals(CheckStatus.PASS, fits.status());
        assertEquals(CheckStatus.FAIL, check(run(p, "Canyon dydis M", "160-172 ūgiui", "700"), "size").status());
    }

    /** Wording taken from real listings. */
    @ParameterizedTest
    @CsvSource(delimiter = ';', value = {
            "Shimano 105, dydis M (169-179), bėgiai 2x11; 169; 179",
            "Nauja karbonas, L dydis (tinka ~174–186 cm); 174; 186",
            "L dydžio rėmas (180-190cm). Dviratis yra; 180; 190",
            "L remo dydis, dydis L tiktu 181–192 cm.; 181; 192",
            "Dydis: M (tinka 173–185 cm); 173; 185",
            "dydis: L (ūgiui apie 177 - 193); 177; 193",
            "RĖMO DYDIS S (52) DYDIS S REKOMENDUOJAMAS NUO 165-175cm.; 165; 175"})
    void heightRangeWithoutAHeightWord(String description, int min, int max) {
        PreFilterResult r = run(profile(180, MechanicalDiscPolicy.REJECT), "Gravel", description, "700");
        assertEquals(new HeightRange(min, max), r.attributes().riderHeight.value());
    }

    @Test
    void otherNumberRangesAreNotHeights() {
        for (String text : List.of("parduodu 170-180 eur", "stabdžių diskai 160-180", "dydis 160-180 mm",
                "dydis L, nuo 170-180 eur", "rekomenduojamas 160-180")) {
            PreFilterResult r = run(profile(180, MechanicalDiscPolicy.REJECT), "Gravel", text, "700");
            assertFalse(r.attributes().riderHeight.known(), text);
        }
    }

    @ParameterizedTest
    @CsvSource({
            "Ieškau gravel dviračio, TYPE_WANTED_AD",
            "Pirkciau Graveliuka XL 58-61, TYPE_WANTED_AD",
            "Perku gravel dviratį, TYPE_WANTED_AD",
            "Ridley Kanzo Fast L (Frameset), TYPE_FRAMESET",
            "Superior xr gr 9.7 2026 gravel framesetas XL, TYPE_FRAMESET",
            "Domina XXL gravelis iki 800eur, TYPE_WANTED_AD",
            "Fairlight Secan II gravel remas 56 cm/kiti remai, TYPE_FRAMESET",
            "'Factor Ls gravel dviračio rėmas, 54cm', TYPE_FRAMESET",
            "Factor Aluto rėmo komplektas, TYPE_FRAMESET",
            // a whole bike, or a seller who offers a swap
            "Domina keitimas: gravel Cube Nuroad, TYPE_GRAVEL_KEYWORD",
            "Cube Nuroad gravel domina mainai, TYPE_GRAVEL_KEYWORD",
            "Dviratis gravel rėmas 56 cm, TYPE_GRAVEL_KEYWORD",
            "Campagnolo ekar1x13anglies pluošto rėmas, TYPE_BY_CATEGORY",
            "Rondo Ruut Cf2 (Carbon 56cm rėmas - L dydis), TYPE_BY_CATEGORY",
            "Cube Nuroad gravel, TYPE_GRAVEL_KEYWORD"})
    void wantedAdsAndFramesetsAreNotBikesForSale(String title, String code) {
        assertEquals(code, check(run(profile(180, MechanicalDiscPolicy.REJECT), title, null, "700"), "type").reasonCode());
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "Scott metrix XL + Canyon L ir S Gravel/fitness",
            "Gravel Cube (S dydis) 2026m + Orbea terra 2026m.",
            "Gautas gravel papildymas XS-XXL nauji bei naudoti",
            "Cube Nuroad graveliai L ir XL",
            "Gravel Canyon XL 2026m. + Grizl XXL dydžio",
            "Principia gravel 2x10s GRX XL/XXL + Trek 2026m XL",
            "Cube Nuroad Race Fe XL bei kiti nauji ir naudoti",
            "Merida ir Gekko graveliai XL-XXL"})
    void adWithSeveralBikesIsAlwaysUnclear(String title) {
        // size and brakes in the text would reject or accept a single bike
        for (String text : List.of("Mechaniniai diskiniai stabdžiai, tinka 190-200 cm ūgiui, naudotas",
                "Hidrauliniai diskiniai stabdžiai, tinka 175-185 cm ūgiui, 700c, naudotas")) {
            PreFilterResult r = run(profile(180, MechanicalDiscPolicy.REJECT), title, text, "700");
            assertEquals(CheckStatus.UNKNOWN, r.overall(), title);
            assertTrue(r.severalBikes(), title);
        }
        assertEquals(CheckStatus.FAIL,
                run(profile(180, MechanicalDiscPolicy.REJECT), title, null, "5000").overall(), "price still counts");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "Ridley Kanzo Alu, dydis S-m",
            "White GX Ltd Gravelis - GRX 2x10 M/l Dydis",
            "Gravel dviratis - Merida Silex+ 6000 M (2020)",
            "Canyon Grail CF Sl7 AXS 2024 (su dok) + power",
            "Specialized gravel+ treniruoklis cycle ops ir daug",
            "Felt XL steel hybrid/gravel bike 700c + extras /p",
            "Fuji Jari 2.3 Gravel 58 cm / XL, Trp Spyre C",
            "Scott speedster CX 10, 1x11, L dydis",
            "Gravel dviratis Steven's Gavere ir priedai L"})
    void oneBikeWithExtrasIsNotSeveral(String title) {
        assertFalse(run(profile(180, MechanicalDiscPolicy.REJECT), title, null, "700").severalBikes(), title);
    }

    /** Real ads whose text held the answer. */
    @Test
    void factsTheSellerStatesInOtherWords() {
        BuyerProfile p = profile(180, MechanicalDiscPolicy.REJECT);
        PreFilterResult gt = run(p, "GT Grade Expert M – karboninė šakė, GRX, 10 kg",
                "Praktiškai naujas. Rėmas – M (55) dydžio. Stabdžiai – hidrauliniai Shimano Tiagra", "799");
        assertEquals(CheckStatus.PASS, check(gt, "size").status());
        assertEquals(CheckStatus.PASS, check(gt, "brakes").status());

        PreFilterResult giant = run(p, "Giant gravel", "mazai naudotas 57cm-XL remo dydis Diskiniai/hidrauliniai stabdziai", "660");
        assertEquals(CheckStatus.FAIL, check(giant, "size").status());

        PreFilterResult white = run(p, "Gravel White GX 2025 GRX 2x10 Size S",
                "RĖMO DYDIS S (52) DYDIS S REKOMENDUOJAMAS NUO 165-175cm.", "730");
        assertEquals("SIZE_LISTING_RANGE", check(white, "size").reasonCode());
        assertEquals(CheckStatus.FAIL, check(white, "size").status());

        PreFilterResult cube = run(p, "Cube Nuroad Race Fe gravel dviratis",
                "L dydis (178–188 cm). Pavarų sistema ir stabdžiai: Shimano GRX. Naudotas", "620");
        assertEquals(CheckStatus.PASS, cube.overall());
    }

    @Test
    void contradictingSizesAreUnknown() {
        BuyerProfile p = profile(180, MechanicalDiscPolicy.REJECT);
        ListingInput in = new ListingInput(1, null, "Cube Nuroad dydis XL", null, new BigDecimal("700"), "EUR", null,
                GRAVEL, List.of(), Map.of("Rėmo dydis", "56 cm"));
        PreFilterResult.Check c = check(new PreFilter(p).evaluate(in), "size");
        assertEquals("SIZE_CONFLICT", c.reasonCode());
        assertEquals(CheckStatus.UNKNOWN, c.status());
    }

    /** The brand has no chart, so only the cm would decide. */
    @ParameterizedTest
    @CsvSource({
            "Aliuminio rėmas S dydis, 54 cm, UNKNOWN, SIZE_CONFLICT",
            "Aliuminio rėmas XL dydis, 56 cm, UNKNOWN, SIZE_CONFLICT",
            "Aliuminio rėmas M dydis, 54 cm, PASS, SIZE_CM_ESTIMATE",
            "Aliuminio rėmas L dydis, 56 cm, PASS, SIZE_CM_ESTIMATE",
            "Aliuminio rėmas, 54 cm, PASS, SIZE_CM_ESTIMATE",
            // both say that it is too small
            "Aliuminio rėmas S dydis, 49 cm, FAIL, SIZE_CM_ESTIMATE"})
    void letterThatNeverFitsMakesTheCmDoubtful(String text, String cm, CheckStatus status, String code) {
        ListingInput in = new ListingInput(1, null, "Stevents Supreme gravel dviratis", text, new BigDecimal("680"), "EUR",
                null, GRAVEL, List.of(), Map.of("Gamintojas", "Stevens", "Rėmo dydis", cm));
        PreFilterResult.Check c = check(new PreFilter(profile(180, MechanicalDiscPolicy.REJECT)).evaluate(in), "size");
        assertEquals(code, c.reasonCode());
        assertEquals(status, c.status());
    }

    private static PreFilterResult handlebar(MechanicalDiscPolicy policy, String title, String description, String model) {
        BuyerProfile p = new BuyerProfile(180, 3, new BigDecimal("300"), new BigDecimal("600"), new BigDecimal("800"),
                MechanicalDiscPolicy.REJECT, MechanicalDiscPolicy.ACCEPT, policy, List.of(GRAVEL));
        return new PreFilter(p).evaluate(new ListingInput(1, null, title, description, new BigDecimal("500"), "EUR", null,
                GRAVEL, List.of("Naudotas"), model == null ? Map.of() : Map.of("Modelis", model)));
    }

    @ParameterizedTest
    @CsvSource({
            "Custom flatbar gravel procejct 56cm, geras, , HANDLEBAR_FLAT",
            "Niner Rlt fitness/gravel, L dydis. Perdarytas Niner RLT į flatbar vairą, , HANDLEBAR_FLAT",
            "Dviratis Bulls Espresso Grinder Gravel, Vairas (v) BULLS Sport S Flatbar, , HANDLEBAR_FLAT",
            "Cube gravel, naudotas gravel tiesų vairu, , HANDLEBAR_FLAT",
            "Cube gravel, Vairas: tiesus, , HANDLEBAR_FLAT",
            "KTM X-Strada 30 Fit, geras, , HANDLEBAR_FLAT",
            // sold with both handlebars, and the seller does not say which one it is
            "KTM strada, 28 ratai M 55 cm dydžio rėmas galinis permetėjas sram rival, , HANDLEBAR_UNCLEAR",
            "KTM gravel, geras, X-Strada 20, HANDLEBAR_UNCLEAR",
            "Gravel flatbar, pridedu ir drop bar vairą, , HANDLEBAR_UNCLEAR",
            // these versions have a drop bar
            "KTM X-strada Elite dviratis gravel/plentinės, geras, X-Strada Elite, ",
            "KTM strada, geras, X STRADA ELITE, ",
            "KTM X-strada Lfc 28er L 2x10s Shimano GRX, geras, X-STRADA LFC, ",
            "KTM strada 30, vairas drop-bar, , ",
            // other bikes and other words
            "3t Strada Italia Dura Ace (L), geras, , ",
            "Rose Hobo Dropbar gravel M dydis 1x11 GRX, geras, , ",
            "Felt XL steel hybrid/gravel bike 700c, vairo ragai ir 2 gertuvių laikikliai, , ",
            "Cube Nuroad Pro Fe, Vairas: CUBE Gravel Race Bar – gravel tipo lenktas vairas, , "})
    void flatHandlebarIsAQuestionForTheBuyer(String title, String description, String model, String code) {
        PreFilterResult r = handlebar(MechanicalDiscPolicy.REVIEW, title, description, model);
        assertEquals(code, r.checks().stream().filter(c -> c.name().equals("handlebar"))
                .map(PreFilterResult.Check::reasonCode).findFirst().orElse(null));
        assertTrue(code == null || check(r, "handlebar").status() == CheckStatus.UNKNOWN);
        assertTrue(handlebar(MechanicalDiscPolicy.ACCEPT, title, description, model).checks().stream()
                .noneMatch(c -> c.name().equals("handlebar")));
        // only a stated flat bar rejects
        assertEquals("HANDLEBAR_FLAT".equals(code), handlebar(MechanicalDiscPolicy.REJECT, title, description, model).checks()
                .stream().anyMatch(c -> c.name().equals("handlebar") && c.status() == CheckStatus.FAIL));
    }

    @ParameterizedTest
    @CsvSource({
            "Gravel dviratis, Brompton, UNKNOWN",
            "Gravel dviratis, Kita, PASS",
            // the title names the real maker
            "Boardman ADV gravel, Brompton, PASS",
            "Boardman ADV gravel, Boardman, PASS"})
    void makerOfFoldingBikesCannotBeRight(String title, String maker, CheckStatus expected) {
        ListingInput in = new ListingInput(1, null, title, "Angliškas naujas dviratis", new BigDecimal("720"), "EUR", "Vilnius",
                GRAVEL, List.of(), Map.of("Gamintojas", maker, "Rėmo dydis", "55 cm", "Stabdžių tipas", "Hidrauliniai",
                "Ratų dydis", "28″", "Būklė", "Naujas"));
        PreFilterResult r = new PreFilter(profile(180, MechanicalDiscPolicy.REJECT)).evaluate(in);
        assertEquals(expected, r.overall());
        assertEquals(expected == CheckStatus.UNKNOWN, r.has("MAKER_IMPOSSIBLE"));
    }

    @ParameterizedTest
    @CsvSource(delimiter = ';', value = {
            "TRŪKUMAI: 1. Nėra galinių stabdžių - leidžia ranekenėlė. Hidrauliniai diskiniai stabdžiai RS505; UNKNOWN",
            "Hidrauliniai diskiniai stabdžiai, galinio stabdžio nėra; UNKNOWN",
            "Hidrauliniai diskiniai stabdžiai, reikia pakeisti priekines ir galines stabdžių kaladėles; PASS",
            "Nėra jokių defektų, galiniai ir priekiniai hidrauliniai stabdžiai; PASS"})
    void missingBrakeMakesTheAdUnclear(String text, CheckStatus expected) {
        PreFilterResult.Check c = check(run(profile(180, MechanicalDiscPolicy.REJECT), "Scott speedster CX 10, 1x11, L dydis",
                text + ". Naudotas", "350"), "condition");
        assertEquals(expected, c.status());
        assertEquals(expected == CheckStatus.UNKNOWN, c.reasonCode().equals("CONDITION_BROKEN_PART"));
    }

    @ParameterizedTest
    @CsvSource(delimiter = ';', value = {
            "Pilna GRX komplektacija, priekiniai hidrauliniai diskiniai stabdžiai.; ; UNKNOWN; BRAKES_REAR_UNKNOWN",
            "Priekinis stabdis hidraulinis; Diskiniai; UNKNOWN; BRAKES_REAR_UNKNOWN",
            // the site's field says it of both
            "Priekiniai hidrauliniai diskiniai stabdžiai; Hidrauliniai; PASS; BRAKES_HYDRAULIC_DISC",
            "Priekiniai ir galiniai hidrauliniai diskiniai stabdžiai; ; PASS; BRAKES_HYDRAULIC_DISC",
            "Karboninė priekinė šakė, hidrauliniai diskiniai stabdžiai; ; PASS; BRAKES_HYDRAULIC_DISC",
            "Priekinė žvaigždė Naujai sumontuoti hidrauliniai diskiniai stabdžiai; ; PASS; BRAKES_HYDRAULIC_DISC",
            "Priekinis hidraulinis diskinis stabdis, galinis mechaninis diskinis stabdis; ; UNKNOWN; BRAKES_CONFLICT"})
    void onlyTheFrontBrakeIsHydraulic(String text, String field, CheckStatus status, String code) {
        ListingInput in = new ListingInput(1, null, "Diamant 137 Gravelis", text, new BigDecimal("700"), "EUR", null, GRAVEL,
                List.of(), field == null ? Map.of() : Map.of("Stabdžių tipas", field));
        PreFilterResult.Check c = check(new PreFilter(profile(180, MechanicalDiscPolicy.REJECT)).evaluate(in), "brakes");
        assertEquals(code, c.reasonCode());
        assertEquals(status, c.status());
    }

    @ParameterizedTest
    @CsvSource({
            "REJECT, mechaniniai diskiniai stabdžiai, FAIL",
            "REVIEW, mechaniniai diskiniai stabdžiai, UNKNOWN",
            "ACCEPT, mechaniniai diskiniai stabdžiai, PASS",
            "ACCEPT, mechaniniai stabdžiai, UNKNOWN",
            "ACCEPT, v-brake stabdžiai, FAIL"})
    void mechanicalDiscPolicy(MechanicalDiscPolicy policy, String brakes, CheckStatus expected) {
        assertEquals(expected, check(run(profile(180, policy), "Gravel", brakes, "700"), "brakes").status());
    }

    @ParameterizedTest
    @CsvSource({
            // the model is in the title
            "Specialized Sirrus carbon, Kita, , FAIL",
            "Cube Nulane C:62 SLX (2027m), Cube, , FAIL",
            "Cube SL Road Pro, Cube, Sl Road Pro, FAIL",
            "White riche L, WHITE, Riche, FAIL",
            "Fx Sport 5 karbon, Trek, FX sport 5, FAIL",
            "Trek Fx7.5 hibridinis dviratis, Kita, , FAIL",
            "Tvarkingas hibridinis dviratis Scott Sub Cross 40, Scott, Scoot Sub cross, FAIL",
            "MTB Dviratis Cube Elite C:62 One 29 (2025)dydis M, Cube, Elite C:62 ONE, FAIL",
            // only the model field tells, or the seller calls it gravel
            "Велосипед, Merida, Speeder 200, FAIL",
            "Parduodu naudotą prižiurėta gravel dviratį yra ped, Merida, Merida speeder gravel, FAIL",
            // similar names of real gravel, cyclocross and unclear bikes
            "Scott Speedster Gravel 30, Scott, Speedster gravel 30, PASS",
            "Cube Cross Race Pro 58 dydis, Cube, cross race PRO, PASS",
            "Cube Nuroad C:62 Race, Cube, Nuroad, PASS",
            "Merida Cyclo Cross 500, Merida, 500 Cyclo Cross, PASS",
            "KTM X Strada Elite, KTM, X STRADA ELITE, PASS",
            "White GX Ltd Gravelis - GRX 2x10 M/l Dydis, WHITE, , PASS",
            "Gravel dviratis, WHITE, White GX lite 25 IVORY, PASS",
            "Giant Toughroad 3, Giant, Toughroad 3, PASS",
            "Canyon Endurace Allroad, Canyon, Endurace Allroad, PASS",
            // several bikes: another one may be a gravel bike
            "Scott metrix XL + Canyon L ir S Gravel/fitness, Cube, , PASS"})
    void knownFitnessAndMountainModelsAreNotGravel(String title, String maker, String model, CheckStatus status) {
        Map<String, String> details = model == null ? Map.of("Gamintojas", maker)
                : Map.of("Gamintojas", maker, "Modelis", model);
        ListingInput in = new ListingInput(0, null, title, null, new BigDecimal("700"), "EUR", null, GRAVEL,
                List.of(), details);
        PreFilterResult.Check type = check(new PreFilter(profile(180, MechanicalDiscPolicy.REJECT)).evaluate(in), "type");
        assertEquals(status, type.status(), type.reasonCode());
        assertEquals(status == CheckStatus.FAIL, type.reasonCode().equals("TYPE_OTHER_MODEL"));
    }

    @Test
    void anotherModelInTheDescriptionDoesNotMatter() {
        PreFilterResult r = run(profile(180, MechanicalDiscPolicy.REJECT), "Merida Silex 400",
                "Keičiu į Merida Speeder", "700");
        assertEquals(CheckStatus.PASS, check(r, "type").status());
    }

    @Test
    void marketSummaryCountsBrakesPerPriceLimit() {
        BuyerProfile p = profile(180, MechanicalDiscPolicy.REJECT);
        MarketSummary market = new MarketSummary(p);
        String hydraulic = "hidrauliniai diskiniai stabdžiai";
        String mechanical = "mechaniniai diskiniai stabdžiai";
        for (String[] bike : new String[][]{
                {"Gravel", hydraulic, "750"}, {"Gravel", hydraulic, "950"}, {"Gravel", mechanical, "500"},
                {"Gravel", null, "1100"}, {"Trek Checkpoint ALR 4", null, "1150"}, {"Triban GRVL 120", null, "1150"},
                {"Gravel dydis XS", hydraulic, "700"}, {"Gravel", hydraulic, "100"}, {"Gravel", hydraulic, null}}) {
            ListingInput in = ListingInput.of(bike[0], bike[1], bike[2], GRAVEL);
            market.add(in, new PreFilter(p).evaluate(in));
        }
        List<MarketSummary.Row> rows = market.rows();
        assertEquals(new MarketSummary.Row(new BigDecimal("800"), 1, 1, 0), rows.get(0));
        assertEquals(new MarketSummary.Row(new BigDecimal("1000"), 2, 1, 0), rows.get(1));
        assertEquals(new MarketSummary.Row(new BigDecimal("1200"), 3, 2, 1), rows.get(2));
    }

    @Test
    void minimumAboveMaximumIsRejected() {
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class, () -> new BuyerProfile(180, 3,
                new BigDecimal("300"), new BigDecimal("200"), new BigDecimal("200"), MechanicalDiscPolicy.REJECT, MechanicalDiscPolicy.ACCEPT, MechanicalDiscPolicy.REVIEW,
                List.of(GRAVEL)));
        assertTrue(e.getMessage().contains("buyer.max-price-eur"));
    }
}
