package dev.bikemonitor.eval.prefilter;

import dev.bikemonitor.eval.attribute.ListingInput;
import dev.bikemonitor.eval.text.NormalizedText;
import dev.bikemonitor.eval.text.TextNormalizer;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Runs the pre-filter over every active listing in the database and prints a summary, so that the rules can be
 * checked against real data before anything depends on them. Read-only. Enable with --eval.prefilter-report=true.
 */
@Component
@ConditionalOnProperty(name = "eval.prefilter-report", havingValue = "true")
public class PreFilterReport implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(PreFilterReport.class);

    private final EvalRepository repository;
    private final PreFilter preFilter;
    private final BuyerProperties buyer;
    private final List<String> categories;

    public PreFilterReport(EvalRepository repository, PreFilter preFilter, BuyerProperties buyer,
                           @Value("${eval.report-categories:gravel-krosiniai-dviraciai}") List<String> categories) {
        this.repository = repository;
        this.preFilter = preFilter;
        this.buyer = buyer;
        this.categories = categories;
    }

    @Override
    public void run(String... args) {
        List<ListingInput> all = repository.activeListings(categories);
        Map<CheckStatus, Integer> overall = new EnumMap<>(CheckStatus.class);
        Map<String, Integer> reasons = new HashMap<>();
        Map<String, Integer> warnings = new HashMap<>();
        Map<String, List<String>> failSamples = new LinkedHashMap<>();
        Map<String, List<String>> unknownSamples = new LinkedHashMap<>();
        List<String> groupsetMisses = new ArrayList<>();
        MarketSummary market = new MarketSummary(buyer.toProfile());
        int withDescription = 0;
        int groupsetFound = 0;

        for (ListingInput in : all) {
            PreFilterResult r = preFilter.evaluate(in);
            market.add(in, r);
            overall.merge(r.overall(), 1, Integer::sum);
            for (PreFilterResult.Check c : r.checks()) {
                reasons.merge(c.name() + ": " + c.reasonCode() + " (" + c.status() + ")", 1, Integer::sum);
                if (c.status() == CheckStatus.FAIL) {
                    addSample(failSamples, c.reasonCode(),
                            c.reasonCode() + " | " + in.title() + " | " + c.evidence() + " | " + in.url());
                } else if (c.status() == CheckStatus.UNKNOWN) {
                    addSample(unknownSamples, c.reasonCode(),
                            c.reasonCode() + " | " + in.title() + " | " + in.url());
                }
            }
            for (String w : r.warnings()) {
                warnings.merge(w, 1, Integer::sum);
            }
            if (in.description() != null) {
                withDescription++;
            }
            if (r.attributes().groupset.known()) {
                groupsetFound++;
            } else if (groupsetMisses.size() < 12) {
                String mention = groupsetBrandMention(in);
                if (mention != null) {
                    groupsetMisses.add(in.title() + " | " + mention);
                }
            }
        }

        log.info("PRE-FILTER REPORT: {} active listings in {}, {} with a read description",
                all.size(), categories, withDescription);
        log.info("Overall: {}", overall);
        log.info("Groupset recognised in {} listings", groupsetFound);
        for (MarketSummary.Row row : market.rows()) {
            log.info("Market up to {} EUR, other checks not failed: hydraulic={}, mechanical={}, brakes unclear={}",
                    row.maxPrice(), row.hydraulic(), row.mechanical(), row.unclear());
        }
        top(reasons, "Checks", 35);
        top(warnings, "Warnings", 12);
        failSamples.values().forEach(samples -> samples.forEach(s -> log.info("FAIL sample: {}", s)));
        unknownSamples.values().forEach(samples -> samples.forEach(s -> log.info("UNKNOWN sample: {}", s)));
        groupsetMisses.forEach(s -> log.info("Groupset brand mentioned but not recognised: {}", s));
    }

    private static void addSample(Map<String, List<String>> samples, String reason, String sample) {
        List<String> forReason = samples.computeIfAbsent(reason, k -> new ArrayList<>());
        if (forReason.size() < 2) {
            forReason.add(sample);
        }
    }

    /** The first brand mention with its surroundings, so that a real classifier miss is visible in the report. */
    private static String groupsetBrandMention(ListingInput in) {
        String text = in.title() + " " + (in.description() == null ? "" : in.description());
        NormalizedText normalized = TextNormalizer.normalize(text);
        String plain = normalized.plain();
        int start = -1;
        for (String brand : List.of("shimano", "sram", "grx")) {
            int at = plain.indexOf(brand);
            if (at >= 0 && (start < 0 || at < start)) {
                start = at;
            }
        }
        if (start < 0) {
            return null;
        }
        int end = start;
        while (end < plain.length() && Character.isLetterOrDigit(plain.charAt(end))) {
            end++;
        }
        return normalized.snippet(start, end, 60);
    }

    private static void top(Map<String, Integer> counts, String title, int limit) {
        counts.entrySet().stream()
                .sorted((a, b) -> Integer.compare(b.getValue(), a.getValue()))
                .limit(limit)
                .forEach(e -> log.info("{} {} x {}", title, e.getKey(), e.getValue()));
    }
}
