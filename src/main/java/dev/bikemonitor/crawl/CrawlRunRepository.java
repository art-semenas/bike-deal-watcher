package dev.bikemonitor.crawl;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.time.Duration;
import java.time.OffsetDateTime;

/** The crawl_run journal: what was crawled, when, and whether a full sweep saw the whole list. */
@Repository
public class CrawlRunRepository {

    /** A failed or interrupted sweep is not repeated sooner than this, so that errors do not multiply requests. */
    private static final Duration SWEEP_RETRY = Duration.ofHours(1);

    record Result(int pages, int parsed, int created, int priceChanges, boolean complete, String status) {
    }

    private final JdbcClient jdbc;

    public CrawlRunRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    long start(CrawlService.Mode mode, String category, OffsetDateTime now) {
        return jdbc.sql("""
                        INSERT INTO crawl_run (started_at, mode, category, status)
                        VALUES (:t, :mode, :category, 'running') RETURNING id
                        """)
                .param("t", now)
                .param("mode", mode.name().toLowerCase())
                .param("category", category)
                .query(Long.class)
                .single();
    }

    void finish(long id, Result r, OffsetDateTime now) {
        jdbc.sql("""
                        UPDATE crawl_run
                           SET finished_at = :t, pages = :pages, parsed = :parsed, new_count = :new,
                               price_changes = :pc, complete = :complete, status = :status
                         WHERE id = :id
                        """)
                .param("t", now)
                .param("pages", r.pages())
                .param("parsed", r.parsed())
                .param("new", r.created())
                .param("pc", r.priceChanges())
                .param("complete", r.complete())
                .param("status", r.status())
                .param("id", id)
                .update();
    }

    /** True when the category had no successful full sweep within maxAge (and none was tried just now). */
    boolean isFullSweepDue(String category, Duration maxAge, OffsetDateTime now) {
        return jdbc.sql("""
                        SELECT NOT EXISTS (
                            SELECT 1 FROM crawl_run
                             WHERE mode = 'full' AND category = :category
                               AND ((status = 'ok' AND started_at > :fresh) OR started_at > :retry))
                        """)
                .param("category", category)
                .param("fresh", now.minus(maxAge))
                .param("retry", now.minus(SWEEP_RETRY))
                .query(Boolean.class)
                .single();
    }
}
