package dev.bikemonitor.crawl;

import org.springframework.stereotype.Component;

import java.util.concurrent.locks.ReentrantLock;

/** One lock shared by list crawls and detail fetching, so requests to the site never overlap. */
@Component
public class CrawlLock extends ReentrantLock {
}
