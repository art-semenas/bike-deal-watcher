package dev.bikemonitor.crawl;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;

/** Troubles with reading the site. The crawler opens and resolves them, HealthService reports them. */
@Repository
public class SiteProblems {

    /**
     * BLOCKED: the site answered 403 or 429, subject LISTS or PAGES. NO_LISTINGS: a category page without ads, subject
     * is the category. STALE: no successful crawl for hours, whatever the reason.
     */
    public enum Kind { BLOCKED, NO_LISTINGS, STALE }

    public static final String LISTS = "lists";
    public static final String PAGES = "pages";

    public record Problem(long id, Kind kind, String subject, String detail, OffsetDateTime openedAt,
                          OffsetDateTime resolvedAt) {
    }

    private final JdbcClient jdbc;

    public SiteProblems(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Does nothing when the same problem is already open. */
    public void open(Kind kind, String subject, String detail, OffsetDateTime now) {
        jdbc.sql("""
                        INSERT INTO site_problem (kind, subject, detail, opened_at) VALUES (:kind, :subject, :detail, :now)
                        ON CONFLICT (kind, subject) WHERE resolved_at IS NULL DO NOTHING
                        """)
                .param("kind", kind.name())
                .param("subject", subject)
                .param("detail", detail)
                .param("now", now)
                .update();
    }

    public void resolve(Kind kind, String subject, OffsetDateTime now) {
        jdbc.sql("UPDATE site_problem SET resolved_at = :now WHERE kind = :kind AND subject = :subject AND resolved_at IS NULL")
                .param("now", now)
                .param("kind", kind.name())
                .param("subject", subject)
                .update();
    }

    public List<Problem> open() {
        return jdbc.sql("SELECT * FROM site_problem WHERE resolved_at IS NULL ORDER BY id").query(this::map).list();
    }

    /** Open problems nobody was told about. One that comes and goes is reported again only after the pause. */
    public List<Problem> toReport(OffsetDateTime now, Duration pause) {
        return jdbc.sql("""
                        SELECT * FROM site_problem p
                         WHERE resolved_at IS NULL AND reported_at IS NULL
                           AND NOT EXISTS (SELECT 1 FROM site_problem o WHERE o.kind = p.kind AND o.subject = p.subject
                                              AND o.reported_at > :since)
                         ORDER BY id
                        """)
                .param("since", now.minus(pause))
                .query(this::map)
                .list();
    }

    /** Problems that were reported and are over, but nobody was told that yet. */
    public List<Problem> recovered() {
        return jdbc.sql("""
                        SELECT * FROM site_problem
                         WHERE reported_at IS NOT NULL AND resolved_at IS NOT NULL AND recovery_reported_at IS NULL
                         ORDER BY id
                        """)
                .query(this::map)
                .list();
    }

    public void markReported(Problem p, OffsetDateTime now) {
        jdbc.sql("UPDATE site_problem SET reported_at = :now WHERE id = :id").param("now", now).param("id", p.id()).update();
    }

    public void markRecoveryReported(Problem p, OffsetDateTime now) {
        jdbc.sql("UPDATE site_problem SET recovery_reported_at = :now WHERE id = :id")
                .param("now", now).param("id", p.id()).update();
    }

    /** When the category with the oldest news was last read successfully. Empty when one was never read. */
    public Optional<OffsetDateTime> lastSuccess(List<String> categories) {
        List<OffsetDateTime> times = categories.isEmpty() ? List.of() : jdbc.sql("""
                        SELECT max(finished_at) AS t FROM crawl_run
                         WHERE status = 'ok' AND finished_at IS NOT NULL AND category IN (:categories)
                         GROUP BY category
                        """)
                .param("categories", categories)
                .query((rs, i) -> rs.getObject("t", OffsetDateTime.class))
                .list();
        return times.size() < categories.stream().distinct().count() ? Optional.empty()
                : times.stream().min(OffsetDateTime::compareTo);
    }

    private Problem map(ResultSet rs, int row) throws SQLException {
        return new Problem(rs.getLong("id"), Kind.valueOf(rs.getString("kind")), rs.getString("subject"),
                rs.getString("detail"), rs.getObject("opened_at", OffsetDateTime.class),
                rs.getObject("resolved_at", OffsetDateTime.class));
    }
}
