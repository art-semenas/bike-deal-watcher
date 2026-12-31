package dev.bikemonitor.alert;

import dev.bikemonitor.alert.BikeMarkRepository.BikeMark;
import dev.bikemonitor.crawl.CrawlProperties;
import dev.bikemonitor.eval.attribute.ListingInput;
import dev.bikemonitor.eval.prefilter.BuyerProperties;
import dev.bikemonitor.eval.prefilter.CheckStatus;
import dev.bikemonitor.eval.prefilter.PreFilterResult;
import dev.bikemonitor.eval.price.Market;
import dev.bikemonitor.eval.price.MarketPrices;
import dev.bikemonitor.eval.price.PriceComparison;
import dev.bikemonitor.eval.score.Score;
import dev.bikemonitor.eval.score.Scorer;
import dev.bikemonitor.telegram.TelegramProperties;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * The bikes on sale that fit or are unclear, for the web page, and the bikes the owner marked, whatever became of them.
 * The MCP tools can also ask for any other bike.
 * It uses the same rules, score and texts as Telegram, so both always say the same. It changes nothing.
 */
@Service
public class BikePageService {

    /** Evaluating all ads takes a second or two, and they change only when the site is read. */
    static final Duration KEEP = Duration.ofMinutes(1);

    static final int MAX_SIMILAR = 20;

    /**
     * outcome: SEND fits, REVIEW is unclear, DROP does not fit. removed: the ad is gone. Only a marked bike can be DROP or
     * removed. maybeGone: the last full sweep did not see the ad, its page is not checked yet.
     * score is null when too little is known. size, brakes and equipment are null when the ad does not tell them.
     */
    public record Bike(long id, String url, String title, AlertRules.Outcome outcome, BigDecimal price,
                       BigDecimal highestPrice, String currency, String city, String imageUrl,
                       OffsetDateTime firstSeen, OffsetDateTime lastSeen, boolean maybeGone, boolean removed,
                       Integer score, String scoreText, double rank, Integer priceDifferencePercent, String priceText,
                       String size, String brakes, String equipment, boolean severalBikes, List<String> unclear) {
    }

    /** lastCrawl may be null. marks: by the id of the bike. */
    public record Overview(OffsetDateTime lastCrawl, BigDecimal maxPrice, int riderHeightCm, List<Bike> bikes,
                           Map<Long, BikeMark> marks) {
    }

    /** text explains the answer, for an unclear one it says what is missing. */
    public record Check(String name, CheckStatus status, String text) {
    }

    /**
     * question: one text in Lithuanian, null when there is nothing to ask. description and mark may be null.
     * details: the form of the ad. facts: what the rules read from the whole ad, for comparing; a value is null when unknown.
     */
    public record Card(Bike bike, String description, Map<String, String> details, Map<String, String> facts, List<Check> checks,
                       List<String> strengths, List<String> weaknesses, List<String> damage, List<String> toCheck,
                       String question, List<BikePageRepository.PricePoint> prices, BikeMark mark) {
    }

    /** median, model and similar are empty when there are too few similar bikes. count can be larger than the list. */
    public record PriceContext(Bike bike, List<BikePageRepository.PricePoint> prices, BigDecimal median, int count,
                               String model, List<SimilarBike> similar) {
    }

    public record SimilarBike(long id, String url, String title, BigDecimal price, boolean removed, OffsetDateTime firstSeen) {
    }

    private record Entry(AlertRepository.Candidate candidate, AlertRules.Decision decision, Score score, BuyerNotes notes, Bike bike) {
    }

    private record Snapshot(OffsetDateTime at, Market market, List<Entry> entries) {
    }

    private final AlertRepository listings;
    private final BikePageRepository pages;
    private final BikeMarkRepository marks;
    private final AlertRules rules;
    private final TelegramProperties props;
    private final CrawlProperties crawl;
    private final BuyerProperties buyer;
    private final MarketPrices marketPrices;
    private final Scorer scorer;
    private Snapshot snapshot;

    public BikePageService(AlertRepository listings, BikePageRepository pages, BikeMarkRepository marks, AlertRules rules,
                           TelegramProperties props, CrawlProperties crawl, BuyerProperties buyer, MarketPrices marketPrices, Scorer scorer) {
        this.listings = listings;
        this.pages = pages;
        this.marks = marks;
        this.rules = rules;
        this.props = props;
        this.crawl = crawl;
        this.buyer = buyer;
        this.marketPrices = marketPrices;
        this.scorer = scorer;
    }

    /** Matches first, then unclear bikes, the best ones first in both groups. */
    public Overview overview(OffsetDateTime now) {
        return new Overview(pages.lastCrawl(props.categories()), buyer.maxPriceEur(), buyer.riderHeightCm(),
                snapshot(now).entries().stream().map(Entry::bike).toList(), marks.all());
    }

    /** Empty when the bike is not on sale any more or no longer fits, unless the owner marked it. */
    public Optional<Card> card(long id, OffsetDateTime now) {
        return shown(id, snapshot(now)).map(this::card);
    }

