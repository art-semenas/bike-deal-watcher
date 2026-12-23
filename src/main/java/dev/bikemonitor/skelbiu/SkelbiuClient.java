package dev.bikemonitor.skelbiu;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import org.springframework.stereotype.Component;

/** Fetches category list pages and listing pages only: no search parameters, no /ajax/ (see robots.txt). */
@Component
public final class SkelbiuClient {

    private static final String USER_AGENT = "bike-monitor/0.1 (personal hobby project)";

    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();

    /** categoryUrl is e.g. https://www.skelbiu.lt/skelbimai/transportas/dviraciai/miesto-dviraciai/ */
    public String fetchPage(String categoryUrl, int page) throws IOException, InterruptedException {
        String base = categoryUrl.endsWith("/") ? categoryUrl : categoryUrl + "/";
        return get(page <= 1 ? base : base + page);
    }

    /** A removed listing usually still answers 200 with a notice on the page, see SkelbiuDetailParser. */
    public String fetchListing(String listingUrl) throws IOException, InterruptedException {
        return get(listingUrl);
    }

    private String get(String url) throws IOException, InterruptedException {
        HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofSeconds(20))
                .header("User-Agent", USER_AGENT)
                .header("Accept-Language", "lt,en;q=0.8")
                .GET()
                .build();
        HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
        int code = response.statusCode();
        if (code == 404 || code == 410) {
            throw new PageGoneException(code, url);
        }
        if (code == 403 || code == 429) {
            throw new BlockedException(code, url);
        }
        if (code != 200) {
            throw new IOException("HTTP " + code + " for " + url);
        }
        return response.body();
    }
}
