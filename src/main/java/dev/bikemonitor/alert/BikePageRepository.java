package dev.bikemonitor.alert;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** What the web page and the MCP tools show and alerts do not need. Read-only. */
@Repository
public class BikePageRepository {

    /** imageUrl may be null. removed: the ad's own page said that it is gone. */
    public record Extra(String imageUrl, OffsetDateTime lastSeen, boolean removed) {
    }

    public record PricePoint(BigDecimal price, OffsetDateTime since) {
    }

    private final JdbcClient jdbc;

    public BikePageRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public Map<Long, Extra> extras(List<Long> listingIds) {
        Map<Long, Extra> extras = new HashMap<>();
        if (!listingIds.isEmpty()) {
            jdbc.sql("SELECT id, image_url, last_seen, status FROM listing WHERE id IN (:ids)").param("ids", listingIds)
                    .query(rs -> {
                        extras.put(rs.getLong("id"), new Extra(rs.getString("image_url"),
                                rs.getObject("last_seen", OffsetDateTime.class), !rs.getString("status").equals("active")));
                    });
        }
        return extras;
    }

    /** The number of an ad on the site is not its id here. */
    public Optional<Long> idOfAd(long siteNumber) {
        return jdbc.sql("SELECT id FROM listing WHERE external_id = :n").param("n", siteNumber).query(Long.class).optional();
    }

    /** Oldest first. */
    public List<PricePoint> prices(long listingId) {
        return jdbc.sql("SELECT price, seen_at FROM price_history WHERE listing_id = :id AND price IS NOT NULL ORDER BY seen_at, id")
                .param("id", listingId)
                .query((rs, i) -> new PricePoint(rs.getBigDecimal("price"), rs.getObject("seen_at", OffsetDateTime.class)))
                .list();
    }

    /** When the site was last read without an error, null: never. */
    public OffsetDateTime lastCrawl(List<String> categories) {
        return categories.isEmpty() ? null : jdbc.sql("SELECT max(finished_at) AS t FROM crawl_run WHERE status = 'ok' AND category IN (:cats)")
                .param("cats", categories)
                .query((rs, i) -> new OffsetDateTime[]{rs.getObject("t", OffsetDateTime.class)})
                .single()[0];
    }
}
