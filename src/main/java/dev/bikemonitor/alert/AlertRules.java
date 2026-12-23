package dev.bikemonitor.alert;

import dev.bikemonitor.crawl.CrawlProperties;
import dev.bikemonitor.eval.attribute.ListingInput;
import dev.bikemonitor.eval.prefilter.CheckStatus;
import dev.bikemonitor.eval.prefilter.PreFilter;
import dev.bikemonitor.eval.prefilter.PreFilterResult;
import dev.bikemonitor.telegram.TelegramProperties;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Locale;
import java.util.OptionalInt;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/** Decides what happens to an alert candidate: the buyer profile (buyer.*) first, then the telegram.* filters. */
@Component
public class AlertRules {

    private static final Pattern FRAME = Pattern.compile("Rėmo dydis:\\s*(\\d{2,3})\\s*cm");

    private final TelegramProperties props;
    private final CrawlProperties crawlProps;
    private final PreFilter preFilter;

    public AlertRules(TelegramProperties props, CrawlProperties crawlProps, PreFilter preFilter) {
        this.props = props;
        this.crawlProps = crawlProps;
        this.preFilter = preFilter;
    }

    /** SEND: fits the buyer profile. REVIEW: nothing speaks against it, but something is unclear. */
    public enum Outcome { SEND, REVIEW, DROP, WAIT }

    /** result is null for WAIT; reason is set only for DROP. */
    public record Decision(Outcome outcome, PreFilterResult result, String reason) {
    }

    public Decision decide(AlertRepository.Candidate c) {
        if (mustWaitForDetails(c)) {
            return new Decision(Outcome.WAIT, null, null);
        }
        PreFilterResult result = preFilter.evaluate(toInput(c));
        if (result.overall() == CheckStatus.FAIL) {
            String reason = result.checks().stream()
                    .filter(check -> check.status() == CheckStatus.FAIL)
                    .map(check -> check.reasonCode() + (check.evidence() == null ? "" : " (" + check.evidence() + ")"))
                    .collect(Collectors.joining(", "));
            return new Decision(Outcome.DROP, result, reason);
        }
        if (!matchesTelegramFilters(c)) {
            return new Decision(Outcome.DROP, result, "TELEGRAM_FILTER");
        }
        return new Decision(result.overall() == CheckStatus.PASS ? Outcome.SEND : Outcome.REVIEW, result, null);
    }

    /**
     * Most facts are in the description, which arrives a few minutes after the listing itself.
     * Until then the alert waits (it is dropped silently once the listing is older than max-age).
     */
    private boolean mustWaitForDetails(AlertRepository.Candidate c) {
        return !c.detailsReady() && (c.categories().stream().anyMatch(crawlProps.detailsCategories()::contains)
                // found by its title or model in another category: its page is read too
                || c.categories().stream().noneMatch(props.categories()::contains));
    }

    ListingInput toInput(AlertRepository.Candidate c) {
        // a listing can be in several categories: use the first one alerts are configured for (none: found elsewhere)
        String category = props.categories().stream().filter(c.categories()::contains).findFirst().orElse(null);
        return new ListingInput(c.id(), c.url(), c.title(), c.description(), c.price(), c.currency(), c.city(),
                category, c.params(), c.details());
    }

    /** Optional extra filters telegram.*, on top of the buyer profile. */
    private boolean matchesTelegramFilters(AlertRepository.Candidate c) {
        if (props.maxPrice() != null && c.price() != null && c.price().compareTo(props.maxPrice()) > 0) {
            return false;
        }

        OptionalInt frame = frameCm(c);
        if (frame.isPresent()) {
            if (props.frameMinCm() != null && frame.getAsInt() < props.frameMinCm()) {
                return false;
            }
            if (props.frameMaxCm() != null && frame.getAsInt() > props.frameMaxCm()) {
                return false;
            }
        }

        String text = haystack(c);
        if (!props.keywords().isEmpty() && props.keywords().stream().noneMatch(k -> text.contains(lower(k)))) {
            return false;
        }
        return props.excludeKeywords().stream().noneMatch(k -> text.contains(lower(k)));
    }

    private static OptionalInt frameCm(AlertRepository.Candidate c) {
        List<String> params = c.params();
        for (String p : params) {
            Matcher m = FRAME.matcher(p);
            if (m.find()) {
                return OptionalInt.of(Integer.parseInt(m.group(1)));
            }
        }
        return OptionalInt.empty();
    }

    private static String haystack(AlertRepository.Candidate c) {
        StringBuilder sb = new StringBuilder(c.title());
        for (String p : c.params()) {
            sb.append(' ').append(p);
        }
        if (c.description() != null) {
            sb.append(' ').append(c.description());
        }
        return lower(sb.toString());
    }

    private static String lower(String s) {
        return s.toLowerCase(Locale.ROOT).trim();
    }
}
