package dev.bikemonitor.alert;

import dev.bikemonitor.eval.attribute.BikeAttributes;
import dev.bikemonitor.eval.price.PriceComparison;
import dev.bikemonitor.eval.score.Score;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.stream.Stream;

/** Builds the Telegram message (HTML mode). Everything that comes from the site is escaped. */
final class AlertMessage {

    private AlertMessage() {
    }

    /** price is null when there is nothing to compare with, score when the ad is about several bikes. */
    static String format(AlertRepository.Candidate c, AlertRules.Decision decision, PriceComparison price,
                         Score score, int riderHeightCm, OffsetDateTime now) {
        StringBuilder sb = new StringBuilder();
        sb.append(decision.outcome() == AlertRules.Outcome.REVIEW ? "❓ Нужно уточнить" : "✅ Подходит").append(" · ")
                .append(switch (c.kind()) {
                    case "price_drop" -> "📉 цена снизилась";
                    case RulesUpdateService.KIND -> "🔄 проверено заново";
                    default -> "🆕 новое объявление";
                }).append('\n');
        sb.append("<a href=\"").append(escape(c.url())).append("\">").append(escape(c.title())).append("</a>\n");

        if ("price_drop".equals(c.kind()) && c.oldPrice() != null && c.price() != null) {
            BigDecimal drop = c.oldPrice().subtract(c.price())
                    .multiply(BigDecimal.valueOf(100))
                    .divide(c.oldPrice(), 0, RoundingMode.HALF_UP);
            sb.append(money(c.oldPrice(), c.currency())).append(" → ").append(money(c.price(), c.currency()))
                    .append(" (−").append(drop.toPlainString()).append("%)");
        } else {
            sb.append(c.price() == null ? "цена не указана" : money(c.price(), c.currency()));
        }
        if (c.city() != null && !c.city().isBlank()) {
            sb.append(" · ").append(escape(c.city()));
        }
        sb.append('\n');
        if (c.price() != null && !decision.result().severalBikes()) {
            sb.append("💶 ").append(escape(price == null ? "мало данных, чтобы сравнить цену" : PriceNote.text(price))).append('\n');
        }
        if (score != null) {
            sb.append("⭐ ").append(escape(ScoreNote.text(score))).append('\n');
        }

        String equipment = decision.result().severalBikes() ? null : EquipmentNote.text(decision.result().attributes());
        if (equipment != null) {
            sb.append("⚙️ ").append(escape(equipment)).append('\n');
        }
        sb.append(decision.result().severalBikes() ? "несколько велосипедов" : size(decision.result().attributes()));
        // the size is shown above; the list card can still have an old one after the seller edits the listing
        List<String> params = c.params().stream().filter(p -> !p.startsWith("Rėmo dydis")).toList();
        if (!params.isEmpty()) {
            sb.append('\n').append(escape(String.join(", ", params)));
        }
        for (String damage : ReviewNotes.damage(decision.result())) {
            sb.append("\n⚠️ ").append(damage);
        }

        // a match can still have a minor unknown (wheel size), which is not worth a question
        List<ReviewNotes.Note> notes = decision.outcome() == AlertRules.Outcome.REVIEW
                ? ReviewNotes.unclear(decision.result(), riderHeightCm) : List.of();
        List<ReviewNotes.Note> toCheck = new ArrayList<>(ViewingNotes.of(c, decision.result(), now));
        if (price != null && PriceNote.suspiciouslyCheap(price)) {
            toCheck.add(new ReviewNotes.Note("цена намного ниже похожих: старый велосипед, скрытый дефект или обман", null));
        }
        section(sb, "Неясно", notes);
        section(sb, "Проверить", toCheck);
        List<String> questions = Stream.concat(notes.stream(), toCheck.stream()).map(ReviewNotes.Note::question).filter(Objects::nonNull).toList();
        if (!questions.isEmpty()) {
            // <code>: one tap in Telegram copies the whole text
            sb.append("\n\nВопрос продавцу:\n<code>Sveiki! ").append(escape(String.join(" ", questions))).append("</code>");
        }
        return sb.toString();
    }

    private static void section(StringBuilder sb, String title, List<ReviewNotes.Note> notes) {
        if (!notes.isEmpty()) {
            sb.append("\n\n").append(title).append(':');
            notes.forEach(n -> sb.append("\n• ").append(escape(n.text())));
        }
    }

    static String size(BikeAttributes a) {
        List<String> parts = new ArrayList<>();
        if (a.frameSizeCm.known()) {
            parts.add(a.frameSizeCm.value() + " cm");
        }
        if (a.sizeLabel.known()) {
            parts.add(a.sizeLabel.value().toUpperCase(Locale.ROOT));
        }
        if (a.riderHeight.known()) {
            parts.add("на рост " + a.riderHeight.value().minCm() + "–" + a.riderHeight.value().maxCm() + " cm");
        }
        return parts.isEmpty() ? "размер рамы не указан" : "рама " + escape(String.join(", ", parts));
    }

    static String money(BigDecimal value, String currency) {
        String symbol = "EUR".equals(currency) ? " €" : (currency == null ? "" : " " + currency);
        return value.stripTrailingZeros().toPlainString() + symbol;
    }

    static String interrupted(AlertRepository.Interrupted i) {
        return "ℹ️ Приложение остановилось, пока отправляло сообщение об этом велосипеде. Возможно, вы его уже получили.\n\n<b>"
                + escape(i.title()) + "</b>\n"
                + (i.price() == null ? "" : i.price().stripTrailingZeros().toPlainString() + " €\n") + escape(i.url());
    }

    static String escape(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }
}
