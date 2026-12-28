package dev.bikemonitor.alert;

import dev.bikemonitor.eval.attribute.ListingInput;
import dev.bikemonitor.eval.prefilter.BuyerProperties;
import dev.bikemonitor.eval.price.Market;
import dev.bikemonitor.eval.price.MarketPrices;
import dev.bikemonitor.eval.price.PriceComparison;
import dev.bikemonitor.eval.score.Score;
import dev.bikemonitor.eval.score.Scorer;
import dev.bikemonitor.telegram.TelegramClient;
import dev.bikemonitor.telegram.TelegramProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
public class AlertService {

    private static final Logger log = LoggerFactory.getLogger(AlertService.class);

    private final AlertRepository repository;
    private final AlertRules rules;
    private final TelegramClient telegram;
    private final TelegramProperties props;
    private final BuyerProperties buyer;
    private final MarketPrices marketPrices;
    private final Scorer scorer;
    /** Dropped alerts already logged: every run sees the same candidates again. */
    private final Set<String> loggedDrops = new HashSet<>();

    public AlertService(AlertRepository repository, AlertRules rules, TelegramClient telegram,
                        TelegramProperties props, BuyerProperties buyer, MarketPrices marketPrices,
                        Scorer scorer) {
        this.repository = repository;
        this.rules = rules;
        this.telegram = telegram;
        this.props = props;
        this.buyer = buyer;
        this.marketPrices = marketPrices;
        this.scorer = scorer;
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
        if (!reportInterrupted()) {
            return;
        }

        List<AlertRepository.Candidate> candidates = new ArrayList<>();
        candidates.addAll(repository.priceDrops(props.categories(), cutoff, props.priceDropMinPercent()));
        Map<Long, AlertRepository.Candidate> unannounced = new HashMap<>();
        for (AlertRepository.Candidate c : repository.newListings(props.categories(), cutoff)) {
            candidates.add(c);
            unannounced.put(c.id(), c);
        }

        int sent = 0;
        Market market = null;
        Set<String> drops = new HashSet<>();
        for (AlertRepository.Candidate c : candidates) {
            if (sent >= props.maxPerRun()) {
                break;
            }
            if ("new".equals(c.kind()) && !unannounced.containsKey(c.id())) {
                continue; // its price drop was sent a moment ago, one message is enough
            }
            AlertRules.Decision decision = rules.decide(c);
            if (decision.outcome() == AlertRules.Outcome.WAIT) {
                continue;
            }
            if (decision.outcome() == AlertRules.Outcome.DROP) {
                String key = c.id() + " " + c.kind() + " " + c.price() + " " + decision.reason();
                drops.add(key);
                if (loggedDrops.add(key)) {
                    log.info("No alert ({}): {} | {} | {}", c.kind(), decision.reason(), c.title(), c.url());
                }
                continue;
            }
            if (market == null) {
                market = marketPrices.load();
            }
            ListingInput input = rules.toInput(c);
            PriceComparison price = market.compare(input, decision.result()).orElse(null);
            Score score = scorer.score(input, decision.result(), price, now.getYear()).orElse(null);
            String message = AlertMessage.format(c, decision, price, score, buyer.riderHeightCm(), now);
            // written down first, so that a crash after sending cannot send it again
            if (!repository.claim(c, decision.outcome(), now)) {
                continue;
            }
            AlertRepository.Candidate asNew = unannounced.remove(c.id());
            if (asNew != null && asNew != c) {
                repository.claim(asNew, decision.outcome(), now);
            }
            try {
                telegram.sendMessage(message);
            } catch (IOException e) {
                repository.release(c.id());
                log.warn("Telegram send failed, will retry next run: {}", e.getMessage());
                return;
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }
            repository.delivered(c.id());
            sent++;
        }
        if (sent < props.maxPerRun()) {
            loggedDrops.retainAll(drops); // every candidate was looked at: forget the ones that are gone
        }
        if (sent > 0) {
            log.info("Sent {} Telegram alert(s)", sent);
        }
    }

    /**
     * The app stopped while it was sending. The full alert is not repeated, but a bike must not get lost either, so a
     * short note is sent. False: Telegram does not work now.
     */
    private boolean reportInterrupted() {
        for (AlertRepository.Interrupted i : repository.interrupted()) {
            try {
                telegram.sendMessage(AlertMessage.interrupted(i));
            } catch (IOException e) {
                log.warn("Telegram send failed, will retry next run: {}", e.getMessage());
                return false;
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return false;
            }
            repository.delivered(i.listingId());
        }
        return true;
    }
}
