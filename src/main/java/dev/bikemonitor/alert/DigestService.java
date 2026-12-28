package dev.bikemonitor.alert;

import dev.bikemonitor.crawl.CrawlProperties;
import dev.bikemonitor.eval.attribute.ListingInput;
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
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;

/**
 * Once a day sends the best matching bikes that are still for sale, whenever they were posted. It is checked every few
 * minutes, so a list missed because the computer was off is sent after the start, once the site has been read again.
 */
@Service
public class DigestService {

    private static final Logger log = LoggerFactory.getLogger(DigestService.class);
    private static final ZoneId ZONE = ZoneId.of("Europe/Vilnius");

    /** price and score may be null. */
    record Item(AlertRepository.Candidate bike, AlertRules.Decision decision, PriceComparison price, Score score,
                boolean firstTime) {

        double rank() {
            return score == null || !score.reliable() ? -1 : score.rank();
        }
    }

    private final AlertRepository repository;
    private final AlertRules rules;
    private final TelegramClient telegram;
    private final TelegramProperties props;
    private final DigestProperties digest;
    private final CrawlProperties crawl;
    private final MarketPrices marketPrices;
    private final Scorer scorer;
    /** The day already dealt with, so that the bikes are not evaluated again on every check. */
    private LocalDate doneFor;
    private LocalDate waitLoggedFor;

    public DigestService(AlertRepository repository, AlertRules rules, TelegramClient telegram, TelegramProperties props,
                         DigestProperties digest, CrawlProperties crawl, MarketPrices marketPrices, Scorer scorer) {
        this.repository = repository;
        this.rules = rules;
        this.telegram = telegram;
        this.props = props;
        this.digest = digest;
        this.crawl = crawl;
        this.marketPrices = marketPrices;
        this.scorer = scorer;
    }

    public void run(OffsetDateTime now) {
        if (!props.enabled() || !telegram.isConfigured() || digest.size() == 0) {
            return;
        }
        ZonedDateTime local = now.atZoneSameInstant(ZONE);
        LocalDate today = local.toLocalDate();
        if (today.equals(doneFor) || local.toLocalTime().isBefore(digest.at())) {
            return;
        }
        if (repository.digestSentSince(today.atStartOfDay(ZONE).toOffsetDateTime())) {
            doneFor = today;
            return;
        }
        if (!repository.sweptSince(props.categories(), now.minus(crawl.fullMaxAge()))) {
            if (!today.equals(waitLoggedFor)) {
                log.info("The daily list waits for a full sweep, so that it does not offer sold bikes");
                waitLoggedFor = today;
            }
            return;
        }

        List<Item> matches = matches(now);
        if (matches.isEmpty()) {
            log.info("No daily list: no matching bikes for sale");
            doneFor = today;
            return;
        }
        List<Item> chosen = matches.stream().sorted(Comparator.comparingDouble(Item::rank).reversed()).limit(digest.size())
                // the sort is stable, so the better bike stays first within both groups
                .sorted(Comparator.comparing(Item::firstTime).reversed()).toList();
        try {
            telegram.sendMessage(DigestMessage.format(chosen, matches.size()));
        } catch (IOException e) {
            log.warn("The daily list was not sent, will retry: {}", e.getMessage());
            return;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return;
        }
        doneFor = today;
        chosen.forEach(i -> repository.recordSent(i.bike(), i.decision().outcome(), now));
        log.info("Sent the daily list: {} of {} matching bikes", chosen.size(), matches.size());
    }

    private List<Item> matches(OffsetDateTime now) {
        List<Item> items = new ArrayList<>();
        Set<Long> listedBefore = repository.listedInDigest();
        Market market = null;
        for (AlertRepository.Candidate c : repository.stillForSale(props.categories(), now.minus(crawl.goneRecheck()))) {
            AlertRules.Decision decision = rules.decide(c);
            if (decision.outcome() != AlertRules.Outcome.SEND) {
                continue;
            }
            if (market == null) {
                market = marketPrices.load();
            }
            ListingInput input = rules.toInput(c);
            PriceComparison price = market.compare(input, decision.result()).orElse(null);
            Score score = scorer.score(input, decision.result(), price, now.getYear()).orElse(null);
            items.add(new Item(c, decision, price, score, !listedBefore.contains(c.id())));
        }
        return items;
    }
}
