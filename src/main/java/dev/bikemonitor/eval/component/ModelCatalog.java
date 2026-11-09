package dev.bikemonitor.eval.component;

import dev.bikemonitor.eval.text.NormalizedText;

import java.util.List;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Canonical model names, so that "Aspre 2", "aspre2" and "ASPRE 2" are the same model. Extend as needed. */
public final class ModelCatalog {

    public record Model(String brand, String name) {
    }

    public record Hit(Model model, int start, int end) {
    }

    private record Entry(Model model, Pattern pattern) {
    }

    private static Entry e(String brand, String name, String regex) {
        return new Entry(new Model(brand, name), Pattern.compile("(?<![a-z0-9])(?:" + regex + ")"));
    }

    private static final List<Entry> ENTRIES = List.of(
            e("Romet", "Aspre 2", "aspre\\s*2(?![0-9])"),
            e("Romet", "Boreas 1", "boreas\\s*1(?![0-9])"),
            e("Cube", "Nuroad Pro", "nuroad\\s*pro(?![a-z0-9])"),
            e("Scott", "Speedster Gravel 30", "speedster\\s*gravel\\s*30(?![0-9])"),
            e("Kross", "Esker 2.0", "esker\\s*2(?:[.,]0)?(?![0-9])"));

    private ModelCatalog() {
    }

    /** brandName may be null; when given, only models of that brand are considered. */
    public static Optional<Hit> find(NormalizedText text, String brandName) {
        for (Entry entry : ENTRIES) {
            if (brandName != null && !entry.model.brand().equalsIgnoreCase(brandName)) {
                continue;
            }
            Matcher m = entry.pattern.matcher(text.plain());
            if (m.find()) {
                return Optional.of(new Hit(entry.model, m.start(), m.end()));
            }
        }
        return Optional.empty();
    }
}
