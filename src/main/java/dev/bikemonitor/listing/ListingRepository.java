package dev.bikemonitor.listing;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.bikemonitor.eval.prefilter.GravelBikes;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.sql.Types;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;

/** Phone numbers and emails are removed from the texts before they are stored, see Contacts. */
@Repository
public class ListingRepository {

    public enum Outcome { NEW, PRICE_CHANGED, UNCHANGED }

    private record Existing(long id, BigDecimal price) {}

    public record Pending(long id, String url) {}

    private final JdbcClient jdbc;
    private final ObjectMapper mapper;

    public ListingRepository(JdbcClient jdbc, ObjectMapper mapper) {
        this.jdbc = jdbc;
        this.mapper = mapper;
    }

    @Transactional
    public Outcome upsert(Listing l, String category, OffsetDateTime now) {
        Optional<Existing> existing = jdbc.sql("SELECT id, price FROM listing WHERE external_id = :eid")
                .param("eid", l.externalId())
                .query((rs, i) -> new Existing(rs.getLong("id"), rs.getBigDecimal("price")))
                .optional();

        boolean looksGravel = GravelBikes.looksGravel(l.title(), l.params());
        if (existing.isEmpty()) {
            Long id = jdbc.sql("""
                            INSERT INTO listing (external_id, url, title, price, currency, city,
                                                 posted_relative, params, image_url, category, looks_gravel,
                                                 status, first_seen, last_seen)
                            VALUES (:eid, :url, :title, :price, :currency, :city,
                                    :posted, CAST(:params AS jsonb), :image, :category, :gravel,
                                    'active', :now, :now)
                            RETURNING id
                            """)
                    .param("eid", l.externalId())
                    .param("url", l.url())
                    .param("title", Contacts.remove(l.title()))
                    .param("price", l.price(), Types.NUMERIC)
                    .param("currency", l.currency(), Types.VARCHAR)
                    .param("city", l.city(), Types.VARCHAR)
                    .param("posted", l.postedRelative(), Types.VARCHAR)
                    .param("params", toJson(l))
                    .param("image", l.imageUrl(), Types.VARCHAR)
                    .param("category", category)
                    .param("gravel", looksGravel)
                    .param("now", now)
                    .query(Long.class)
                    .single();
            saveCategory(id, category, now);
            insertPrice(id, l, now);
            return Outcome.NEW;
        }

        Existing old = existing.get();
        jdbc.sql("""
                        UPDATE listing
                           SET url = :url, title = :title, price = :price, currency = :currency,
                               city = :city, posted_relative = :posted, params = CAST(:params AS jsonb),
                               image_url = :image, looks_gravel = :gravel, status = 'active', last_seen = :now
                         WHERE id = :id
                        """)
                .param("id", old.id())
                .param("url", l.url())
                .param("title", Contacts.remove(l.title()))
                .param("price", l.price(), Types.NUMERIC)
                .param("currency", l.currency(), Types.VARCHAR)
                .param("city", l.city(), Types.VARCHAR)
                .param("posted", l.postedRelative(), Types.VARCHAR)
                .param("params", toJson(l))
                .param("image", l.imageUrl(), Types.VARCHAR)
                .param("gravel", looksGravel)
                .param("now", now)
                .update();
        saveCategory(old.id(), category, now);

        if (samePrice(old.price(), l.price())) {
            return Outcome.UNCHANGED;
        }
        insertPrice(old.id(), l, now);
        return Outcome.PRICE_CHANGED;
    }

    /** Active listings of the category that were not seen anywhere since the given time. */
    public long countMissing(String category, OffsetDateTime since) {
        return jdbc.sql("""
                        SELECT count(*) FROM listing l
                          JOIN listing_category lc ON lc.listing_id = l.id AND lc.category = :category
                         WHERE l.status = 'active' AND l.last_seen < :since
                        """)
                .param("category", category)
                .param("since", since)
                .query(Long.class)
                .single();
    }

