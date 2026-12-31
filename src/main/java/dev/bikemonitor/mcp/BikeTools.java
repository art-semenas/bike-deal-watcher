package dev.bikemonitor.mcp;

import com.fasterxml.jackson.annotation.JsonInclude;
import dev.bikemonitor.alert.AlertRules.Outcome;
import dev.bikemonitor.alert.BikeMarkRepository.BikeMark;
import dev.bikemonitor.alert.BikeMarkRepository.Mark;
import dev.bikemonitor.alert.BikePageRepository;
import dev.bikemonitor.alert.BikePageService;
import dev.bikemonitor.alert.BikePageService.Bike;
import dev.bikemonitor.alert.BikePageService.Card;
import dev.bikemonitor.alert.BikePageService.PriceContext;
import dev.bikemonitor.eval.prefilter.BuyerProperties;
import dev.bikemonitor.eval.prefilter.MechanicalDiscPolicy;
import org.springframework.ai.mcp.annotation.McpTool;
import org.springframework.ai.mcp.annotation.McpToolParam;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * The bikes for an AI assistant (MCP). The tools only read, and what they return leaves this computer: never add the
 * owner's notes or anything else private here. Answers and texts are the same as on the web page and in Telegram.
 */
@Component
class BikeTools {

    static final int DEFAULT_LIMIT = 20;
    static final int MAX_LIMIT = 50;

    private static final Pattern NUMBER = Pattern.compile("\\d{1,18}");
    private static final Pattern SITE_LINK = Pattern.compile("skelbiu\\.lt/\\S*-(\\d{1,18})\\.html");
    private static final Pattern PAGE_LINK = Pattern.compile("#/bike/(\\d{1,18})");

    enum Answer { FITS, UNCLEAR, REJECTED }

    /** A value is left out when it is unknown, a flag when it is false. */
    @JsonInclude(JsonInclude.Include.NON_DEFAULT)
    record Summary(long id, String url, String title, Answer answer, BigDecimal priceEur, BigDecimal highestPriceEur,
                   String priceAgainstSimilar, Integer score, String scoreText, String size, String brakes, String equipment,
                   String city, LocalDate firstSeen, boolean sold, boolean maybeSold, boolean severalBikesInOneAd,
                   Mark ownersMark, List<String> unclear) {
    }

    record Found(int total, OffsetDateTime siteLastRead, List<Summary> bikes) {
    }

    record PricePoint(LocalDate since, BigDecimal priceEur) {
    }

    @JsonInclude(JsonInclude.Include.NON_EMPTY)
    record Details(Summary bike, Map<String, String> facts, List<BikePageService.Check> checks, List<String> strengths,
                   List<String> weaknesses, List<String> damage, List<String> toCheck, String questionForSeller,
                   List<PricePoint> priceHistory, Map<String, String> sellerForm, String sellerText) {
    }

    @JsonInclude(JsonInclude.Include.NON_DEFAULT)
    record SimilarBike(long id, String url, String title, BigDecimal priceEur, boolean sold, LocalDate firstSeen) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    record Prices(Summary bike, List<PricePoint> priceHistory, String comparedWith, BigDecimal medianPriceEur, int similarCount,
                  List<SimilarBike> newestSimilar) {
    }

    record Criteria(int riderHeightCm, BigDecimal minPriceEur, BigDecimal targetPriceEur, BigDecimal maxPriceEur,
                    MechanicalDiscPolicy mechanicalDiscBrakes, MechanicalDiscPolicy cableHydraulicDiscBrakes,
                    MechanicalDiscPolicy flatHandlebar, String always) {
    }

    private final BikePageService bikes;
    private final BikePageRepository pages;
    private final BuyerProperties buyer;

    BikeTools(BikePageService bikes, BikePageRepository pages, BuyerProperties buyer) {
        this.bikes = bikes;
        this.pages = pages;
        this.buyer = buyer;
    }

