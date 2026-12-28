package dev.bikemonitor.alert;

import dev.bikemonitor.eval.attribute.BikeAttributes;
import dev.bikemonitor.eval.attribute.BrakeType;
import dev.bikemonitor.eval.prefilter.CheckStatus;
import dev.bikemonitor.eval.prefilter.PreFilterResult;

import java.util.List;
import java.util.Objects;

/** What is unclear about a listing: a note for the buyer (Russian) and a question for the seller (Lithuanian). */
final class ReviewNotes {

    /** question is null when there is nothing useful to ask. */
    record Note(String text, String question) {
    }

    static final Note CABLE_HYDRAULIC = new Note("тормоза с завода TRP HY/RD: гидравлические калиперы, но от рычага идёт трос",
            "Ar stabdžiai originalūs, TRP HY/RD?");

    private ReviewNotes() {
    }

    static List<Note> unclear(PreFilterResult r, int riderHeightCm) {
        return r.checks().stream()
                .filter(c -> c.status() == CheckStatus.UNKNOWN)
                .map(c -> note(c, r.attributes(), riderHeightCm))
                .toList();
    }

    /** Damage the seller mentions. It is not a reason to drop the bike, but the buyer should see it. */
    static List<String> damage(PreFilterResult r) {
        return r.warnings().stream().map(w -> switch (w) {
            case "FALL_MENTIONED" -> "в описании упомянуто падение";
            case "DENT_MENTIONED" -> "в описании упомянута вмятина";
            case "CRACK_MENTIONED" -> "в описании упомянута трещина";
            default -> null;
        }).filter(Objects::nonNull).toList();
    }

    private static Note note(PreFilterResult.Check c, BikeAttributes a, int height) {
        String seen = c.evidence() == null ? "" : " («" + c.evidence().strip() + "»)";
        String fits = "Ar dviratis tiktų " + height + " cm ūgio žmogui?";
        return switch (c.reasonCode()) {
            case PreFilterResult.SEVERAL_BIKES -> new Note("в объявлении несколько велосипедов" + seen
                    + ", размер и тормоза нужно уточнить для каждого",
                    "Kuris dviratis tiktų " + height + " cm ūgio žmogui, kokia jo kaina ir ar jo stabdžiai hidrauliniai?");
            case "PRICE_MISSING" -> new Note("цена не указана", "Kokia dviračio kaina?");
            case "PRICE_CURRENCY_NOT_EUR" -> new Note("цена не в евро" + seen, "Kokia kaina eurais?");
            case "TYPE_UNCLEAR" -> new Note("неясно, gravel ли это", "Ar tai gravel dviratis?");
            case "SIZE_UNKNOWN" -> new Note("размер рамы не указан", "Koks rėmo dydis ir kokiam ūgiui jis tinka?");
            case "SIZE_CONFLICT" -> new Note("данные о размере рамы расходятся" + seen,
                    "Koks tikslus rėmo dydis? " + fits);
            case "SIZE_LETTER_ONLY", "SIZE_LISTING_RANGE", "SIZE_BRAND_CHART", "SIZE_CM_ESTIMATE" ->
                    new Note("неясно, подойдёт ли размер на рост " + height + " см" + seen, fits);
            case "BRAKES_UNKNOWN" -> new Note("тип тормозов не указан",
                    "Kokie stabdžiai: hidrauliniai diskiniai, mechaniniai diskiniai ar ratlankiniai?");
            case "BRAKES_DISC_TYPE_UNKNOWN" -> new Note("дисковые тормоза, но неясно, гидравлика или механика" + seen,
                    "Ar diskiniai stabdžiai hidrauliniai, ar mechaniniai?");
            case "BRAKES_REAR_UNKNOWN" -> new Note("гидравлическим назван только передний тормоз, о заднем ничего не сказано" + seen,
                    "Ar galinis stabdis taip pat hidraulinis?");
            case "HANDLEBAR_FLAT" -> new Note("руль прямой, а не изогнутый" + seen + ": решите, подходит ли вам такой", null);
            case "HANDLEBAR_UNCLEAR" -> new Note("руль может быть прямым: эту модель продают с прямым и с изогнутым" + seen,
                    "Ar vairas tiesus, ar lenktas (gravel)?");
            case "MAKER_IMPOSSIBLE" -> new Note("производителем указан " + c.evidence()
                    + ", но он делает только складные велосипеды: настоящий бренд неизвестен",
                    "Koks tikras dviračio gamintojas ir modelis? Ar galite atsiųsti užrašų ant rėmo ir stabdžių nuotraukas?");
            case "BRAKES_CONFLICT" -> new Note("данные о тормозах расходятся" + seen,
                    "Ar diskiniai stabdžiai hidrauliniai, ar mechaniniai?");
            case "BRAKES_MECHANICAL" -> new Note("тормоза механические" + seen,
                    a.brakes.value() == BrakeType.MECHANICAL ? "Ar stabdžiai diskiniai, ar ratlankiniai?" : null);
            case PreFilterResult.BRAKES_FACTORY_MECHANICAL -> new Note("тормоза, вероятно, механические: такие ставит завод на эту модель"
                    + seen, "Ar diskiniai stabdžiai hidrauliniai, ar mechaniniai?");
            case PreFilterResult.BRAKES_FACTORY_CABLE_HYDRAULIC -> CABLE_HYDRAULIC;
            case "WHEELS_UNKNOWN" -> new Note("размер колёс не указан", "Koks ratų dydis?");
            case "WHEELS_29_NEEDS_CHECK", "WHEELS_CONFLICT", "WHEELS_KIDS_SIZE_CONFLICT", "WHEELS_NEED_CHECK" ->
                    new Note("размер колёс нужно уточнить" + seen, "Koks tikslus ratų dydis ir padangų plotis?");
            case "CONDITION_BROKEN_PART" -> new Note("в описании сказано о поломке" + seen,
                    "Kas neveikia arba sugadinta ir kiek kainuotų remontas?");
            case "CONDITION_UNKNOWN" -> new Note("состояние не указано", "Kokia dviračio būklė, ar yra defektų?");
            default -> new Note(c.name() + ": " + c.reasonCode() + seen, null);
        };
    }
}
