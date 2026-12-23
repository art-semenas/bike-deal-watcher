package dev.bikemonitor.eval.component;

import dev.bikemonitor.eval.text.TextNormalizer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FrameSizeCatalogTest {

    private static final String HEADER = "brand,model,label,cm,min_height,max_height,note,source\n";

    @Test
    void readsTheFile() {
        assertTrue(FrameSizeCatalog.all().size() > 200);
        assertEquals(List.of(new FrameSizeCatalog.Size("Cube", "M", 56, 176, 184)), FrameSizeCatalog.byCm("Cube", 56));
        assertEquals(2, FrameSizeCatalog.byLabel("Trek", "L").size()); // two charts
        assertTrue(FrameSizeCatalog.usesLettersOnly("Rose"));
    }

    /** A brand that BrandCatalog does not know, or spells in another way, would never get its chart. */
    @Test
    void everyBrandIsFoundInTitles() {
        for (String brand : FrameSizeCatalog.all().stream().map(FrameSizeCatalog.Size::brand).distinct().toList()) {
            String found = BrandCatalog.find(TextNormalizer.normalize(brand + " GX"), false)
                    .map(h -> h.brand().name()).orElse("not found");
            assertEquals(brand, found);
        }
    }

    /** Excel can add a mark at the start, Windows line ends and rows of commas. */
    @Test
    void acceptsAFileSavedByExcel() {
        String csv = "\uFEFF" + (HEADER + "Cube,Nuroad,M,56,176,184,,bike-room.com\n,,,,,,,\n").replace("\n", "\r\n");
        assertEquals(List.of(new FrameSizeCatalog.Size("Cube", "M", 56, 176, 184)), FrameSizeCatalog.parse(csv));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "Cube,Nuroad,M,56,176,184,bike-room.com           | 8 values",
            "Cube,Nuroad,M,56,176,184,one, two,bike-room.com  | 8 values",
            ",Nuroad,M,56,176,184,,bike-room.com              | brand",
            "Cube,Nuroad,,,176,184,,bike-room.com             | label or cm",
            "Cube,Nuroad,Medium,56,176,184,,bike-room.com     | label must be",
            "Cube,Nuroad,M,5.6,176,184,,bike-room.com         | whole number",
            "Cube,Nuroad,M,560,176,184,,bike-room.com         | cm must be",
            "Cube,Nuroad,M,56,184,176,,bike-room.com          | heights must be",
            "Cube,Nuroad,M,56,176,,,bike-room.com             | whole number",
            "Cube,Nuroad,M,56,176,184,,                       | source",
            "Cube,Nuroad,S,53,170,178,,bike-room.com          | already listed"})
    void namesTheLineOfAMistake(String line, String message) {
        String csv = HEADER + "Cube,Nuroad,S,53,170,177,,bike-room.com\n" + line + "\n";
        String error = assertThrows(IllegalStateException.class, () -> FrameSizeCatalog.parse(csv)).getMessage();
        assertTrue(error.contains("line 3") && error.contains(message), error);
    }

    @Test
    void refusesAnotherHeader() {
        assertThrows(IllegalStateException.class, () -> FrameSizeCatalog.parse("brand;model;label;cm\n"));
        assertThrows(IllegalStateException.class, () -> FrameSizeCatalog.parse(""));
    }
}
