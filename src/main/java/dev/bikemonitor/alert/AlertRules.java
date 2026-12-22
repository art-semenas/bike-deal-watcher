package dev.bikemonitor.alert;

import dev.bikemonitor.crawl.CrawlProperties;
import dev.bikemonitor.telegram.TelegramProperties;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Locale;
import java.util.OptionalInt;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Component
public class AlertRules {

    private static final Pattern FRAME = Pattern.compile("Rėmo dydis:\\s*(\\d{2,3})\\s*cm");

    private final TelegramProperties props;
    private final CrawlProperties crawlProps;

    public AlertRules(TelegramProperties props, CrawlProperties crawlProps) {
        this.props = props;
        this.crawlProps = crawlProps;
    }

    public boolean matches(AlertRepository.Candidate c) {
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

    /**
     * Keyword filters look at the description, which arrives a little after the listing itself.
     * Until then the alert waits (it is dropped silently once the listing is older than max-age).
     */
    public boolean mustWaitForDetails(AlertRepository.Candidate c) {
        boolean usesText = !props.keywords().isEmpty() || !props.excludeKeywords().isEmpty();
        return usesText && !c.detailsFetched() && c.categories().stream().anyMatch(crawlProps.detailsCategories()::contains);
    }

    public static OptionalInt frameCm(AlertRepository.Candidate c) {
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
