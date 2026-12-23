package dev.bikemonitor.alert;

import dev.bikemonitor.alert.ReviewNotes.Note;
import dev.bikemonitor.eval.attribute.Condition;
import dev.bikemonitor.eval.attribute.ListingInput;
import dev.bikemonitor.eval.attribute.UsageFacts;
import dev.bikemonitor.eval.prefilter.CheckStatus;
import dev.bikemonitor.eval.prefilter.PreFilterResult;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

/**
 * Things to check before buying: missing facts, signs of age, changed parts, price history. They never change the
 * verdict, because most sellers leave something out.
 */
final class ViewingNotes {

    private static final int OLD_YEARS = 5;
    private static final int MANY_KM = 5000;
    private static final int BIG_DROP_PERCENT = 15;
    private static final int LONG_LISTED_DAYS = 30;

    private ViewingNotes() {
    }

    static List<Note> of(AlertRepository.Candidate c, PreFilterResult r, OffsetDateTime now) {
        List<Note> notes = new ArrayList<>();
        if (r.has(PreFilterResult.BRAKES_FACTORY_HYDRAULIC)) {
            notes.add(new Note("тип тормозов продавец не указал; с завода на этой модели гидравлические",
                    "Ar diskiniai stabdžiai hidrauliniai?"));
        }
        if (r.checks().stream().anyMatch(b -> b.status() == CheckStatus.PASS
                && b.reasonCode().equals(PreFilterResult.BRAKES_FACTORY_CABLE_HYDRAULIC))) {
            notes.add(ReviewNotes.CABLE_HYDRAULIC);
        }
        // with several bikes in the ad, or without its page, the text says nothing reliable about "the" bike
        if (!r.severalBikes() && (c.description() != null || !c.details().isEmpty())) {
            bike(notes, UsageFacts.read(new ListingInput(c.id(), c.url(), c.title(), c.description(), c.price(),
                    c.currency(), c.city(), null, c.params(), c.details()), r.attributes()), r, now);
        }
        priceHistory(notes, c, now);
        return notes;
    }

    private static void bike(List<Note> notes, UsageFacts u, PreFilterResult r, OffsetDateTime now) {
        boolean brandNew = r.attributes().condition.value() == Condition.NEW;
        boolean noMileage = u.mileage() == null && !brandNew;

        List<String> missing = new ArrayList<>();
        if (!u.yearStated()) {
            missing.add("год");
        }
        if (noMileage) {
            missing.add("пробег");
        }
        if (!u.documents()) {
            missing.add("документы");
        }
        if (!missing.isEmpty()) {
            List<String> ask = new ArrayList<>();
            if (!u.yearStated() && noMileage) {
                ask.add("Kelintų metų dviratis ir kiek maždaug nuvažiuota?");
            } else if (!u.yearStated()) {
                ask.add("Kelintų metų dviratis?");
            } else if (noMileage) {
                ask.add("Kiek maždaug nuvažiuota?");
            }
            if (!u.documents()) {
                ask.add("Ar turite pirkimo dokumentus?");
            }
            notes.add(new Note("не указаны: " + String.join(", ", missing), String.join(" ", ask)));
        }

        boolean worn = false;
        Integer year = r.attributes().modelYear.value();
        if (year != null && now.getYear() - year >= OLD_YEARS) {
            notes.add(new Note("велосипед " + year + " года", null));
            worn = true;
        } else if (!u.yearStated() && u.oldGroupset() != null) {
            notes.add(new Note("старое поколение группы (" + u.oldGroupset() + "): вероятно, не новее 2022 года", null));
            worn = true;
        }
        if (u.mileageKm() != null && u.mileageKm() >= MANY_KM) {
            notes.add(new Note("большой пробег («" + u.mileage() + "»)", null));
            worn = true;
        }
        if (worn && !u.drivetrainReplaced()) {
            notes.add(new Note("износ цепи и кассеты", "Kada keista grandinė ir kasetė?"));
        }
        if (u.changedParts() != null) {
            notes.add(new Note("заменены детали («" + u.changedParts() + "»)",
                    "Kodėl keistos dalys, ar dviratis buvo kritęs?"));
        }
    }

    private static void priceHistory(List<Note> notes, AlertRepository.Candidate c, OffsetDateTime now) {
        if (c.price() != null && c.highestPrice() != null && c.highestPrice().signum() > 0) {
            int drop = c.highestPrice().subtract(c.price()).multiply(BigDecimal.valueOf(100))
                    .divide(c.highestPrice(), 0, RoundingMode.HALF_UP).intValue();
            if (drop >= BIG_DROP_PERCENT) {
                notes.add(new Note("цена упала на " + drop + "% (было " + c.highestPrice().stripTrailingZeros().toPlainString()
                        + ")", "Ar kaina sumažinta dėl kokių nors trūkumų?"));
            }
        }
        if (c.firstSeen() != null) {
            long days = ChronoUnit.DAYS.between(c.firstSeen(), now);
            if (days >= LONG_LISTED_DAYS) {
                notes.add(new Note("продаётся давно: минимум с "
                        + c.firstSeen().format(DateTimeFormatter.ofPattern("dd.MM.yyyy")) + ", можно торговаться", null));
            }
        }
    }
}