    /**
     * Active listings that the last complete full sweep of one of their categories did not see, and whose page was
     * not checked since recheckBefore. Listings of the priority categories and gravel bikes filed elsewhere come first.
     */
    public List<Pending> findMissing(List<String> categories, List<String> priority, OffsetDateTime recheckBefore,
                                     int limit) {
        if (categories.isEmpty()) {
            return List.of();
        }
        return jdbc.sql("""
                        WITH sweep AS (
                            SELECT category, max(started_at) AS started FROM crawl_run
                             WHERE mode = 'full' AND complete GROUP BY category
                        )
                        SELECT l.id, l.url FROM listing l
                         WHERE l.status = 'active'
                           AND (l.gone_checked_at IS NULL OR l.gone_checked_at < :recheckBefore)
                           AND EXISTS (SELECT 1 FROM listing_category lc JOIN sweep s ON s.category = lc.category
                                        WHERE lc.listing_id = l.id AND lc.category IN (:categories)
                                          AND l.last_seen < s.started)
                         ORDER BY (l.looks_gravel OR EXISTS (SELECT 1 FROM listing_category lc
                                           WHERE lc.listing_id = l.id AND lc.category IN (:priority))) DESC,
                                  l.gone_checked_at NULLS FIRST, l.last_seen, l.id
                         LIMIT :limit
                        """)
                .param("categories", categories)
                .param("priority", priority == null || priority.isEmpty() ? List.of("") : priority)
                .param("recheckBefore", recheckBefore)
                .param("limit", limit)
                .query((rs, i) -> new Pending(rs.getLong("id"), rs.getString("url")))
                .list();
    }

    public void markGoneChecked(long id, OffsetDateTime now) {
        jdbc.sql("UPDATE listing SET gone_checked_at = :now WHERE id = :id")
                .param("now", now)
                .param("id", id)
                .update();
    }

    /** Newest active listings of the given categories, and gravel bikes filed elsewhere, whose page has not been read yet. */
    public List<Pending> findPendingDetails(List<String> categories, int limit) {
        if (categories == null || categories.isEmpty()) {
            return List.of();
        }
        return jdbc.sql("""
                        SELECT id, url FROM listing l
                         WHERE status = 'active' AND details_fetched_at IS NULL AND details_attempts < 3
                           AND (l.looks_gravel OR EXISTS (SELECT 1 FROM listing_category lc
                                        WHERE lc.listing_id = l.id AND lc.category IN (:categories)))
                         ORDER BY first_seen DESC, id DESC
                         LIMIT :limit
                        """)
                .param("categories", categories)
                .param("limit", limit)
                .query((rs, i) -> new Pending(rs.getLong("id"), rs.getString("url")))
                .list();
    }

    public void saveDetails(long id, ListingDetails d, OffsetDateTime now) {
        String json;
        try {
            json = mapper.writeValueAsString(d.details());
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
        jdbc.sql("""
                        UPDATE listing
                           SET description = :description, details = CAST(:details AS jsonb),
                               details_fetched_at = :now
                         WHERE id = :id
                        """)
                .param("description", Contacts.remove(d.description()), Types.VARCHAR)
                .param("details", json)
                .param("now", now)
                .param("id", id)
                .update();
    }

    public void markDetailsFailed(long id) {
        jdbc.sql("UPDATE listing SET details_attempts = details_attempts + 1 WHERE id = :id")
                .param("id", id)
                .update();
    }

    public void markRemovedById(long id) {
        jdbc.sql("UPDATE listing SET status = 'removed' WHERE id = :id")
                .param("id", id)
                .update();
    }

    /** Adds the category to the listing's categories; the ones it already has are kept. */
    private void saveCategory(long listingId, String category, OffsetDateTime now) {
        jdbc.sql("""
                        INSERT INTO listing_category (listing_id, category, first_seen, last_seen)
                        VALUES (:id, :category, :now, :now)
                        ON CONFLICT (listing_id, category) DO UPDATE SET last_seen = EXCLUDED.last_seen
                        """)
                .param("id", listingId)
                .param("category", category)
                .param("now", now)
                .update();
    }

    private void insertPrice(long listingId, Listing l, OffsetDateTime now) {
        jdbc.sql("INSERT INTO price_history (listing_id, price, currency, seen_at) VALUES (:id, :price, :currency, :now)")
                .param("id", listingId)
                .param("price", l.price(), Types.NUMERIC)
                .param("currency", l.currency(), Types.VARCHAR)
                .param("now", now)
                .update();
    }

    private static boolean samePrice(BigDecimal a, BigDecimal b) {
        if (a == null || b == null) {
            return a == b;
        }
        return a.compareTo(b) == 0;
    }

    private String toJson(Listing l) {
        try {
            return mapper.writeValueAsString(l.params());
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }
}