    /** Also a bike that does not fit or is sold. Empty when there is no such bike or its page was not read yet. */
    public Optional<Card> anyCard(long id, OffsetDateTime now) {
        return any(id, snapshot(now), now).map(this::card);
    }

    /** What similar bikes cost, the newest ads first. Empty in the same cases as anyCard. */
    public Optional<PriceContext> prices(long id, OffsetDateTime now) {
        Snapshot s = snapshot(now);
        return any(id, s, now).map(e -> {
            Market.Similar found = s.market().similar(rules.toInput(e.candidate()), e.decision().result()).orElse(null);
            List<BikePageRepository.PricePoint> history = pages.prices(id);
            if (found == null) {
                return new PriceContext(e.bike(), history, null, 0, null, List.of());
            }
            List<Long> ids = found.ids().stream().limit(MAX_SIMILAR).toList();
            Map<Long, BikePageRepository.Extra> extras = pages.extras(ids);
            List<SimilarBike> similar = listings.byIds(ids).stream()
                    .map(c -> new SimilarBike(c.id(), c.url(), c.title(), c.price(),
                            extras.containsKey(c.id()) && extras.get(c.id()).removed(), c.firstSeen()))
                    .sorted(Comparator.comparing(SimilarBike::firstSeen).reversed()).toList();
            PriceComparison p = found.comparison();
            return new PriceContext(e.bike(), history, p.median(), p.count(), p.model(), similar);
        });
    }

    private static Optional<Entry> shown(long id, Snapshot s) {
        return s.entries().stream().filter(e -> e.bike().id() == id).findFirst();
    }

    private Optional<Entry> any(long id, Snapshot s, OffsetDateTime now) {
        return shown(id, s).or(() -> listings.byIds(List.of(id)).stream().findFirst().flatMap(c -> {
            AlertRules.Decision d = rules.decide(c);
            return d.outcome() == AlertRules.Outcome.WAIT ? Optional.empty()
                    : Optional.of(entries(List.of(c), List.of(d), s.market(), now).getFirst());
        }));
    }

    private Card card(Entry e) {
        PreFilterResult result = e.decision().result();
        boolean scored = e.score() != null && e.score().reliable();
        return new Card(e.bike(), e.candidate().description(), e.candidate().details(),
                result.severalBikes() ? Map.of() : BikeFacts.of(rules.toInput(e.candidate()), result.attributes()),
                result.checks().stream().map(c -> check(c, result)).toList(),
                scored ? ScoreNote.good(e.score(), Integer.MAX_VALUE) : List.of(),
                scored ? ScoreNote.bad(e.score(), Integer.MAX_VALUE) : List.of(),
                ReviewNotes.damage(result), e.notes().toCheck().stream().map(ReviewNotes.Note::text).toList(),
                e.notes().question(), pages.prices(e.bike().id()), marks.all().get(e.bike().id()));
    }

    private synchronized Snapshot snapshot(OffsetDateTime now) {
        if (snapshot == null || now.isAfter(snapshot.at().plus(KEEP))) {
            snapshot = evaluate(now);
        }
        return snapshot;
    }

    private Snapshot evaluate(OffsetDateTime now) {
        List<AlertRepository.Candidate> chosen = new ArrayList<>();
        List<AlertRules.Decision> decisions = new ArrayList<>();
        for (AlertRepository.Candidate c : listings.active(props.categories())) {
            AlertRules.Decision d = rules.decide(c);
            if (d.outcome() == AlertRules.Outcome.SEND || d.outcome() == AlertRules.Outcome.REVIEW) {
                chosen.add(c);
                decisions.add(d);
            }
        }
        // sold or rejected since: the owner's notes must not disappear together with the bike
        Set<Long> marked = marks.all().entrySet().stream().filter(m -> m.getValue().mark() != null || m.getValue().note() != null)
                .map(Map.Entry::getKey).collect(Collectors.toSet());
        chosen.forEach(c -> marked.remove(c.id()));
        for (AlertRepository.Candidate c : listings.byIds(marked)) {
            AlertRules.Decision d = rules.decide(c);
            if (d.outcome() != AlertRules.Outcome.WAIT) {
                chosen.add(c);
                decisions.add(d);
            }
        }
        Market market = marketPrices.load();
        return new Snapshot(now, market, entries(chosen, decisions, market, now));
    }

