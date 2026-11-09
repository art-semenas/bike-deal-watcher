package dev.bikemonitor.skelbiu;

import dev.bikemonitor.listing.Listing;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Component;

@Component
public final class SkelbiuParser {

    private static final String BASE_URI = "https://www.skelbiu.lt";

    public List<Listing> parse(String html) {
        Document doc = Jsoup.parse(html, BASE_URI);
        List<Listing> result = new ArrayList<>();

        for (Element card : doc.select("a.standard-list-item[data-item-id]")) {
            Long id = parseId(card.attr("data-item-id"));
            Element titleEl = card.selectFirst(".collapsed-info .title");
            if (id == null || titleEl == null) {
                continue; // not a normal listing card
            }

            String raw = text(card.selectFirst(".collapsed-info .price"));
            BigDecimal price = parsePrice(raw);
            String currency = (price != null && raw.contains("€")) ? "EUR" : null;

            String secondLine = text(card.selectFirst(".collapsed-info .second-line"));
            String city = secondLine;
            String posted = null;
            int comma = secondLine.indexOf(',');
            if (comma >= 0) {
                city = secondLine.substring(0, comma).trim();
                posted = secondLine.substring(comma + 1).trim();
            }

            Element img = card.selectFirst(".img-block img");

            result.add(new Listing(
                    id,
                    card.absUrl("href"),
                    titleEl.text().trim(),
                    price,
                    currency,
                    city,
                    posted,
                    card.select(".item-params .param").eachText(),
                    img == null ? null : img.absUrl("src")));
        }
        return result;
    }

    private static Long parseId(String value) {
        try {
            return Long.parseLong(value.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static String text(Element el) {
        return el == null ? "" : el.text().replace('\u00A0', ' ').trim();
    }

    private static BigDecimal parsePrice(String raw) {
        String digits = raw.replaceAll("[^0-9,]", "").replace(',', '.');
        if (digits.isEmpty()) {
            return null;
        }
        try {
            return new BigDecimal(digits);
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
