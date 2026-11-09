package dev.bikemonitor.listing;

import java.util.Map;

/** Data from a listing's own page. description is null when the seller wrote none. */
public record ListingDetails(String description, Map<String, String> details) {
}
