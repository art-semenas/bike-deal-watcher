package dev.bikemonitor.eval.attribute;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/**
 * What the rules need to know about a listing. description and details are null until the listing page has
 * been read. Seller data (name, phone, account) is deliberately not part of it.
 */
public record ListingInput(long id, String url, String title, String description, BigDecimal price, String currency,
                           String city, String category, List<String> params, Map<String, String> details) {

    public ListingInput {
        params = params == null ? List.of() : params;
        details = details == null ? Map.of() : details;
    }

    /** Short form for tests and quick checks. */
    public static ListingInput of(String title, String description, String price, String category) {
        return new ListingInput(0, null, title, description, price == null ? null : new BigDecimal(price), "EUR",
                null, category, List.of(), Map.of());
    }
}