    @McpTool(name = "search_bikes", title = "Search bikes", annotations = @McpTool.McpAnnotations(readOnlyHint = true, destructiveHint = false,
            idempotentHint = true, openWorldHint = false), description = """
            Lists the bikes that fit the buyer or are unclear, the best first, and the bikes the owner marked, also sold ones. \
            Rejected bikes without a mark are not listed, but get_bike explains any of them. \
            Score 0-100 compares bikes that passed the rules.""")
    Found search(
            @McpToolParam(required = false, description = "Only bikes with this answer of the rules") Answer answer,
            @McpToolParam(required = false, description = "Only bikes the owner marked so") Mark mark,
            @McpToolParam(required = false, description = "Highest price in EUR") BigDecimal maxPrice,
            @McpToolParam(required = false, description = "Words of the title, equipment or city, for example: cube grx") String text,
            @McpToolParam(required = false, description = "How many bikes, 20 if left out, at most 50") Integer limit) {
        BikePageService.Overview all = bikes.overview(now());
        List<Summary> found = all.bikes().stream().map(b -> summary(b, all.marks().get(b.id())))
                .filter(b -> answer == null || b.answer() == answer)
                .filter(b -> mark == null || b.ownersMark() == mark)
                .filter(b -> maxPrice == null || (b.priceEur() != null && b.priceEur().compareTo(maxPrice) <= 0))
                .filter(b -> containsAll(b, text))
                .toList();
        return new Found(found.size(), all.lastCrawl(),
                found.stream().limit(limit == null ? DEFAULT_LIMIT : Math.clamp(limit, 1, MAX_LIMIT)).toList());
    }

    @McpTool(name = "get_bike", title = "One bike", annotations = @McpTool.McpAnnotations(readOnlyHint = true, destructiveHint = false,
            idempotentHint = true, openWorldHint = false), description = """
            Everything known about one bike: the answer of every rule, facts, strong and weak points, what to check, \
            a question for the seller, price history and the text of the ad. Works for rejected and sold bikes too.""")
    Details bike(@McpToolParam(description = "Link to the ad on skelbiu.lt, or the id from search_bikes") String bike) {
        return details(card(bike), true);
    }

    @McpTool(name = "compare_bikes", title = "Compare bikes", annotations = @McpTool.McpAnnotations(readOnlyHint = true, destructiveHint = false,
            idempotentHint = true, openWorldHint = false), description = """
            The same as get_bike for 2 to 4 bikes, without the texts of the ads. facts have the same names for every bike.""")
    List<Details> compare(@McpToolParam(description = "2 to 4 links to ads on skelbiu.lt or ids from search_bikes") List<String> bikes) {
        List<String> different = bikes.stream().distinct().toList();
        if (different.size() < 2 || different.size() > 4) {
            throw new IllegalArgumentException("Give 2 to 4 different bikes");
        }
        return different.stream().map(b -> details(card(b), false)).toList();
    }

    @McpTool(name = "price_context", title = "Prices of similar bikes", annotations = @McpTool.McpAnnotations(readOnlyHint = true, destructiveHint = false,
            idempotentHint = true, openWorldHint = false), description = """
            Is the price fair: how it changed, the median asking price of similar bikes and the newest of them, sold ones included. \
            Nobody knows the real sale prices. Without a median there were too few similar bikes.""")
    Prices prices(@McpToolParam(description = "Link to the ad on skelbiu.lt, or the id from search_bikes") String bike) {
        PriceContext p = id(bike).flatMap(id -> bikes.prices(id, now())).orElseThrow(() -> unknown(bike));
        String comparedWith = p.median() == null ? null : p.model() == null ? "bikes with components of the same level" : p.model();
        return new Prices(summary(p.bike(), null), history(p.prices()), comparedWith, p.median(), p.count(),
                p.similar().stream().map(s -> new SimilarBike(s.id(), s.url(), s.title(), s.price(), s.removed(),
                        s.firstSeen().toLocalDate())).toList());
    }

