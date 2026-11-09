package dev.bikemonitor.crawl;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.List;

@ConfigurationProperties(prefix = "crawl")
public record CrawlProperties(
        int incrementalMinPages,
        int incrementalMaxPages,
        int fullMaxPages,
        long pauseMs,
        List<String> categories,
        List<String> detailsCategories,
        int detailsBatch) {
}
