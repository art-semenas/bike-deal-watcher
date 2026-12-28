package dev.bikemonitor.alert;

import dev.bikemonitor.eval.score.Score;

import java.util.ArrayList;
import java.util.List;

/** Explains the score in words, for a reader who does not know how it is calculated. */
final class ScoreNote {

    private static final int MAX_REASONS = 3;
    private static final String NO_SCORE = "Оценки нет: в объявлении слишком мало сведений";

    private ScoreNote() {
    }

    /** One line for the daily list. */
    static String summary(Score s) {
        return s.reliable() ? verdict(s.points()) + " (" + s.points() + " из 100), надёжность " + reliability(s.knownPercent())
                : NO_SCORE;
    }

    static String text(Score s) {
        if (!s.reliable()) {
            return NO_SCORE;
        }
        return "Оценка: " + verdict(s.points()) + " (" + s.points() + " из 100)"
                + line("👍 ", good(s, MAX_REASONS))
                + line("👎 ", bad(s, MAX_REASONS))
                + "\nℹ️ Надёжность оценки " + reliability(s.knownPercent()) + ": в объявлении есть "
                + s.knownPercent() + "% нужных сведений";
    }

    /** What raised the score, the most important first. */
    static List<String> good(Score s, int max) {
        return s.strengths(max).stream().map(ScoreNote::good).toList();
    }

    /** What lowered the score, the most important first. */
    static List<String> bad(Score s, int max) {
        List<String> bad = new ArrayList<>();
        if (s.damageMentioned()) {
            bad.add("упомянуты повреждения");
        }
        s.weaknesses(max - bad.size()).forEach(p -> bad.add(bad(p)));
        return bad;
    }

    private static String verdict(int points) {
        return points >= 75 ? "отличный вариант" : points >= 65 ? "хороший вариант"
                : points >= 50 ? "средний вариант" : "слабый вариант";
    }

    private static String reliability(int knownPercent) {
        return knownPercent >= 75 ? "высокая" : knownPercent >= 55 ? "средняя" : "низкая";
    }

    private static String line(String sign, List<String> reasons) {
        return reasons.isEmpty() ? "" : "\n" + sign + String.join(", ", reasons);
    }

    private static String good(Score.Part p) {
        return switch (p.criterion()) {
            case PRICE -> "дешевле похожих";
            case GROUPSET -> "хорошая группа (" + p.detail() + ")";
            case THRU_AXLES -> "сквозные оси";
            case YEAR -> "свежий, " + p.detail() + " год";
            case FORK -> "карбоновая вилка";
            case WEIGHT -> "лёгкий, " + p.detail() + " кг";
            case TYRES -> "широкие покрышки, " + p.detail() + " мм";
            case CONDITION -> "новый или как новый";
            case MILEAGE -> "небольшой пробег, " + p.detail() + " км";
            case DOCUMENTS -> "есть документы";
            case BRAND -> "известный бренд (" + p.detail() + ")";
            case DISTANCE -> p.value() == 1 ? "рядом (" + p.detail() + ")" : "недалеко или есть доставка";
        };
    }

    private static String bad(Score.Part p) {
        return switch (p.criterion()) {
            case PRICE -> "дороже похожих";
            case GROUPSET -> "простая или старая группа (" + p.detail() + ")";
            case THRU_AXLES -> "нет сквозных осей";
            case YEAR -> p.detail() == null ? "вероятно, старый" : "старый, " + p.detail() + " год";
            case FORK -> "вилка не карбоновая";
            case WEIGHT -> "тяжёлый, " + p.detail() + " кг";
            case TYRES -> "узкие покрышки, " + p.detail() + " мм";
            case CONDITION -> "состояние";
            case MILEAGE -> "большой пробег, " + p.detail() + " км";
            case DOCUMENTS -> "нет документов";
            case BRAND -> "малоизвестный бренд (" + p.detail() + ")";
            case DISTANCE -> "далеко (" + p.detail() + ")";
        };
    }
}
