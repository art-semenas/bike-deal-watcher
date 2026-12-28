package dev.bikemonitor.alert;

import dev.bikemonitor.crawl.CrawlProperties;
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
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * After a change of the rules or the buyer settings, older Telegram messages can be wrong. This repeats the bikes on
 * sale whose answer differs from the last one sent: matches one by one, unclear bikes and bikes that no longer fit as
 * lists. Nothing is sent when no answer changed. Messages from before the answers were saved count as changed, so the
 * first run repeats everything.
 */
@Service
public class RulesUpdateService {

    static final String KIND = "rules";

    private static final Logger log = LoggerFactory.getLogger(RulesUpdateService.class);

    /** The best bikes come first in each list. */
    record Changes(List<DigestService.Item> fits, List<DigestService.Item> unclear, List<DigestService.Item> dropped) {

        boolean isEmpty() {
            return fits.isEmpty() && unclear.isEmpty() && dropped.isEmpty();
        }
    }

    private final AlertRepository repository;
    private final DecisionRepository decisions;
    private final AlertRules rules;
    private final RulesVersion version;
    private final TelegramClient telegram;
    private final TelegramProperties props;
    private final BuyerProperties buyer;
    private final CrawlProperties crawl;
    private final MarketPrices marketPrices;
    private final Scorer scorer;
    /** The rules cannot change while the app runs. */
    private boolean done;
    private boolean introSent;
    private boolean waitLogged;

    public RulesUpdateService(AlertRepository repository, DecisionRepository decisions, AlertRules rules,
                              RulesVersion version, TelegramClient telegram, TelegramProperties props,
                              BuyerProperties buyer, CrawlProperties crawl, MarketPrices marketPrices, Scorer scorer) {
        this.repository = repository;
        this.decisions = decisions;
        this.rules = rules;
        this.version = version;
        this.telegram = telegram;
        this.props = props;
        this.buyer = buyer;
        this.crawl = crawl;
        this.marketPrices = marketPrices;
        this.scorer = scorer;
    }

    /** Sends at most telegram.max-per-run messages and goes on in the next run. */
    public void run(OffsetDateTime now) {
        if (done || !props.enabled() || !telegram.isConfigured()) {
            return;
        }
        long rulesId = decisions.rulesId(version, now);
        Optional<Long> last = decisions.lastAnnounced();
        if (last.isPresent() && last.get() == rulesId) {
            done = true;
            return;
        }
        if (!repository.sweptSince(props.categories(), now.minus(crawl.fullMaxAge()))) {
            if (!waitLogged) {
                log.info("The rules changed. Repeating the bikes waits for a full sweep, so that it does not offer sold ones");
                waitLogged = true;
            }
            return;
        }
        try {
            if (!send(changes(last.isEmpty(), now), last.isEmpty(), now)) {
                return;
            }
        } catch (IOException e) {
            log.warn("Repeating bikes after a change of rules failed, will go on in the next run: {}", e.getMessage());
            return;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return;
        }
        decisions.announced(rulesId, now);
        done = true;
        log.info("Telegram is in line with rules version {}", rulesId);
    }

    /** False: there is more to send. */
    private boolean send(Changes changes, boolean everything, OffsetDateTime now) throws IOException, InterruptedException {
        if (changes.isEmpty()) {
            return true;
        }
        if (!introSent) {
            telegram.sendMessage(RulesUpdateMessage.intro(changes, everything));
            introSent = true;
        }
        int left = props.maxPerRun();
        for (DigestService.Item i : changes.fits()) {
            if (left-- <= 0) {
                return false;
            }
            telegram.sendMessage(AlertMessage.format(i.bike(), i.decision(), i.price(), i.score(), buyer.riderHeightCm(), now));
            repository.recordSent(i.bike(), i.decision().outcome(), now);
        }
        List<RulesUpdateMessage.Part> lists = new ArrayList<>(RulesUpdateMessage.unclear(changes.unclear(), buyer.riderHeightCm()));
        lists.addAll(RulesUpdateMessage.dropped(changes.dropped()));
        for (RulesUpdateMessage.Part part : lists) {
            if (left-- <= 0) {
                return false;
            }
            telegram.sendMessage(part.text());
            part.bikes().forEach(i -> repository.recordSent(i.bike(), i.decision().outcome(), now));
        }
        return true;
    }

    private Changes changes(boolean everything, OffsetDateTime now) {
        Changes changes = new Changes(new ArrayList<>(), new ArrayList<>(), new ArrayList<>());
        Map<Long, AlertRules.Outcome> told = repository.lastTold(everything);
        OffsetDateTime alertsFrom = now.minus(props.maxAge());
        Market market = null;
        for (AlertRepository.Candidate c : repository.stillForSale(props.categories(), now.minus(crawl.goneRecheck()))) {
            boolean known = told.containsKey(c.id());
            if (!known && c.firstSeen() != null && c.firstSeen().isAfter(alertsFrom)) {
                continue; // still a new ad: AlertService sends it
            }
            AlertRules.Decision decision = rules.decide(c);
            AlertRules.Outcome outcome = decision.outcome();
            if (outcome == AlertRules.Outcome.WAIT || outcome == told.get(c.id())
                    || outcome == AlertRules.Outcome.DROP && !known) {
                continue;
            }
            if (market == null) {
                market = marketPrices.load();
            }
            ListingInput input = rules.toInput(c);
            PriceComparison price = market.compare(input, decision.result()).orElse(null);
            Score score = scorer.score(input, decision.result(), price, now.getYear()).orElse(null);
            (outcome == AlertRules.Outcome.SEND ? changes.fits() : outcome == AlertRules.Outcome.REVIEW
                    ? changes.unclear() : changes.dropped())
                    .add(new DigestService.Item(c.withKind(KIND), decision, price, score, false));
        }
        for (List<DigestService.Item> list : List.of(changes.fits(), changes.unclear(), changes.dropped())) {
            list.sort(Comparator.comparingDouble(DigestService.Item::rank).reversed());
        }
        return changes;
    }
}
