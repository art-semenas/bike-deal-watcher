package dev.bikemonitor.alert;

import dev.bikemonitor.eval.component.FactoryBrakeCatalog;
import dev.bikemonitor.eval.component.FrameSizeCatalog;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

class RulesVersionTest {

    @Test
    void changesWithSettingsAndTables() throws IOException {
        var before = List.of(new FrameSizeCatalog.Size("Cube", "M", 56, 176, 184));
        var after = List.of(new FrameSizeCatalog.Size("Cube", "M", 56, 175, 184));
        assertEquals(RulesVersion.hash("max=800", before), RulesVersion.hash("max=800", before));
        assertNotEquals(RulesVersion.hash("max=800", before), RulesVersion.hash("max=800", after));
        assertNotEquals(RulesVersion.hash("max=800", before), RulesVersion.hash("max=900", before));
        assertNotEquals(RulesVersion.hash("max=800", List.of(before, List.of())),
                RulesVersion.hash("max=800", List.of(before, FactoryBrakeCatalog.all())));
    }
}
