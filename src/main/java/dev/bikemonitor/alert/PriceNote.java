package dev.bikemonitor.alert;

import dev.bikemonitor.eval.attribute.Material;
import dev.bikemonitor.eval.price.PriceComparison;

/** Tells how the price compares with similar bikes. These are asking prices, the real sale price is unknown. */
final class PriceNote {

    private static final int SAME_PERCENT = 5;
    private static final int SUSPICIOUS_PERCENT = -45;

    private PriceNote() {
    }

    static String text(PriceComparison p) {
        // bikes of the same component level differ much more than bikes of the same model
        String about = p.model() == null ? "примерно " : "";
        int d = p.differencePercent();
        String verdict = Math.abs(d) <= SAME_PERCENT ? "цена " + about + "как у похожих"
                : about + "на " + Math.abs(d) + (d < 0 ? "% дешевле похожих" : "% дороже похожих");
        return verdict + ": обычно просят " + p.median().toPlainString() + " € (" + p.count() + " " + ads(p.count()) + ", "
                + (p.model() == null ? "оборудование уровня " + level(p.level()) : p.model()) + ", " + material(p.material()) + ")";
    }

    static boolean suspiciouslyCheap(PriceComparison p) {
        return p.differencePercent() <= SUSPICIOUS_PERCENT;
    }

    static String ads(int n) {
        if (n % 10 == 1 && n % 100 != 11) {
            return "объявление";
        }
        return n % 10 >= 2 && n % 10 <= 4 && (n % 100 < 12 || n % 100 > 14) ? "объявления" : "объявлений";
    }

    /** Levels of ComponentClassifier. */
    private static String level(int level) {
        return switch (level) {
            case 0 -> "Claris/Sora";
            case 1 -> "Tiagra/GRX 400";
            case 2 -> "105/GRX 600";
            case 3 -> "Ultegra/GRX 820";
            default -> "Dura-Ace/GRX Di2";
        };
    }

    private static String material(Material material) {
        return switch (material) {
            case ALUMINIUM -> "алюминий";
            case CARBON -> "карбон";
            case STEEL -> "сталь";
            case TITANIUM -> "титан";
        };
    }
}
