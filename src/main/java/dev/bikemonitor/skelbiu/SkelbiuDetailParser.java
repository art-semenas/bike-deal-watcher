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

/**
 * Reads the parameter table and the description from a listing page.
 * It deliberately ignores the seller block (name, phone, registration date).
 */
@Component
public final class SkelbiuDetailParser {

    private static final String BASE_URI = "https://www.skelbiu.lt";

    public ListingDetails parse(String html) {
        Document doc = Jsoup.parse(html, BASE_URI);
        if (doc.selectFirst(".item-title-container") == null) {
            // a captcha, an error page or a changed layout: do not store an empty result
            throw new IllegalStateException("Not a listing page");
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
