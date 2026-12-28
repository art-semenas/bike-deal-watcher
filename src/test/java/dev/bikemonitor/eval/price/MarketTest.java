package dev.bikemonitor.eval.price;

import dev.bikemonitor.eval.attribute.ListingInput;
import dev.bikemonitor.eval.attribute.Material;
import dev.bikemonitor.eval.component.ModelCatalog;
import dev.bikemonitor.eval.prefilter.BuyerProfile;
import dev.bikemonitor.eval.prefilter.MechanicalDiscPolicy;
import dev.bikemonitor.eval.prefilter.PreFilter;
import dev.bikemonitor.eval.text.TextNormalizer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MarketTest {

    private static final String GRAVEL = "gravel-krosiniai-dviraciai";

    private final PreFilter preFilter = new PreFilter(new BuyerProfile(180, 3, new BigDecimal("300"),
            new BigDecimal("600"), new BigDecimal("800"), MechanicalDiscPolicy.REJECT, MechanicalDiscPolicy.ACCEPT, MechanicalDiscPolicy.REVIEW, List.of(GRAVEL)));
    private long nextId = 1;

    private ListingInput bike(String title, String price, String description, String material, String state) {
        return new ListingInput(nextId++, null, title, description, new BigDecimal(price), "EUR", null, GRAVEL,
                List.of(state), material == null ? Map.of() : Map.of("Rėmo medžiaga", material));
    }

    private ListingInput alu(String title, String price) {
        return bike(title, price, null, "Aliuminis", "Naudotas");
    }

    private Optional<PriceComparison> compare(ListingInput in, List<ListingInput> market) {
        return new Market(market, preFilter).compare(in, preFilter.evaluate(in));
    }

    private List<ListingInput> fiveNuroads() {
        return new ArrayList<>(List.of(alu("Cube Nuroad Pro", "600"), alu("Cube Nuroad One", "700"),
                alu("Cube Nuroad", "800"), alu("Cube Nuroad Ex", "900"), alu("Cube Nuroad Race", "1500")));
    }

    @Test
    void sameModelIsComparedWithTheMedian() {
        PriceComparison p = compare(alu("Cube Nuroad L dydis", "680"), fiveNuroads()).orElseThrow();
        assertEquals(new PriceComparison("Cube Nuroad", null, Material.ALUMINIUM, 5, new BigDecimal("800"), -15), p);

        List<ListingInput> six = fiveNuroads();
        six.add(alu("Cube Nuroad M", "1000"));
        assertEquals(new BigDecimal("850"), compare(alu("Cube Nuroad L", "680"), six).orElseThrow().median());
    }

    @Test
    void theBikeItselfRepostsAndOtherMaterialsDoNotCount() {
        List<ListingInput> market = fiveNuroads();
        ListingInput own = market.get(2);
        assertTrue(compare(own, market).isEmpty(), "only four others");

        String text = "Parduodu mažai naudotą dviratį, laikytas sausai, viskas veikia puikiai";
        market.remove(own);
        market.add(bike("Cube Nuroad dviratis", "850", text, "Aliuminis", "Naudotas"));
        assertTrue(compare(alu("Cube Nuroad L", "680"), market).isPresent());
        assertTrue(compare(bike("Nuroad Cube", "750", text, "Aliuminis", "Naudotas"), market).isEmpty(), "posted again");

        market.remove(4);
        market.add(bike("Cube Nuroad C:62 Pro", "1800", null, "Aliuminis", "Naudotas")); // the name says carbon
        market.add(bike("Cube Nuroad naujas", "1600", null, "Aliuminis", "Naujas"));
        market.add(bike("Cube Nuroad XS", "850", null, null, "Naudotas")); // material unknown
        market.add(alu("Cube Nuroad Pro", "600")); // the same title and price
        assertTrue(compare(alu("Cube Nuroad L", "680"), market).isEmpty());
    }

    @ParameterizedTest
    @ValueSource(strings = {"Perku Cube Nuroad", "Cube Nuroad frameset", "Cube Nuroad rėmo komplektas", "Cube Nuroad L ir XL",
            "Elektrinis Cube Nuroad", "Nauji Cube Nuroad jau prekyboje"})
    void adsThatAreNotOneUsedBikeDoNotCount(String title) {
        List<ListingInput> market = fiveNuroads();
        market.set(0, alu(title, "600"));
        assertTrue(compare(alu("Cube Nuroad L", "680"), market).isEmpty());
    }

    @Test
    void rareModelIsComparedByComponentLevel() {
        List<ListingInput> market = fiveNuroads();
        for (int i = 0; i < 5; i++) {
            market.add(bike("Gravel " + i, String.valueOf(500 + i * 50), "Shimano Tiagra", "Aliuminis", "Naudotas"));
        }
        ListingInput rare = bike("Whyte gravel", "300", "Shimano Tiagra pavaros", "Aliuminis", "Naudotas");
        assertEquals(new PriceComparison(null, 1, Material.ALUMINIUM, 5, new BigDecimal("600"), -50),
                compare(rare, market).orElseThrow());
        assertTrue(compare(alu("Whyte gravel", "300"), market).isEmpty(), "level unknown");
    }

    @Test
    void cheapestVersionIsNotComparedWithTheBest() {
        List<ListingInput> market = fiveNuroads();
        market.set(4, bike("Cube Nuroad Race", "1500", "Shimano Ultegra", "Aliuminis", "Naudotas"));
        assertTrue(compare(bike("Cube Nuroad L", "680", "Shimano Claris", "Aliuminis", "Naudotas"), market).isEmpty());
        assertTrue(compare(alu("Cube Nuroad L", "680"), market).isPresent(), "level unknown, all versions count");
    }

    @ParameterizedTest
    @CsvSource({"Canyon Girzl, Canyon Grizl", "Trek Chekpoint alr 3 gravel, Trek Checkpoint",
            "Bergamont Gran Durance Rd 5, Bergamont Grandurance", "Kross Ecker 4.0, Kross Esker",
            "White GX Ltd, White GX", "Orbea terra h30 gravelis, Orbea Terra", "Scott Speedster 30, Scott Speedster",
            "Scott speedster CX 10 | Scott Speedster, ", "Naujas Scott Speedster Gravel 10, Scott Speedster", "Gavia terra carbon gravelis, ", "Nuroad be markės, ", "Cannondale slate, "})
    void modelFamilies(String title, String family) {
        assertEquals(Optional.ofNullable(family), ModelCatalog.family(TextNormalizer.normalize(title)));
    }
}
