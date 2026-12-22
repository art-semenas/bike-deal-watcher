package dev.bikemonitor.crawl;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.time.Duration;
import java.util.List;

@ConfigurationProperties(prefix = "crawl")
public record CrawlProperties(
        int incrementalMinPages,
        int incrementalMaxPages,
        int fullMaxPages,
        long pauseMs,
        List<String> categories,
        List<String> detailsCategories,
        int detailsBatch,
        @DefaultValue("PT24H") Duration fullMaxAge,
        @DefaultValue("20") int goneBatch,
        @DefaultValue("P3D") Duration goneRecheck) {
}
