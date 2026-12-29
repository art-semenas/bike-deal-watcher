package dev.bikemonitor.alert;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Candidates come from the alert categories, plus gravel bikes filed elsewhere (listing.looks_gravel). */
@Repository
public class AlertRepository {

    /**
     * kind is "new", "price_drop", "digest" (the daily list), "rules" (repeated after a change of rules) or "active"
     * (not for sending); oldPrice is set only for price drops.
     * detailsReady: the listing page was read, or reading it failed for good, so there is nothing to wait for.
     */
    public record Candidate(
            long id,
            String kind,
            String url,
            String title,
            BigDecimal price,
            BigDecimal oldPrice,
            String currency,
            String city,
            List<String> params,
            String description,
            List<String> categories,
            boolean detailsReady,
            Map<String, String> details,
            BigDecimal highestPrice,
            OffsetDateTime firstSeen) {

        public Candidate withKind(String newKind) {
            return new Candidate(id, newKind, url, title, price, oldPrice, currency, city, params, description,
                    categories, detailsReady, details, highestPrice, firstSeen);
        }
    }

    private static final String NEW_SQL = """
            SELECT l.id, 'new' AS kind, l.url, l.title, l.price, CAST(NULL AS numeric) AS old_price,
                   l.currency, l.city, CAST(l.params AS text) AS params, l.description, CAST(l.details AS text) AS details, l.first_seen,
                   (SELECT max(ph.price) FROM price_history ph WHERE ph.listing_id = l.id) AS highest_price,
                   (SELECT string_agg(lc.category, ',') FROM listing_category lc WHERE lc.listing_id = l.id) AS categories,
                   (l.details_fetched_at IS NOT NULL OR l.details_attempts >= 3) AS details_ready
              FROM listing l
             WHERE l.status = 'active'
               AND (l.looks_gravel OR EXISTS (SELECT 1 FROM listing_category lc WHERE lc.listing_id = l.id AND lc.category IN (:cats)))
               AND l.first_seen > :cutoff
               AND NOT EXISTS (SELECT 1 FROM notification n WHERE n.listing_id = l.id AND n.kind = 'new')
             ORDER BY l.first_seen
            """;

    /** Seen by the last complete full sweep, or its own page was opened and still works. */
    private static final String FOR_SALE_SQL = """
            WITH sweep AS (
                SELECT category, max(started_at) AS started FROM crawl_run
                 WHERE mode = 'full' AND complete GROUP BY category
            )
            SELECT l.id, 'digest' AS kind, l.url, l.title, l.price, CAST(NULL AS numeric) AS old_price,
                   l.currency, l.city, CAST(l.params AS text) AS params, l.description, CAST(l.details AS text) AS details, l.first_seen,
                   (SELECT max(ph.price) FROM price_history ph WHERE ph.listing_id = l.id) AS highest_price,
                   (SELECT string_agg(lc.category, ',') FROM listing_category lc WHERE lc.listing_id = l.id) AS categories,
                   (l.details_fetched_at IS NOT NULL OR l.details_attempts >= 3) AS details_ready
              FROM listing l
             WHERE l.status = 'active' AND l.price IS NOT NULL
               AND EXISTS (SELECT 1 FROM listing_category lc JOIN sweep s ON s.category = lc.category
                            WHERE lc.listing_id = l.id AND (l.looks_gravel OR lc.category IN (:cats))
                              AND (l.last_seen >= s.started OR l.gone_checked_at > :checked))
             ORDER BY l.first_seen DESC, l.id DESC
            """;

    private static final String ANY_SQL = """
            SELECT l.id, 'active' AS kind, l.url, l.title, l.price, CAST(NULL AS numeric) AS old_price,
                   l.currency, l.city, CAST(l.params AS text) AS params, l.description, CAST(l.details AS text) AS details, l.first_seen,
                   (SELECT max(ph.price) FROM price_history ph WHERE ph.listing_id = l.id) AS highest_price,
                   (SELECT string_agg(lc.category, ',') FROM listing_category lc WHERE lc.listing_id = l.id) AS categories,
                   (l.details_fetched_at IS NOT NULL OR l.details_attempts >= 3) AS details_ready
              FROM listing l
            """;

    private static final String ACTIVE_SQL = ANY_SQL + """
             WHERE l.status = 'active'
               AND (l.looks_gravel OR EXISTS (SELECT 1 FROM listing_category lc WHERE lc.listing_id = l.id AND lc.category IN (:cats)))
             ORDER BY l.id
            """;

