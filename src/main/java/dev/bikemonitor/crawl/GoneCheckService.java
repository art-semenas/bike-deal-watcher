package dev.bikemonitor.crawl;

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

/**
 * Finds sold and deleted listings. A listing that a complete full sweep did not see is only a suspect: its own page
 * is opened, and it is marked removed only when the page says so (removed, expired, hidden, blocked) or is gone (404 or 410).
 */
@Service
public class GoneCheckService {

    private static final Logger log = LoggerFactory.getLogger(GoneCheckService.class);

    /** That many unreadable pages in a row look like a captcha or a layout change, so the batch stops. */
    private static final int MAX_UNCLEAR_IN_A_ROW = 3;

    private final SkelbiuClient client;
    private final SkelbiuDetailParser parser;
    private final ListingRepository repository;
    private final CrawlProperties props;
    private final CrawlLock lock;
    private final SiteProblems problems;

    public GoneCheckService(SkelbiuClient client, SkelbiuDetailParser parser, ListingRepository repository,
                            CrawlProperties props, CrawlLock lock, SiteProblems problems) {
        this.client = client;
        this.parser = parser;
        this.repository = repository;
        this.props = props;
        this.lock = lock;
        this.problems = problems;
    }

    /** Checks one batch of listings that the last complete sweep of their category did not see. */
    public void checkMissing() {
        if (!lock.tryLock()) {
            return; // a crawl is running, the next scheduled run continues
        }
        try {
            List<String> categories = props.categories().stream().map(CrawlService::categoryKey).toList();
            List<ListingRepository.Pending> suspects = repository.findMissing(categories, props.detailsCategories(),
                    OffsetDateTime.now(ZoneOffset.UTC).minus(props.goneRecheck()), props.goneBatch());
            if (suspects.isEmpty()) {
                return;
            }
            log.info("Checking {} listings that the last full sweep did not see", suspects.size());

            int gone = 0;
            int online = 0;
            int unclear = 0;
            int unclearInARow = 0;
            for (int i = 0; i < suspects.size(); i++) {
                ListingRepository.Pending p = suspects.get(i);
                if (i > 0) {
                    Thread.sleep(props.pauseMs());
                }
                try {
                    parser.parse(client.fetchListing(p.url()));
                    online++;
                    unclearInARow = 0;
                    if (online == 1) {
                        log.info("Not in the list but its page still opens, kept active: {}", p.url());
                    }
                } catch (PageGoneException e) {
                    repository.markRemovedById(p.id());
                    gone++;
                    unclearInARow = 0;
                    continue;
                } catch (BlockedException e) {
                    log.error("Blocked by the site ({}), stopping", e.getMessage());
                    problems.open(SiteProblems.Kind.BLOCKED, SiteProblems.PAGES, e.getMessage(), OffsetDateTime.now(ZoneOffset.UTC));
                    return;
                } catch (InterruptedException e) {
                    throw e;
                } catch (Exception e) {
                    unclear++;
                    unclearInARow++;
                    log.warn("Cannot tell whether {} still exists, kept active: {}", p.url(), e.toString());
                }
                repository.markGoneChecked(p.id(), OffsetDateTime.now(ZoneOffset.UTC));
                if (unclearInARow >= MAX_UNCLEAR_IN_A_ROW) {
                    log.warn("{} unreadable pages in a row, stopping this batch", unclearInARow);
                    break;
                }
            }
            if (online + gone > 0) {
                problems.resolve(SiteProblems.Kind.BLOCKED, SiteProblems.PAGES, OffsetDateTime.now(ZoneOffset.UTC));
            }
            log.info("Gone check done: removed={}, still online={}, unclear={}", gone, online, unclear);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } finally {
            lock.unlock();
        }
    }
}
