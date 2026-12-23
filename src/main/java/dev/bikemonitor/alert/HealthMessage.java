package dev.bikemonitor.alert;

import dev.bikemonitor.crawl.SiteProblems;
import dev.bikemonitor.crawl.SiteProblems.Problem;

import java.time.Duration;
import java.util.List;

/** Problem reports for the owner: what happened, what it means and what to do. */
final class HealthMessage {

    private HealthMessage() {
    }

    static String problem(Problem p) {
        return switch (p.kind()) {
            case BLOCKED -> {
                // the detail is "HTTP 403 for <url>", the address is only for the log
                String answer = p.detail() == null ? "" : " (" + AlertMessage.escape(p.detail().split(" for ")[0]) + ")";
                String effect = SiteProblems.PAGES.equals(p.subject())
                        ? "Новые объявления видны, но их страницы не открываются, поэтому сообщения о них задержатся."
                        : "Новые объявления и снижения цены сейчас не приходят.";
                yield "⚠️ Skelbiu.lt не пускает приложение" + answer + "\n" + effect
                        + "\n\nОно попробует снова по обычному расписанию. Обычно делать ничего не нужно. Если за сутки "
                        + "не пройдёт, проверьте, открывается ли сайт в браузере.";
            }
            case NO_LISTINGS -> "⚠️ На странице категории «" + AlertMessage.escape(p.subject()) + "» не найдено ни одного объявления"
                    + "\nСкорее всего, сайт изменил страницу. Новые объявления из этой категории не приходят."
                    + "\n\nЧто делать: если сообщение «снова работает» не придёт за пару часов, откройте категорию в браузере, "
                    + "сохраните исходный код страницы и попросите исправить чтение списка.";
            case STALE -> "⚠️ Объявления не обновляются уже больше " + HealthService.STALE_AFTER.toHours() + " часов"
                    + "\nНовые объявления и снижения цены сейчас не приходят."
                    + "\n\nЧто делать: проверьте интернет и перезапустите приложение. Если не поможет, посмотрите последние ошибки в его журнале.";
        };
    }

    static String recovered(List<Problem> over) {
        Duration longest = over.stream().map(p -> Duration.between(p.openedAt(), p.resolvedAt()))
                .max(Duration::compareTo).orElseThrow();
        String lasted = longest.toHours() > 0 ? longest.toHours() + " ч" : Math.max(1, longest.toMinutes()) + " мин";
        return "✅ Сбор объявлений снова работает\nПроблема длилась примерно " + lasted + ".";
    }
}
