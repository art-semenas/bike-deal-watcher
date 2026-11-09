package dev.bikemonitor.crawl;

import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/** Runs one full sweep at startup. Enable with --crawl.full-on-startup=true (handy for testing). */
@Component
@ConditionalOnProperty(name = "crawl.full-on-startup", havingValue = "true")
public class StartupSweep implements CommandLineRunner {

    private final CrawlService crawlService;

    public StartupSweep(CrawlService crawlService) {
        this.crawlService = crawlService;
    }

    @Override
    public void run(String... args) {
        crawlService.run(CrawlService.Mode.FULL);
    }
}