    private static final String DROP_SQL = """
            WITH ranked AS (
                SELECT listing_id, price, seen_at,
                       ROW_NUMBER() OVER (PARTITION BY listing_id ORDER BY seen_at DESC, id DESC) AS rn
                  FROM price_history
                 WHERE price IS NOT NULL
            )
            SELECT l.id, 'price_drop' AS kind, l.url, l.title, cur.price AS price, prev.price AS old_price,
                   l.currency, l.city, CAST(l.params AS text) AS params, l.description, CAST(l.details AS text) AS details, l.first_seen,
                   (SELECT max(ph.price) FROM price_history ph WHERE ph.listing_id = l.id) AS highest_price,
                   (SELECT string_agg(lc.category, ',') FROM listing_category lc WHERE lc.listing_id = l.id) AS categories,
                   (l.details_fetched_at IS NOT NULL OR l.details_attempts >= 3) AS details_ready
              FROM listing l
              JOIN ranked cur  ON cur.listing_id = l.id AND cur.rn = 1
              JOIN ranked prev ON prev.listing_id = l.id AND prev.rn = 2
             WHERE l.status = 'active'
               AND (l.looks_gravel OR EXISTS (SELECT 1 FROM listing_category lc WHERE lc.listing_id = l.id AND lc.category IN (:cats)))
               AND cur.seen_at > :cutoff
               AND cur.price < prev.price * (1 - CAST(:pct AS numeric) / 100)
               AND NOT EXISTS (SELECT 1 FROM notification n
                                WHERE n.listing_id = l.id AND n.kind = 'price_drop' AND n.price = cur.price)
             ORDER BY cur.seen_at
            """;

    private final JdbcClient jdbc;
    private final ObjectMapper mapper;

    public AlertRepository(JdbcClient jdbc, ObjectMapper mapper) {
        this.jdbc = jdbc;
        this.mapper = mapper;
    }

    public List<Candidate> newListings(List<String> categories, OffsetDateTime cutoff) {
        if (categories.isEmpty()) {
            return List.of();
        }
        return jdbc.sql(NEW_SQL)
                .param("cats", categories)
                .param("cutoff", cutoff)
                .query(this::map)
                .list();
    }

    public List<Candidate> priceDrops(List<String> categories, OffsetDateTime cutoff, int minPercent) {
        if (categories.isEmpty()) {
            return List.of();
        }
        return jdbc.sql(DROP_SQL)
                .param("cats", categories)
                .param("cutoff", cutoff)
                .param("pct", BigDecimal.valueOf(minPercent))
                .query(this::map)
                .list();
    }

    public List<Candidate> stillForSale(List<String> categories, OffsetDateTime pageCheckedSince) {
        if (categories.isEmpty()) {
            return List.of();
        }
        return jdbc.sql(FOR_SALE_SQL)
                .param("cats", categories)
                .param("checked", pageCheckedSince)
                .query(this::map)
                .list();
    }

    public List<Candidate> active(List<String> categories) {
        if (categories.isEmpty()) {
            return List.of();
        }
        return jdbc.sql(ACTIVE_SQL).param("cats", categories).query(this::map).list();
    }

    /** Also ads that are not on sale any more. */
    public List<Candidate> byIds(Collection<Long> ids) {
        return ids.isEmpty() ? List.of()
                : jdbc.sql(ANY_SQL + " WHERE l.id IN (:ids) ORDER BY l.id").param("ids", ids).query(this::map).list();
    }

    /** True when every category had a complete full sweep since then. */
    public boolean sweptSince(List<String> categories, OffsetDateTime since) {
        return !categories.isEmpty() && jdbc.sql("""
                        SELECT count(DISTINCT category) FROM crawl_run
                         WHERE mode = 'full' AND complete AND finished_at IS NOT NULL AND started_at > :since
                           AND category IN (:cats)
                        """)
                .param("since", since)
                .param("cats", categories)
                .query(Integer.class)
                .single() == categories.stream().distinct().count();
    }

    public boolean digestSentSince(OffsetDateTime since) {
        return jdbc.sql("SELECT EXISTS (SELECT 1 FROM notification WHERE kind = 'digest' AND sent_at >= :since)")
                .param("since", since)
                .query(Boolean.class)
                .single();
    }

    /** Ids of the listings that were in any daily list. */
    public Set<Long> listedInDigest() {
        return new HashSet<>(jdbc.sql("SELECT DISTINCT listing_id FROM notification WHERE kind = 'digest'")
                .query(Long.class).list());
    }