    @McpTool(name = "buyer_criteria", title = "What the buyer wants", annotations = @McpTool.McpAnnotations(readOnlyHint = true, destructiveHint = false,
            idempotentHint = true, openWorldHint = false), description = """
            The current limits of the buyer. REJECT: such a bike does not fit, REVIEW: it is unclear, ACCEPT: it is fine.""")
    Criteria criteria() {
        return new Criteria(buyer.riderHeightCm(), buyer.minPriceEur(), buyer.targetPriceEur(), buyer.maxPriceEur(),
                buyer.mechanicalDiscBrakes(), buyer.cableHydraulicDiscBrakes(), buyer.flatHandlebar(),
                "A used or new gravel bike with disc brakes and a frame for this height, judged by the size chart of its brand");
    }

    private Card card(String bike) {
        return id(bike).flatMap(id -> bikes.anyCard(id, now())).orElseThrow(() -> unknown(bike));
    }

    private static IllegalArgumentException unknown(String bike) {
        return new IllegalArgumentException("No bike " + bike + ". The app does not know this ad, or has not read its page: "
                + "it reads the pages of gravel bikes only, a few minutes after they appear");
    }

    /** The id in this app, a link to the page of this app, or a link or number of the site. The site's numbers are far larger. */
    private Optional<Long> id(String bike) {
        String text = bike.strip();
        Matcher page = PAGE_LINK.matcher(text);
        if (page.find()) {
            return Optional.of(Long.parseLong(page.group(1)));
        }
        Matcher site = SITE_LINK.matcher(text);
        if (site.find()) {
            return pages.idOfAd(Long.parseLong(site.group(1)));
        }
        if (!NUMBER.matcher(text).matches()) {
            throw new IllegalArgumentException("Give a link to an ad on skelbiu.lt or an id from search_bikes, not: " + bike);
        }
        long number = Long.parseLong(text);
        return pages.idOfAd(number).or(() -> Optional.of(number));
    }

    private static Details details(Card c, boolean withText) {
        Map<String, String> facts = new LinkedHashMap<>(c.facts());
        facts.values().removeIf(Objects::isNull);
        return new Details(summary(c.bike(), c.mark()), facts, c.checks(), c.strengths(), c.weaknesses(), c.damage(),
                c.toCheck(), c.question(), history(c.prices()), c.details(), withText ? c.description() : null);
    }

    private static Summary summary(Bike b, BikeMark mark) {
        return new Summary(b.id(), b.url(), b.title(), answer(b.outcome()), b.price(), b.highestPrice(), b.priceText(), b.score(),
                b.scoreText(), b.size(), b.brakes(), b.equipment(), b.city(), b.firstSeen().toLocalDate(), b.removed(),
                b.maybeGone(), b.severalBikes(), mark == null ? null : mark.mark(), b.unclear());
    }

    private static Answer answer(Outcome outcome) {
        return switch (outcome) {
            case SEND -> Answer.FITS;
            case REVIEW -> Answer.UNCLEAR;
            case DROP, WAIT -> Answer.REJECTED;
        };
    }

    private static List<PricePoint> history(List<BikePageRepository.PricePoint> prices) {
        return prices.stream().map(p -> new PricePoint(p.since().toLocalDate(), p.price())).toList();
    }

    private static boolean containsAll(Summary b, String words) {
        if (words == null) {
            return true;
        }
        String text = Stream.of(b.title(), b.equipment(), b.city()).filter(Objects::nonNull).collect(Collectors.joining(" "))
                .toLowerCase(Locale.ROOT);
        return Arrays.stream(words.strip().toLowerCase(Locale.ROOT).split("\\s+")).allMatch(text::contains);
    }

    private static OffsetDateTime now() {
        return OffsetDateTime.now(ZoneOffset.UTC);
    }
}
