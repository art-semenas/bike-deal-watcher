package dev.bikemonitor.alert;

import dev.bikemonitor.telegram.TelegramClient;
import dev.bikemonitor.telegram.TelegramProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;

@Service
public class AlertService {

    private static final Logger log = LoggerFactory.getLogger(AlertService.class);

    private final AlertRepository repository;
    private final AlertRules rules;
    private final TelegramClient telegram;
    private final TelegramProperties props;

    public AlertService(AlertRepository repository, AlertRules rules, TelegramClient telegram,
                        TelegramProperties props) {
        this.repository = repository;
        this.rules = rules;
        this.telegram = telegram;
        this.props = props;
    }

    public void run() {
        if (!props.enabled()) {
            return;
        }
        if (!telegram.isConfigured()) {
            log.error("telegram.enabled=true but TELEGRAM_BOT_TOKEN or TELEGRAM_CHAT_ID is not set");
            return;
        }

        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        OffsetDateTime cutoff = now.minus(props.maxAge());

        List<AlertRepository.Candidate> candidates = new ArrayList<>();
        candidates.addAll(repository.priceDrops(props.categories(), cutoff, props.priceDropMinPercent()));
        candidates.addAll(repository.newListings(props.categories(), cutoff));

        int sent = 0;
        for (AlertRepository.Candidate c : candidates) {
            if (sent >= props.maxPerRun()) {
                break;
            }
            if (!rules.matches(c) || rules.mustWaitForDetails(c)) {
                continue;
            }
            try {
                telegram.sendMessage(AlertMessage.format(c, AlertRules.frameCm(c)));
            } catch (IOException e) {
                log.warn("Telegram send failed, will retry next run: {}", e.getMessage());
                return;
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }
            repository.recordSent(c, now);
            sent++;
        }
        if (sent > 0) {
            log.info("Sent {} Telegram alert(s)", sent);
        }
    }
}
