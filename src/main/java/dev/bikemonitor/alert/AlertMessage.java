package dev.bikemonitor.alert;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.OptionalInt;

/** Builds the Telegram message (HTML mode). Everything that comes from the site is escaped. */
final class AlertMessage {

    private AlertMessage() {
    }

    static String format(AlertRepository.Candidate c, OptionalInt frameCm) {
        StringBuilder sb = new StringBuilder();
        sb.append("price_drop".equals(c.kind()) ? "📉 Цена снизилась" : "🆕 Новое объявление").append('\n');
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

        sb.append(frameCm.isPresent() ? "рама " + frameCm.getAsInt() + " cm" : "размер рамы не указан");
        if (!c.params().isEmpty()) {
            sb.append('\n').append(escape(String.join(", ", c.params())));
        }
        return sb.toString();
    }

    private static String money(BigDecimal value, String currency) {
        String symbol = "EUR".equals(currency) ? " €" : (currency == null ? "" : " " + currency);
        return value.stripTrailingZeros().toPlainString() + symbol;
    }

    static String escape(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }
}
