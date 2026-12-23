package dev.bikemonitor.alert;

import dev.bikemonitor.crawl.SiteProblems;
import dev.bikemonitor.crawl.SiteProblems.Kind;
import dev.bikemonitor.crawl.SiteProblems.Problem;
import dev.bikemonitor.telegram.TelegramClient;
import dev.bikemonitor.telegram.TelegramProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.List;

/**
 * Tells in Telegram that the site cannot be read, because otherwise it looks like "no new bikes", and tells when it
 * works again. It only reports: the crawler keeps its usual schedule and never tries harder.
 */
@Service
public class HealthService {

    private static final Logger log = LoggerFactory.getLogger(HealthService.class);

    static final Duration STALE_AFTER = Duration.ofHours(6);
    private static final Duration REPEAT_PAUSE = Duration.ofHours(6);
    /** The check runs every few minutes. A longer gap means that the computer was asleep. */
    private static final Duration ASLEEP = Duration.ofMinutes(20);

    private final SiteProblems problems;
    private final TelegramClient telegram;
    private final TelegramProperties props;
    /** Time without a crawl counts only while the app was running. */
    private OffsetDateTime runningSince;
    private OffsetDateTime lastCheck;

    public HealthService(SiteProblems problems, TelegramClient telegram, TelegramProperties props) {
        this.problems = problems;
        this.telegram = telegram;
        this.props = props;
    }

    public void run(OffsetDateTime now) {
        if (!props.enabled() || !telegram.isConfigured()) {
            return;
        }
        if (lastCheck == null || Duration.between(lastCheck, now).compareTo(ASLEEP) > 0) {
            runningSince = now;
        }
        lastCheck = now;
        checkStale(now);

        try {
            for (Problem p : problems.toReport(now, REPEAT_PAUSE)) {
                telegram.sendMessage(HealthMessage.problem(p));
                problems.markReported(p, now);
                log.warn("Reported to Telegram: {} {} {}", p.kind(), p.subject(), p.detail());
            }
            List<Problem> over = problems.recovered();
            // while something else is still broken, "it works again" would be wrong
            if (!over.isEmpty() && problems.open().isEmpty()) {
                telegram.sendMessage(HealthMessage.recovered(over));
                over.forEach(p -> problems.markRecoveryReported(p, now));
                log.info("Reported to Telegram: the site is read normally again");
            }
        } catch (IOException e) {
            log.warn("Problem report was not sent, will retry: {}", e.getMessage());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private void checkStale(OffsetDateTime now) {
        OffsetDateTime lastSuccess = problems.lastSuccess(props.categories()).orElse(null);
        List<Problem> open = problems.open();
        for (Problem p : open) {
            if (p.kind() == Kind.STALE && lastSuccess != null && lastSuccess.isAfter(p.openedAt())) {
                problems.resolve(Kind.STALE, p.subject(), now);
            }
        }
        OffsetDateTime since = lastSuccess == null || lastSuccess.isBefore(runningSince) ? runningSince : lastSuccess;
        // a known cause was reported already
        if (open.isEmpty() && !since.plus(STALE_AFTER).isAfter(now)) {
            problems.open(Kind.STALE, SiteProblems.LISTS, null, now);
        }
    }
}
