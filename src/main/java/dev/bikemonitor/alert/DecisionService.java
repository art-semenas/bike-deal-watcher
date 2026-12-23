package dev.bikemonitor.alert;

import dev.bikemonitor.eval.attribute.ListingInput;
import dev.bikemonitor.eval.prefilter.CheckStatus;
import dev.bikemonitor.eval.prefilter.PreFilterResult;
import dev.bikemonitor.eval.price.Market;
import dev.bikemonitor.eval.price.MarketPrices;
import dev.bikemonitor.eval.price.PriceComparison;
import dev.bikemonitor.eval.score.Score;
import dev.bikemonitor.eval.score.Scorer;
import dev.bikemonitor.telegram.TelegramProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * Saves what the rules say about every bike on sale, also about the ones that never become an alert. It only records:
 * alerts do not read it.
 */
@Service
public class DecisionService {

    private static final Logger log = LoggerFactory.getLogger(DecisionService.class);

    static final Duration INTERVAL = Duration.ofMinutes(30);
    /** The score moves a little whenever the price of a similar bike changes. That is not worth a new row. */
    private static final int SCORE_STEP = 5;

    private final AlertRepository listings;
    private final DecisionRepository decisions;
    private final AlertRules rules;
    private final RulesVersion version;
    private final TelegramProperties props;
    private final MarketPrices marketPrices;
    private final Scorer scorer;
    private OffsetDateTime lastRun;

    public DecisionService(AlertRepository listings, DecisionRepository decisions, AlertRules rules, RulesVersion version,
                           TelegramProperties props, MarketPrices marketPrices, Scorer scorer) {
        this.listings = listings;
        this.decisions = decisions;
        this.rules = rules;
        this.version = version;
        this.props = props;
        this.marketPrices = marketPrices;
        this.scorer = scorer;
    }

    public void run(OffsetDateTime now) {
        if (lastRun != null && now.isBefore(lastRun.plus(INTERVAL))) {
            return;
        }
        long rulesId = decisions.rulesId(version, now);
        Map<Long, DecisionRepository.Latest> latest = decisions.latest();
        Market market = marketPrices.load();
        List<Long> same = new ArrayList<>();
        int added = 0;
        int changedByRules = 0;
        for (AlertRepository.Candidate c : listings.active(props.categories())) {
            AlertRules.Decision decision = rules.decide(c);
            if (decision.outcome() == AlertRules.Outcome.WAIT) {
                continue;
            }
            DecisionRepository.Saved current = toSaved(c, decision, market, now.getYear());
            DecisionRepository.Latest before = latest.get(c.id());
            if (before != null && sameAnswer(before.saved(), current)) {
                if (before.lastRulesId() != rulesId) {
                    same.add(before.id());
                }
                continue;
            }
            decisions.add(current, rulesId, now);
            added++;
            if (before != null && before.lastRulesId() != rulesId && before.saved().outcome() != current.outcome()) {
                changedByRules++;
                log.info("New rules or settings: {} -> {} ({}) | {} | {}", before.saved().outcome(), current.outcome(),
                        current.reason(), c.title(), c.url());
            }
        }
        decisions.confirm(same, rulesId);
        lastRun = now;
        if (added > 0) {
            log.info("Saved {} new or changed decision(s), rules version {}, results changed by new rules: {}", added,
                    rulesId, changedByRules);
        }
    }

    private DecisionRepository.Saved toSaved(AlertRepository.Candidate c, AlertRules.Decision decision, Market market, int year) {
        ListingInput input = rules.toInput(c);
        PreFilterResult result = decision.result();
        PriceComparison price = market.compare(input, result).orElse(null);
        // rejected bikes get a score too: a high one is a hint that a rule may be wrong
        Score score = scorer.score(input, result, price, year).orElse(null);
        String reason = decision.outcome() != AlertRules.Outcome.REVIEW ? decision.reason() : result.checks().stream()
                .filter(check -> check.status() == CheckStatus.UNKNOWN)
                .map(PreFilterResult.Check::reasonCode)
                .collect(Collectors.joining(", "));
        return new DecisionRepository.Saved(c.id(), decision.outcome(), reason, c.price(),
                score == null ? null : score.points(), score == null ? null : score.knownPercent());
    }

    private static boolean sameAnswer(DecisionRepository.Saved a, DecisionRepository.Saved b) {
        return a.outcome() == b.outcome() && Objects.equals(a.reason(), b.reason()) && samePrice(a.price(), b.price())
                && close(a.score(), b.score()) && close(a.scoreKnown(), b.scoreKnown());
    }

    private static boolean samePrice(BigDecimal a, BigDecimal b) {
        return a == null || b == null ? a == b : a.compareTo(b) == 0;
    }

    private static boolean close(Integer a, Integer b) {
        return a == null || b == null ? a == b : Math.abs(a - b) < SCORE_STEP;
    }
}
