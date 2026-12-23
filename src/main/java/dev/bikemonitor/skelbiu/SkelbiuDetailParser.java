package dev.bikemonitor.skelbiu;

import dev.bikemonitor.listing.ListingDetails;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.nodes.Node;
import org.jsoup.nodes.TextNode;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Reads the parameter table and the description from a listing page.
 * It deliberately ignores the seller block (name, phone, registration date).
 */
@Component
public final class SkelbiuDetailParser {

    private static final String BASE_URI = "https://www.skelbiu.lt";

    /**
     * What the site shows at the top of a listing that is not for sale any more. The page itself stays online with
     * HTTP 200. removed: deleted by the seller, expired: not renewed, hidden: hidden by the seller.
     */
    private static final Set<String> UNAVAILABLE = Set.of("removed", "expired", "hidden");
    /** A listing blocked by the site has no listing page at all, only this sentence. */
    private static final Pattern BLOCKED_LISTING = Pattern.compile("Skelbimas Nr\\. ?\\d+ buvo blokuotas");

    /** Throws PageGoneException when the page says that the listing is not for sale any more. */
    public ListingDetails parse(String html) throws PageGoneException {
        Document doc = Jsoup.parse(html, BASE_URI);
        if (doc.selectFirst(".item-title-container") == null) {
            if (BLOCKED_LISTING.matcher(doc.text()).find()) {
                throw new PageGoneException("listing blocked by the site");
            }
            // a captcha, an error page or a changed layout: do not store an empty result
            throw new IllegalStateException("Not a listing page");
        }
        Element status = doc.selectFirst(".item-title-container.disabled > .ad-status");
        if (status != null) {
            if (status.classNames().stream().anyMatch(UNAVAILABLE::contains)) {
                throw new PageGoneException(status.text());
            }
            // a status not seen before: report it instead of guessing
            throw new IllegalStateException("Unknown listing status '" + status.className() + "': " + status.text());
        }

        Map<String, String> details = new LinkedHashMap<>();
        for (Element row : doc.select(".details-grid .details-row")) {
            Element label = row.selectFirst("label");
            Element value = row.selectFirst("span");
            if (label == null || value == null) {
                continue;
            }
            String key = label.text().trim();
            if (key.endsWith(":")) {
                key = key.substring(0, key.length() - 1).trim();
            }
            String val = value.text().replace('\u00A0', ' ').trim();
            if (!key.isEmpty() && !val.isEmpty()) {
                details.put(key, val);
            }
        }

        Element desc = doc.selectFirst(".item-description .description");
        return new ListingDetails(desc == null ? null : descriptionText(desc), details);
    }

    /** Text with line breaks kept: only <br> and block elements start a new line. */
    private static String descriptionText(Element root) {
        StringBuilder sb = new StringBuilder();
        appendText(root, sb);

        List<String> lines = new ArrayList<>();
        boolean lastBlank = true;
        for (String line : sb.toString().replace('\u00A0', ' ').split("\n")) {
            String t = line.strip();
            if (t.isEmpty()) {
                if (!lastBlank) {
                    lines.add("");
                }
                lastBlank = true;
            } else {
                lines.add(t);
                lastBlank = false;
            }
        }
        while (!lines.isEmpty() && lines.get(lines.size() - 1).isEmpty()) {
            lines.remove(lines.size() - 1);
        }
        String result = String.join("\n", lines);
        return result.isEmpty() ? null : result;
    }

    private static void appendText(Node node, StringBuilder sb) {
        if (node instanceof TextNode t) {
            sb.append(t.text());
        } else if (node instanceof Element e) {
            if (e.tagName().equals("br")) {
                sb.append('\n');
                return;
            }
            boolean block = e.isBlock();
            if (block) {
                sb.append('\n');
            }
            for (Node child : e.childNodes()) {
                appendText(child, sb);
            }
            if (block) {
                sb.append('\n');
            }
        }
    }
}
