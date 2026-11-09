package dev.bikemonitor.crawl;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class CrawlScheduler {

    private static final Logger log = LoggerFactory.getLogger(CrawlScheduler.class);

    private final CrawlService crawlService;
    private final DetailService detailService;

    public CrawlScheduler(CrawlService crawlService, DetailService detailService) {
        this.crawlService = crawlService;
        this.detailService = detailService;
    }

    @Scheduled(initialDelay = 10_000, fixedDelayString = "${crawl.incremental-interval:PT30M}")
    public void incremental() {
        run(CrawlService.Mode.INCREMENTAL);
    }

    @Scheduled(cron = "${crawl.full-cron:0 0 4 * * *}", zone = "Europe/Vilnius")
    public void full() {
        run(CrawlService.Mode.FULL);
    }

    @Scheduled(initialDelay = 60_000, fixedDelayString = "${crawl.details-interval:PT10M}")
    public void details() {
        try {
            detailService.fetchPending();
        } catch (Exception e) {
            log.error("Fetching details failed", e);
        }
    }

    private void run(CrawlService.Mode mode) {
        try {
            crawlService.run(mode);
        } catch (Exception e) {
            // never let an exception stop the schedule; the next run retries
            log.error("{} crawl failed", mode, e);
        }
    }
}
