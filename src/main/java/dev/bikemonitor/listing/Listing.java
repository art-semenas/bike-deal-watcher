package dev.bikemonitor.listing;

import java.math.BigDecimal;
import java.util.List;
import java.util.Locale;

/**
 * One listing card from a category page.
 * price and currency are null when the card has no numeric price.
 * postedRelative is the raw site text (e.g. "prieš 8 val."), not a real date.
 */
public record Listing(
        long externalId,
        String url,
        String title,
        BigDecimal price,
        String currency,
        String city,
        String postedRelative,
        List<String> params,
        String imageUrl) {

    public boolean matches(String keyword) {
        String k = keyword.toLowerCase(Locale.ROOT);
        return title.toLowerCase(Locale.ROOT).contains(k)
                || params.stream().anyMatch(p -> p.toLowerCase(Locale.ROOT).contains(k));
    }
}
