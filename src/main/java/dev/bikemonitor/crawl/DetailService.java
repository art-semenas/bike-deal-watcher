package dev.bikemonitor.crawl;

import dev.bikemonitor.listing.ListingDetails;
import dev.bikemonitor.listing.ListingRepository;
import dev.bikemonitor.skelbiu.BlockedException;
import dev.bikemonitor.skelbiu.PageGoneException;
import dev.bikemonitor.skelbiu.SkelbiuClient;
import dev.bikemonitor.skelbiu.SkelbiuDetailParser;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;

@Service
public class DetailService {

    private static final Logger log = LoggerFactory.getLogger(DetailService.class);

    private final SkelbiuClient client;
    private final SkelbiuDetailParser parser;
    private final ListingRepository repository;
    private final CrawlProperties props;
    private final CrawlLock lock;
    private final SiteProblems problems;

    public DetailService(SkelbiuClient client, SkelbiuDetailParser parser, ListingRepository repository,
                         CrawlProperties props, CrawlLock lock, SiteProblems problems) {
        this.client = client;
        this.parser = parser;
        this.repository = repository;
        this.props = props;
        this.lock = lock;
        this.problems = problems;
    }

    /** Reads one batch of listings that have no description yet. False: blocked or stopped, make no more requests now. */
    public boolean fetchPending() {
        if (!lock.tryLock()) {
            log.info("A crawl is running, details will be fetched next time");
            return true;
        }
        try {
            List<ListingRepository.Pending> pending =
                    repository.findPendingDetails(props.detailsCategories(), props.detailsBatch());
            if (pending.isEmpty()) {
                return true;
            }
            log.info("Fetching details for {} listings", pending.size());

            int ok = 0;
            int gone = 0;
            int failed = 0;
            for (int i = 0; i < pending.size(); i++) {
                ListingRepository.Pending p = pending.get(i);
                try {
                    ListingDetails details = parser.parse(client.fetchListing(p.url()));
                    repository.saveDetails(p.id(), details, OffsetDateTime.now(ZoneOffset.UTC));
                    ok++;
                } catch (PageGoneException e) {
                    repository.markRemovedById(p.id());
                    gone++;
                    log.info("Listing {} is gone ({}), marked as removed", p.url(), e.getMessage());
                } catch (BlockedException e) {
                    log.error("Blocked by the site ({}), stopping", e.getMessage());
                    problems.open(SiteProblems.Kind.BLOCKED, SiteProblems.PAGES, e.getMessage(), OffsetDateTime.now(ZoneOffset.UTC));
                    return false;
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return false;
                } catch (Exception e) {
                    repository.markDetailsFailed(p.id());
                    failed++;
                    log.warn("Could not read {}: {}", p.url(), e.toString());
                }
                if (i < pending.size() - 1) {
                    try {
                        Thread.sleep(props.pauseMs());
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        return false;
                    }
                }
            }
            if (ok + gone > 0) {
                problems.resolve(SiteProblems.Kind.BLOCKED, SiteProblems.PAGES, OffsetDateTime.now(ZoneOffset.UTC));
            }
            log.info("Details batch done: ok={}, gone={}, failed={}", ok, gone, failed);
            return true;
        } finally {
            lock.unlock();
        }
    }
}