    /** Writes the alert down before it is sent. False: it was already sent or is being sent. */
    public boolean claim(Candidate c, AlertRules.Outcome outcome, OffsetDateTime now) {
        return jdbc.sql("""
                        INSERT INTO notification (listing_id, kind, price, outcome, sent_at, delivered)
                        VALUES (:id, :kind, :price, :outcome, :now, FALSE) ON CONFLICT DO NOTHING
                        """)
                .param("id", c.id())
                .param("outcome", outcome.name())
                .param("kind", c.kind())
                .param("price", c.price(), Types.NUMERIC)
                .param("now", now)
                .update() == 1;
    }

    public void delivered(long listingId) {
        jdbc.sql("UPDATE notification SET delivered = TRUE WHERE listing_id = :id AND NOT delivered")
                .param("id", listingId).update();
    }

    /** Telegram did not take the message: the next run may send it again. */
    public void release(long listingId) {
        jdbc.sql("DELETE FROM notification WHERE listing_id = :id AND NOT delivered").param("id", listingId).update();
    }

    /** price may be null. */
    public record Interrupted(long listingId, String title, String url, BigDecimal price) {
    }

    /** Alerts the app was sending when it stopped. Nobody knows whether Telegram got them. */
    public List<Interrupted> interrupted() {
        return jdbc.sql("""
                        SELECT l.id, l.title, l.url, l.price FROM listing l
                         WHERE EXISTS (SELECT 1 FROM notification n WHERE n.listing_id = l.id AND NOT n.delivered)
                         ORDER BY l.id
                        """)
                .query((rs, i) -> new Interrupted(rs.getLong("id"), rs.getString("title"), rs.getString("url"),
                        rs.getBigDecimal("price")))
                .list();
    }

    /**
     * What Telegram said last about every bike it ever mentioned; the value is null when that was not saved.
     * onlyRepeated: null also for bikes that were not repeated after a change of rules yet.
     */
    public Map<Long, AlertRules.Outcome> lastTold(boolean onlyRepeated) {
        Map<Long, AlertRules.Outcome> told = new HashMap<>();
        jdbc.sql("""
                        SELECT DISTINCT ON (listing_id) listing_id,
                               CASE WHEN kind = 'rules' OR NOT :onlyRepeated THEN outcome END AS outcome
                          FROM notification ORDER BY listing_id, (:onlyRepeated AND kind = 'rules') DESC, id DESC
                        """)
                .param("onlyRepeated", onlyRepeated)
                .query(rs -> {
                    String outcome = rs.getString("outcome");
                    told.put(rs.getLong("listing_id"), outcome == null ? null : AlertRules.Outcome.valueOf(outcome));
                });
        return told;
    }

    public void recordSent(Candidate c, AlertRules.Outcome outcome, OffsetDateTime now) {
        jdbc.sql("INSERT INTO notification (listing_id, kind, price, outcome, sent_at) VALUES (:id, :kind, :price, :outcome, :now)")
                .param("id", c.id())
                .param("outcome", outcome.name())
                .param("kind", c.kind())
                .param("price", c.price(), Types.NUMERIC)
                .param("now", now)
                .update();
    }

    private Candidate map(ResultSet rs, int rowNum) throws SQLException {
        return new Candidate(
                rs.getLong("id"),
                rs.getString("kind"),
                rs.getString("url"),
                rs.getString("title"),
                rs.getBigDecimal("price"),
                rs.getBigDecimal("old_price"),
                rs.getString("currency"),
                rs.getString("city"),
                parseParams(rs.getString("params")),
                rs.getString("description"),
                List.of(rs.getString("categories").split(",")),
                rs.getBoolean("details_ready"),
                parseDetails(rs.getString("details")),
                rs.getBigDecimal("highest_price"),
                rs.getObject("first_seen", OffsetDateTime.class));
    }

    private Map<String, String> parseDetails(String json) {
        if (json == null) {
            return Map.of();
        }
        try {
            return mapper.readValue(json, new TypeReference<Map<String, String>>() { });
        } catch (JsonProcessingException e) {
            return Map.of();
        }
    }

    private List<String> parseParams(String json) {
        if (json == null) {
            return List.of();
        }
        try {
            return mapper.readValue(json, new TypeReference<List<String>>() { });
        } catch (JsonProcessingException e) {
            return List.of();
        }
    }
}
