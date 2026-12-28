package dev.bikemonitor.alert;

import dev.bikemonitor.eval.prefilter.CheckStatus;
import dev.bikemonitor.eval.prefilter.PreFilterResult;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;

/** What Telegram gets after a change of rules (HTML mode), except the matches: they look like any other alert. */
final class RulesUpdateMessage {

    /** Telegram takes 4096 characters. The limit is lower because the tags are counted here too. */
    private static final int MAX_LENGTH = 3900;

    /** One message and the bikes it names. */
    record Part(String text, List<DigestService.Item> bikes) {
    }

    private RulesUpdateMessage() {
    }

    /** everything: no earlier message is known to follow the rules, so all of them are out of date. */
    static String intro(RulesUpdateService.Changes c, boolean everything) {
        StringBuilder sb = new StringBuilder("🔄 <b>Правила изменились, велосипеды в продаже проверены заново</b>\n");
        sb.append(everything ? "Сообщения выше сделаны по старым правилам. Смотрите только то, что ниже."
                : "Ниже только велосипеды, по которым ответ стал другим. Остальные сообщения верны.").append("\n\n");
        List<String> counts = new ArrayList<>();
        if (!c.fits().isEmpty()) {
            counts.add("✅ Подходят: " + c.fits().size() + ", каждый отдельным сообщением, сначала лучшие");
        }
        if (!c.unclear().isEmpty()) {
            counts.add("❓ Нужно уточнить у продавца: " + c.unclear().size() + ", списком");
        }
        if (!c.dropped().isEmpty()) {
            counts.add("❌ Присылал раньше, но они не подходят: " + c.dropped().size() + ", списком");
        }
        sb.append(String.join("\n", counts));
        if (everything) {
            sb.append("""


                    <b>Как читать сообщение</b>
                    ✅ размер, тормоза, цена и тип подходят, можно писать продавцу
                    ❓ против велосипеда ничего нет, но чего-то важного в объявлении не хватает
                    💶 цена рядом с ценами похожих велосипедов
                    ⭐ оценка до 100, 👍 что хорошо, 👎 что плохо
                    ⚙️ оборудование, под ним размер рамы
                    ⚠️ продавец пишет о повреждении
                    «Проверить»: что узнать до поездки
                    «Вопрос продавцу»: нажмите на текст, и он скопируется""");
        }
        return sb.toString();
    }

    static List<Part> unclear(List<DigestService.Item> bikes, int riderHeightCm) {
        return split("❓ <b>Нужно уточнить у продавца</b>\nНажмите на вопрос, чтобы скопировать его.", bikes, i -> {
            List<ReviewNotes.Note> notes = ReviewNotes.unclear(i.decision().result(), riderHeightCm);
            String questions = notes.stream().map(ReviewNotes.Note::question).filter(Objects::nonNull)
                    .collect(Collectors.joining(" "));
            return "\n\n" + bike(i) + notes.stream().map(n -> "\n• " + AlertMessage.escape(n.text())).collect(Collectors.joining())
                    + (questions.isEmpty() ? "" : "\n<code>Sveiki! " + AlertMessage.escape(questions) + "</code>");
        });
    }

    static List<Part> dropped(List<DigestService.Item> bikes) {
        return split("❌ <b>Присылал раньше, но они не подходят</b>\n", bikes, i -> "\n" + bike(i) + ": " + reasons(i.decision()));
    }

    private static String bike(DigestService.Item i) {
        AlertRepository.Candidate c = i.bike();
        return "<a href=\"" + AlertMessage.escape(c.url()) + "\">" + AlertMessage.escape(c.title()) + "</a>, "
                + (c.price() == null ? "цена не указана" : AlertMessage.money(c.price(), c.currency()))
                + (c.city() == null || c.city().isBlank() ? "" : ", " + AlertMessage.escape(c.city()));
    }

    private static List<Part> split(String title, List<DigestService.Item> bikes, Function<DigestService.Item, String> text) {
        List<Part> parts = new ArrayList<>();
        StringBuilder sb = new StringBuilder(title);
        List<DigestService.Item> named = new ArrayList<>();
        for (DigestService.Item i : bikes) {
            String next = text.apply(i);
            if (!named.isEmpty() && sb.length() + next.length() > MAX_LENGTH) {
                parts.add(new Part(sb.toString(), named));
                sb = new StringBuilder(title);
                named = new ArrayList<>();
            }
            sb.append(next);
            named.add(i);
        }
        if (!named.isEmpty()) {
            parts.add(new Part(sb.toString(), named));
        }
        return parts;
    }

    private static String reasons(AlertRules.Decision d) {
        List<String> failed = d.result().checks().stream().filter(c -> c.status() == CheckStatus.FAIL)
                .map(RulesUpdateMessage::reason).distinct().toList();
        return failed.isEmpty() ? "не проходит фильтры telegram.*" : String.join(", ", failed);
    }

    private static String reason(PreFilterResult.Check c) {
        return switch (c.reasonCode()) {
            case "PRICE_ABOVE_MAX" -> "дороже вашего предела";
            case "PRICE_BELOW_MIN" -> "дешевле вашего минимума";
            case "TYPE_WANTED_AD" -> "это объявление о покупке";
            case "TYPE_FRAMESET" -> "только рама";
            case "BRAKES_RIM" -> "ободные тормоза";
            case PreFilterResult.BRAKES_FACTORY_CABLE_HYDRAULIC -> "тормоза TRP HY/RD";
            case "CONDITION_PARTS_ONLY" -> "на запчасти";
            case "CONDITION_NOT_WORKING" -> "не работает";
            case "CONDITION_ACCIDENT" -> "был в аварии";
            default -> switch (c.name()) {
                case "type" -> "не гравел";
                case "size" -> "не ваш размер";
                case "brakes" -> "механические тормоза";
                case "wheels" -> "детские колёса";
                case "handlebar" -> "прямой руль";
                default -> c.reasonCode();
            };
        };
    }
}
