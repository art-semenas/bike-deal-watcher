package dev.bikemonitor.alert;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.sql.Types;
import java.time.OffsetDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Saved decisions. To read them, use the view decision_history. */
@Repository
public class DecisionRepository {

    /** reason, price, score and scoreKnown may be null. */
    public record Saved(long listingId, AlertRules.Outcome outcome, String reason, BigDecimal price, Integer score,
                        Integer scoreKnown) {
    }

    /** lastRulesId: the newest rules that gave this answer. */
    public record Latest(long id, Saved saved, long lastRulesId) {
    }

    private final JdbcClient jdbc;

    public DecisionRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public long rulesId(RulesVersion rules, OffsetDateTime now) {
        jdbc.sql("""
                        INSERT INTO rules_version (hash, settings, first_used) SELECT :hash, :settings, :now
                         WHERE NOT EXISTS (SELECT 1 FROM rules_version WHERE hash = :hash)
                        """)
                .param("hash", rules.hash())
                .param("settings", rules.settings())
                .param("now", now)
                .update();
        return jdbc.sql("SELECT id FROM rules_version WHERE hash = :hash").param("hash", rules.hash())
                .query(Long.class).single();
    }

    /** The rules Telegram was last brought in line with. */
    public Optional<Long> lastAnnounced() {
        return jdbc.sql("SELECT id FROM rules_version WHERE announced_at IS NOT NULL ORDER BY announced_at DESC LIMIT 1")
                .query(Long.class).optional();
    }

    public void announced(long rulesId, OffsetDateTime now) {
        jdbc.sql("UPDATE rules_version SET announced_at = :now WHERE id = :id").param("now", now).param("id", rulesId).update();
    }

    /** The newest decision of every listing, by listing id. */
    public Map<Long, Latest> latest() {
        Map<Long, Latest> latest = new HashMap<>();
        jdbc.sql("SELECT DISTINCT ON (listing_id) * FROM decision ORDER BY listing_id, id DESC")
                .query((rs, i) -> new Latest(rs.getLong("id"), new Saved(rs.getLong("listing_id"),
                        AlertRules.Outcome.valueOf(rs.getString("outcome")), rs.getString("reason"),
                        rs.getBigDecimal("price"), rs.getObject("score", Integer.class),
                        rs.getObject("score_known", Integer.class)), rs.getLong("last_rules_id")))
                .list().forEach(l -> latest.put(l.saved().listingId(), l));
        return latest;
    }

    public void add(Saved s, long rulesId, OffsetDateTime now) {
        jdbc.sql("""
                        INSERT INTO decision (listing_id, outcome, reason, price, score, score_known, rules_id, last_rules_id, decided_at)
                        VALUES (:listing, :outcome, :reason, :price, :score, :known, :rules, :rules, :now)
                        """)
                .param("listing", s.listingId())
                .param("outcome", s.outcome().name())
                .param("reason", s.reason(), Types.VARCHAR)
                .param("price", s.price(), Types.NUMERIC)
                .param("score", s.score(), Types.INTEGER)
                .param("known", s.scoreKnown(), Types.INTEGER)
                .param("rules", rulesId)
                .param("now", now)
                .update();
    }

    /** The current rules gave the same answers. */
    public void confirm(List<Long> decisionIds, long rulesId) {
        if (!decisionIds.isEmpty()) {
            jdbc.sql("UPDATE decision SET last_rules_id = :rules WHERE id IN (:ids)")
                    .param("rules", rulesId).param("ids", decisionIds).update();
        }
    }
}
