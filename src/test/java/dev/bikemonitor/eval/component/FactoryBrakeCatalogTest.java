package dev.bikemonitor.eval.component;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FactoryBrakeCatalogTest {

    private static final String HEADER =
            "brand,model,without,groupset,speeds,from_year,to_year,disc_only,brakes,note,source\n";

    @Test
    void readsTheFile() {
        assertTrue(FactoryBrakeCatalog.all().size() > 30);
        for (FactoryBrakeCatalog.Entry e : FactoryBrakeCatalog.all()) {
            assertTrue(e.isNamedIn((e.brand() + " " + e.model()).toLowerCase()), e.toString());
        }
    }

    @Test
    void acceptsAFileSavedByExcel() {
        String csv = "\uFEFF" + (HEADER + "Cube,nuroad,,Claris,8,2022,2024,yes,mechanical,,cube.eu\n,,,,,,,,,,\n")
                .replace("\n", "\r\n");
        assertEquals(List.of(new FactoryBrakeCatalog.Entry("Cube", "nuroad", List.of(), "Claris", 8, 2022, 2024, true,
                FactoryBrakeCatalog.Brakes.MECHANICAL)), FactoryBrakeCatalog.parse(csv));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "Cube,nuroad,,Claris,,,,mechanical,,cube.eu          | 11 values",
            ",nuroad,,Claris,,,,,mechanical,,cube.eu             | brand",
            "Cube,,,Claris,,,,,mechanical,,cube.eu               | the model must be",
            "Cube,Nuroad Pro,,Claris,,,,,mechanical,,cube.eu     | the model must be",
            "Cube,nuroad,Carbon,Claris,,,,,mechanical,,cube.eu   | without must be",
            "Cube,nuroad,,claris,,,,,mechanical,,cube.eu         | groupset must be",
            "Cube,nuroad,,,2x8,,,,mechanical,,cube.eu            | whole number",
            "Cube,nuroad,,,16,,,,mechanical,,cube.eu             | rear gears",
            "Cube,nuroad,,,,2022,,,mechanical,,cube.eu           | both years",
            "Cube,nuroad,,,,2024,2022,,mechanical,,cube.eu       | earlier one first",
            "Cube,nuroad,,,,,,no,mechanical,,cube.eu             | disc_only",
            "Cube,nuroad,,,,,,,Mechanical,,cube.eu               | brakes must be",
            "Cube,nuroad,,Claris,,,,,mechanical,,                | source",
            "Cube,nuroad pro,,CUES,,,,,mechanical,,cube.eu       | already listed"})
    void namesTheLineOfAMistake(String line, String message) {
        String csv = HEADER + "Cube,nuroad pro,,CUES,,,,,hydraulic,,cube.eu\n" + line + "\n";
        String error = assertThrows(IllegalStateException.class, () -> FactoryBrakeCatalog.parse(csv)).getMessage();
        assertTrue(error.contains("factory-brakes.csv, line 3") && error.contains(message), error);
    }

    @Test
    void refusesAnotherHeader() {
        assertThrows(IllegalStateException.class, () -> FactoryBrakeCatalog.parse("brand;model;brakes\n"));
        assertThrows(IllegalStateException.class, () -> FactoryBrakeCatalog.parse(""));
    }
}
