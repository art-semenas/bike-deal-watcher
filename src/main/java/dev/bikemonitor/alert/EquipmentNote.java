package dev.bikemonitor.alert;

import dev.bikemonitor.eval.attribute.BikeAttributes;
import dev.bikemonitor.eval.component.Drivetrain;
import dev.bikemonitor.eval.component.GroupsetInfo;

import java.util.List;

/** Names the groupset and the gears of the ad itself: the price line only tells the level of the bikes compared with. */
final class EquipmentNote {

    private EquipmentNote() {
    }

    /** null when the ad tells nothing about them. */
    static String text(BikeAttributes a) {
        String gears = a.drivetrain.known() && !a.drivetrain.conflicting() ? gears(a.drivetrain.value()) : null;
        GroupsetInfo g = a.groupset.value();
        if (g == null || !g.isKnown()) {
            return gears;
        }
        if (g.mixed()) {
            return names(g.mentioned()) + (gears == null ? "" : ", " + gears);
        }
        boolean guessed = g.inferred() && g.model() != null;
        String text = g.brand() + " " + (g.model() == null || guessed ? g.series() : name(g.model()))
                + (gears == null ? "" : (gears.contains("x") ? " " : ", ") + gears);
        if (a.groupset.conflicting()) {
            return text + ", упомянута и другая группа";
        }
        return guessed ? text + ", вероятно " + name(g.model()) : text;
    }

    /** "Shimano GRX, Tiagra, SRAM GX": the brand is not repeated. */
    private static String names(List<String> groupsets) {
        StringBuilder sb = new StringBuilder();
        String brand = "";
        for (String g : groupsets) {
            sb.append(sb.isEmpty() ? "" : ", ").append(g.startsWith(brand + " ") ? g.substring(brand.length() + 1) : g);
            brand = g.substring(0, g.indexOf(' '));
        }
        return sb.toString();
    }

    /** "GRX RX400" is written as in the price line and in most ads: "GRX 400". */
    private static String name(String model) {
        return model.replace("GRX RX", "GRX ");
    }

    private static String gears(Drivetrain d) {
        return d.chainrings() == null && d.speeds() != null ? d.speeds() + " скоростей" : d.label();
    }
}
