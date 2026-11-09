package dev.bikemonitor.crawl;

import dev.bikemonitor.listing.Listing;
import dev.bikemonitor.listing.ListingRepository;
import dev.bikemonitor.skelbiu.BlockedException;
import dev.bikemonitor.skelbiu.PageGoneException;
import dev.bikemonitor.skelbiu.SkelbiuClient;
import dev.bikemonitor.skelbiu.SkelbiuParser;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

@Service
public class CrawlService {

    public enum Mode { INCREMENTAL, FULL }

    private static final Logger log = LoggerFactory.getLogger(CrawlService.class);

    /** If a sweep would remove more than this share of a category's active listings, assume something is wrong. */
    private static final double MAX_REMOVED_SHARE = 0.3;

    private final SkelbiuClient client;
    private final SkelbiuParser parser;
    private final ListingRepository repository;
    private final JdbcClient jdbc;
    private final CrawlProperties props;
    private final CrawlLock lock;

    public CrawlService(SkelbiuClient client, SkelbiuParser parser, ListingRepository repository,
                        JdbcClient jdbc, CrawlProperties props, CrawlLock lock) {
        this.client = client;
        this.parser = parser;
        this.repository = repository;
        this.jdbc = jdbc;
        this.props = props;
        this.lock = lock;
    }

    /** Crawls every configured category one after another. */
    public void run(Mode mode) {
        if (!lock.tryLock()) {
            log.warn("Another crawl is still running, skipping {}", mode);
            return;
        }
        try {
            List<String> categories = props.categories();
            for (int i = 0; i < categories.size(); i++) {
                String url = categories.get(i);
                try {
                    crawlCategory(mode, url);
                } catch (BlockedException e) {
                    log.error("Blocked by the site ({}), aborting the whole run", e.getMessage());
                    return;
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return;
                } catch (Exception e) {
                    log.error("{} crawl of {} failed", mode, url, e);
                }
                if (i < categories.size() - 1) {
                    try {
                        Thread.sleep(props.pauseMs());
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        return;
                    }
                }
            }
        } finally {
            lock.unlock();
        }
    }

    private void crawlCategory(Mode mode, String categoryUrl) throws Exception {
        String category = categoryKey(categoryUrl);
        OffsetDateTime started = OffsetDateTime.now(ZoneOffset.UTC);
        long runId = jdbc.sql("""
                        INSERT INTO crawl_run (started_at, mode, category, status)
                        VALUES (:t, :mode, :category, 'running') RETURNING id
                        """)
                .param("t", started)
                .param("mode", mode.name().toLowerCase())
                .param("category", category)
                .query(Long.class)
                .single();

        int maxPages = mode == Mode.FULL ? props.fullMaxPages() : props.incrementalMaxPages();
        Set<Long> seen = new HashSet<>();
        int pages = 0;
        int parsed = 0;
        int created = 0;
        int priceChanges = 0;
        int removed = 0;
        String status = "failed";

        try {
            boolean reachedEnd = false;
            int firstRawSize = 0;
            int lastRawSize = 0;
            for (int page = 1; page <= maxPages; page++) {
                List<Listing> listings;
                try {
                    listings = parser.parse(client.fetchPage(categoryUrl, page));
                } catch (PageGoneException e) {
                    if (page == 1) {
                        throw e;
                    }
                    // A partial last page means the list really ended. A full last page means
                    // the site cuts pagination off here and older listings are not reachable.
                    reachedEnd = lastRawSize < firstRawSize;
                    log.info("{} {} page {}: HTTP {}, {}", mode, category, page, e.getStatus(),
                            reachedEnd ? "end of list" : "the site stops pagination here, list is truncated");
                    break;
                }
                if (page == 1) {
                    firstRawSize = listings.size();
                }
                lastRawSize = listings.size();
                // skip ids already seen in this run (promoted cards, or a site that repeats the last page)
                List<Listing> fresh = listings.stream().filter(l -> seen.add(l.externalId())).toList();
                if (fresh.isEmpty()) {
                    log.info("{} {} page {}: nothing new to read, end of list", mode, category, page);
                    reachedEnd = true;
                    break;
                }
                pages++;

                OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
                int newOnPage = 0;
                for (Listing l : fresh) {
                    parsed++;
                    switch (repository.upsert(l, category, now)) {
                        case NEW -> {
                            created++;
                            newOnPage++;
                        }
                        case PRICE_CHANGED -> priceChanges++;
                        case UNCHANGED -> { }
                    }
                }
                log.info("{} {} page {}: {} listings, {} new", mode, category, page, fresh.size(), newOnPage);

                if (mode == Mode.INCREMENTAL && page >= props.incrementalMinPages() && newOnPage == 0) {
                    break;
                }
                if (page < maxPages) {
                    Thread.sleep(props.pauseMs());
                }
            }

            if (mode == Mode.FULL) {
                if (reachedEnd && pages > 0) {
                    removed = markRemoved(category, started);
                } else {
                    log.warn("{}: full sweep did not reach the real end of the list (truncated or stopped early), "
                            + "not marking removed listings", category);
                }
            }
            status = "ok";
        } finally {
            jdbc.sql("""
                            UPDATE crawl_run
                               SET finished_at = :t, pages = :pages, parsed = :parsed, new_count = :new,
                                   price_changes = :pc, removed_count = :removed, status = :status
                             WHERE id = :id
                            """)
                    .param("t", OffsetDateTime.now(ZoneOffset.UTC))
                    .param("pages", pages)
                    .param("parsed", parsed)
                    .param("new", created)
                    .param("pc", priceChanges)
                    .param("removed", removed)
                    .param("status", status)
                    .param("id", runId)
                    .update();
            log.info("Run {} ({} {}) {}: pages={}, parsed={}, new={}, priceChanges={}, removed={}",
                    runId, mode, category, status, pages, parsed, created, priceChanges, removed);
        }
    }

    private int markRemoved(String category, OffsetDateTime sweepStart) {
        long active = repository.countActive(category);
        long stale = repository.countStale(category, sweepStart);
        if (active > 0 && stale > active * MAX_REMOVED_SHARE) {
            log.warn("{}: {} of {} active listings were not seen in this sweep, skipping removal as suspicious",
                    category, stale, active);
            return 0;
        }
        return repository.markRemoved(category, sweepStart);
    }

    /** Last path segment of the category URL, e.g. "miesto-dviraciai". */
    static String categoryKey(String url) {
        String[] parts = URI.create(url).getPath().split("/");
        return parts[parts.length - 1];
    }
}
