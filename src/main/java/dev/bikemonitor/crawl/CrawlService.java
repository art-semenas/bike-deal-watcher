package dev.bikemonitor.crawl;

import dev.bikemonitor.listing.Listing;
import dev.bikemonitor.listing.ListingRepository;
import dev.bikemonitor.skelbiu.BlockedException;
import dev.bikemonitor.skelbiu.PageGoneException;
import dev.bikemonitor.skelbiu.SkelbiuClient;
import dev.bikemonitor.skelbiu.SkelbiuParser;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;

@Service
public class CrawlService {

    public enum Mode { INCREMENTAL, FULL }

    private static final Logger log = LoggerFactory.getLogger(CrawlService.class);

    /** Longer than one batch of listing pages, so a crawl waits for the batch instead of being skipped. */
    private static final long LOCK_WAIT_MINUTES = 15;

    private final SkelbiuClient client;
    private final SkelbiuParser parser;
    private final ListingRepository repository;
    private final CrawlRunRepository runs;
    private final CrawlProperties props;
    private final CrawlLock lock;
    private final SiteProblems problems;

    public CrawlService(SkelbiuClient client, SkelbiuParser parser, ListingRepository repository,
                        CrawlRunRepository runs, CrawlProperties props, CrawlLock lock,
                        SiteProblems problems) {
        this.client = client;
        this.parser = parser;
        this.repository = repository;
        this.runs = runs;
        this.props = props;
        this.lock = lock;
        this.problems = problems;
    }

    /**
     * Crawls every configured category one after another. An incremental run becomes a full sweep for a category
     * whose last one is too old, so sweeps also happen when the app is not running at the scheduled hour.
     */
    public void run(Mode mode) {
        try {
            if (!lock.tryLock(LOCK_WAIT_MINUTES, TimeUnit.MINUTES)) {
                log.warn("Another crawl is still running, skipping {}", mode);
                return;
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return;
        }
        try {
            List<String> categories = props.categories();
            for (int i = 0; i < categories.size(); i++) {
                String url = categories.get(i);
                try {
                    boolean overdue = mode == Mode.INCREMENTAL && runs.isFullSweepDue(
                            categoryKey(url), props.fullMaxAge(), OffsetDateTime.now(ZoneOffset.UTC));
                    if (overdue) {
                        log.info("{}: no full sweep in the last {}, running one now", categoryKey(url), props.fullMaxAge());
                    }
                    crawlCategory(overdue ? Mode.FULL : mode, url);
                } catch (BlockedException e) {
                    log.error("Blocked by the site ({}), aborting the whole run", e.getMessage());
                    problems.open(SiteProblems.Kind.BLOCKED, SiteProblems.LISTS, e.getMessage(), OffsetDateTime.now(ZoneOffset.UTC));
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
        long runId = runs.start(mode, category, started);

        int maxPages = mode == Mode.FULL ? props.fullMaxPages() : props.incrementalMaxPages();
        Set<Long> seen = new HashSet<>();
        int pages = 0;
        int parsed = 0;
        int created = 0;
        int priceChanges = 0;
        boolean complete = false;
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
                    if (listings.isEmpty()) {
                        problems.open(SiteProblems.Kind.NO_LISTINGS, category, null, OffsetDateTime.now(ZoneOffset.UTC));
                        throw new IllegalStateException("No listings on the first page, the layout may have changed");
                    }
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
                complete = reachedEnd && pages > 0;
                if (complete) {
                    log.info("{}: {} active listings were not in the list, their pages will be checked",
                            category, repository.countMissing(category, started));
                } else {
                    log.warn("{}: full sweep did not reach the real end of the list (truncated or stopped early), "
                            + "not looking for removed listings", category);
                }
            }
            status = "ok";
            problems.resolve(SiteProblems.Kind.BLOCKED, SiteProblems.LISTS, OffsetDateTime.now(ZoneOffset.UTC));
            problems.resolve(SiteProblems.Kind.NO_LISTINGS, category, OffsetDateTime.now(ZoneOffset.UTC));
        } finally {
            runs.finish(runId, new CrawlRunRepository.Result(pages, parsed, created, priceChanges, complete, status),
                    OffsetDateTime.now(ZoneOffset.UTC));
            log.info("Run {} ({} {}) {}: pages={}, parsed={}, new={}, priceChanges={}, complete={}",
                    runId, mode, category, status, pages, parsed, created, priceChanges, complete);
        }
    }

    /** Last path segment of the category URL, e.g. "miesto-dviraciai". */
    static String categoryKey(String url) {
        String[] parts = URI.create(url).getPath().split("/");
        return parts[parts.length - 1];
    }
}