    private List<Entry> entries(List<AlertRepository.Candidate> chosen, List<AlertRules.Decision> decisions, Market market,
                                OffsetDateTime now) {
        Map<Long, BikePageRepository.Extra> extras = pages.extras(chosen.stream().map(AlertRepository.Candidate::id).toList());
        Set<Long> seen = listings.stillForSale(props.categories(), now.minus(crawl.goneRecheck())).stream()
                .map(AlertRepository.Candidate::id).collect(Collectors.toSet());
        List<Entry> entries = new ArrayList<>();
        for (int i = 0; i < chosen.size(); i++) {
            AlertRepository.Candidate c = chosen.get(i);
            AlertRules.Decision d = decisions.get(i);
            ListingInput input = rules.toInput(c);
            PriceComparison price = market.compare(input, d.result()).orElse(null);
            Score score = scorer.score(input, d.result(), price, now.getYear()).orElse(null);
            BuyerNotes notes = BuyerNotes.of(c, d, price, buyer.riderHeightCm(), now);
            BikePageRepository.Extra extra = extras.get(c.id());
            // ads without a price are not in stillForSale, so nothing is said about them
            boolean maybeGone = c.price() != null && !seen.contains(c.id()) && (extra == null || !extra.removed());
            entries.add(new Entry(c, d, score, notes, bike(c, d, price, score, notes, extra, maybeGone)));
        }
        entries.sort(Comparator.comparing((Entry e) -> e.bike().outcome())
                .thenComparing(Comparator.comparingDouble((Entry e) -> e.bike().rank()).reversed()));
        return List.copyOf(entries);
    }

    private static Bike bike(AlertRepository.Candidate c, AlertRules.Decision d, PriceComparison price, Score score,
                             BuyerNotes notes, BikePageRepository.Extra extra, boolean maybeGone) {
        PreFilterResult r = d.result();
        boolean several = r.severalBikes();
        boolean scored = score != null && score.reliable();
        return new Bike(c.id(), c.url(), c.title(), d.outcome(), c.price(), c.highestPrice(), c.currency(), c.city(),
                extra == null ? null : image(extra.imageUrl()), c.firstSeen(), extra == null ? null : extra.lastSeen(), maybeGone,
                extra != null && extra.removed(),
                scored ? score.points() : null, score == null ? null : ScoreNote.summary(score), scored ? score.rank() : -1,
                price == null ? null : price.differencePercent(), price == null ? null : PriceNote.text(price),
                several ? null : AlertMessage.plainSize(r.attributes()), several ? null : brakes(r),
                several ? null : EquipmentNote.text(r.attributes()), several,
                notes.unclear().stream().map(ReviewNotes.Note::text).toList());
    }

    /** The site shows a drawing when the seller added no photo. */
    private static String image(String url) {
        return url == null || !url.startsWith("https://") || url.contains("/no-photo") ? null : url;
    }

    private static String brakes(PreFilterResult r) {
        return r.checks().stream().filter(c -> c.name().equals("brakes")).findFirst().map(c -> switch (c.reasonCode()) {
            case "BRAKES_HYDRAULIC_DISC" -> "гидравлические дисковые";
            case PreFilterResult.BRAKES_FACTORY_HYDRAULIC -> "гидравлические дисковые (по модели)";
            case PreFilterResult.BRAKES_FACTORY_CABLE_HYDRAULIC -> "TRP HY/RD, гидравлика с тросом";
            case "BRAKES_MECHANICAL" -> "механические";
            case PreFilterResult.BRAKES_FACTORY_MECHANICAL -> "механические (по модели)";
            case "BRAKES_DISC_TYPE_UNKNOWN" -> "дисковые, тип неясен";
            case "BRAKES_REAR_UNKNOWN" -> "спереди гидравлика, сзади неясно";
            case "BRAKES_CONFLICT" -> "данные расходятся";
            default -> null;
        }).orElse(null);
    }

    private Check check(PreFilterResult.Check c, PreFilterResult r) {
        String name = switch (c.name()) {
            case "price" -> "Цена";
            case "type" -> "Тип";
            case "several" -> "Объявление";
            case "size" -> "Размер рамы";
            case "brakes" -> "Тормоза";
            case "wheels" -> "Колёса";
            case "handlebar" -> "Руль";
            case "maker" -> "Производитель";
            case "condition" -> "Состояние";
            default -> c.name();
        };
        if (c.status() == CheckStatus.FAIL) {
            return new Check(name, c.status(), switch (c.name()) {
                case "price" -> c.reasonCode().equals("PRICE_ABOVE_MAX")
                        ? "выше " + AlertMessage.money(buyer.maxPriceEur(), "EUR") : "подозрительно низкая";
                case "size" -> AlertMessage.plainSize(r.attributes());
                case "brakes" -> c.reasonCode().equals("BRAKES_RIM") ? "ободные" : brakes(r);
                case "handlebar" -> "прямой";
                default -> c.evidence();
            });
        }
        if (c.status() != CheckStatus.PASS) {
            return new Check(name, c.status(), ReviewNotes.note(c, r.attributes(), buyer.riderHeightCm()).text());
        }
        String text = switch (c.name()) {
            case "price" -> "не выше " + AlertMessage.money(buyer.maxPriceEur(), "EUR");
            case "type" -> "gravel";
            case "size" -> AlertMessage.plainSize(r.attributes());
            case "brakes" -> brakes(r);
            case "wheels" -> c.reasonCode().equals("WHEELS_650B") ? "650B" : "700C";
            case "condition" -> switch (r.attributes().condition.value()) {
                case NEW -> "новый";
                case LIKE_NEW -> "как новый";
                case USED -> "б/у";
            };
            default -> c.evidence();
        };
        return new Check(name, c.status(), text);
    }
}
