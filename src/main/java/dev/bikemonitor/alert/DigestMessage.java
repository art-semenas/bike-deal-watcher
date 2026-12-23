package dev.bikemonitor.alert;

import java.util.List;

/** The daily list (HTML mode): a few short lines per bike, the details are behind the link. */
final class DigestMessage {

    private DigestMessage() {
    }

    static String format(List<DigestService.Item> items, int matching) {
        StringBuilder sb = new StringBuilder("📋 Лучшие велосипеды в продаже: ").append(items.size())
                .append(" из ").append(matching).append(" подходящих");
        int number = 1;
        for (DigestService.Item i : items) {
            AlertRepository.Candidate c = i.bike();
            sb.append("\n\n").append(number++).append(". ").append(i.firstTime() ? "🆕 " : "")
                    .append("<a href=\"").append(AlertMessage.escape(c.url())).append("\">")
                    .append(AlertMessage.escape(c.title())).append("</a>\n")
                    .append(AlertMessage.money(c.price(), c.currency()));
            if (c.city() != null && !c.city().isBlank()) {
                sb.append(" · ").append(AlertMessage.escape(c.city()));
            }
            sb.append(" · ").append(AlertMessage.size(i.decision().result().attributes()));
            if (i.price() != null) {
                sb.append("\n💶 ").append(PriceNote.verdict(i.price()));
            }
            sb.append("\n⭐ ").append(i.score() == null ? "без оценки" : ScoreNote.summary(i.score()));
        }
        if (items.stream().anyMatch(DigestService.Item::firstTime)) {
            sb.append("\n\n🆕 впервые в этом списке");
        }
        return sb.toString();
    }
}
