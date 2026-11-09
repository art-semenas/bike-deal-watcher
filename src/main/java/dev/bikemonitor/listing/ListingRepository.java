package dev.bikemonitor.listing;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.sql.Types;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;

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

        if (existing.isEmpty()) {
            Long id = jdbc.sql("""
                            INSERT INTO listing (external_id, url, title, price, currency, city,
                                                 posted_relative, params, image_url, category,
                                                 status, first_seen, last_seen)
                            VALUES (:eid, :url, :title, :price, :currency, :city,
                                    :posted, CAST(:params AS jsonb), :image, :category,
                                    'active', :now, :now)
                            RETURNING id
                            """)
                    .param("eid", l.externalId())
                    .param("url", l.url())
                    .param("title", l.title())
                    .param("price", l.price(), Types.NUMERIC)
                    .param("currency", l.currency(), Types.VARCHAR)
                    .param("city", l.city(), Types.VARCHAR)
                    .param("posted", l.postedRelative(), Types.VARCHAR)
                    .param("params", toJson(l))
                    .param("image", l.imageUrl(), Types.VARCHAR)
                    .param("category", category)
                    .param("now", now)
                    .query(Long.class)
                    .single();
            insertPrice(id, l, now);
            return Outcome.NEW;
        }

        Existing old = existing.get();
        jdbc.sql("""
                        UPDATE listing
                           SET url = :url, title = :title, price = :price, currency = :currency,
                               city = :city, posted_relative = :posted, params = CAST(:params AS jsonb),
                               image_url = :image, category = :category, status = 'active', last_seen = :now
                         WHERE id = :id
                        """)
                .param("id", old.id())
                .param("url", l.url())
                .param("title", l.title())
                .param("price", l.price(), Types.NUMERIC)
                .param("currency", l.currency(), Types.VARCHAR)
                .param("city", l.city(), Types.VARCHAR)
                .param("posted", l.postedRelative(), Types.VARCHAR)
                .param("params", toJson(l))
                .param("image", l.imageUrl(), Types.VARCHAR)
                .param("category", category)
                .param("now", now)
                .update();

        if (samePrice(old.price(), l.price())) {
            return Outcome.UNCHANGED;
        }
        insertPrice(old.id(), l, now);
        return Outcome.PRICE_CHANGED;
    }

    public long countActive(String category) {
        return jdbc.sql("SELECT count(*) FROM listing WHERE status = 'active' AND category = :category")
                .param("category", category)
                .query(Long.class)
                .single();
    }

    public long countStale(String category, OffsetDateTime cutoff) {
        return jdbc.sql("""
                        SELECT count(*) FROM listing
                         WHERE status = 'active' AND category = :category AND last_seen < :cutoff
                        """)
                .param("category", category)
                .param("cutoff", cutoff)
                .query(Long.class)
                .single();
    }

    public int markRemoved(String category, OffsetDateTime cutoff) {
        return jdbc.sql("""
                        UPDATE listing SET status = 'removed'
                         WHERE status = 'active' AND category = :category AND last_seen < :cutoff
                        """)
                .param("category", category)
                .param("cutoff", cutoff)
                .update();
    }

    /** Newest active listings of the given categories whose page has not been read yet. */
    public List<Pending> findPendingDetails(List<String> categories, int limit) {
        if (categories == null || categories.isEmpty()) {
            return List.of();
        }
        return jdbc.sql("""
                        SELECT id, url FROM listing
                         WHERE status = 'active' AND details_fetched_at IS NULL AND details_attempts < 3
                           AND category IN (:categories)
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
                .param("description", d.description(), Types.VARCHAR)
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
