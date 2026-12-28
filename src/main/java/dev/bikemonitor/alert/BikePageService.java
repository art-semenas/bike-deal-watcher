package dev.bikemonitor.alert;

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
 * The bikes on sale that fit or are unclear, for the web page. It uses the same rules, score and texts as Telegram,
 * so both always say the same. It changes nothing.
 */
@Service
public class BikePageService {

    /** Evaluating all ads takes a second or two, and they change only when the site is read. */
    static final Duration KEEP = Duration.ofMinutes(1);

    /**
     * outcome: SEND fits, REVIEW is unclear. maybeGone: the last full sweep did not see the ad, its page is not checked yet.
     * score is null when too little is known. size, brakes and equipment are null when the ad does not tell them.
     */
    public record Bike(long id, String url, String title, AlertRules.Outcome outcome, BigDecimal price,
                       BigDecimal highestPrice, String currency, String city, String imageUrl,
                       OffsetDateTime firstSeen, OffsetDateTime lastSeen, boolean maybeGone,
                       Integer score, String scoreText, double rank, Integer priceDifferencePercent, String priceText,
                       String size, String brakes, String equipment, boolean severalBikes, List<String> unclear) {
    }

    /** lastCrawl may be null. */
    public record Overview(OffsetDateTime lastCrawl, BigDecimal maxPrice, int riderHeightCm, List<Bike> bikes) {
    }

    /** text explains the answer, for an unclear one it says what is missing. */
    public record Check(String name, CheckStatus status, String text) {
    }

    /** question: one text in Lithuanian, null when there is nothing to ask. description may be null. */
    public record Card(Bike bike, String description, Map<String, String> details, List<Check> checks,
                       List<String> strengths, List<String> weaknesses, List<String> damage, List<String> toCheck,
                       String question, List<BikePageRepository.PricePoint> prices) {
    }

    private record Entry(AlertRepository.Candidate candidate, AlertRules.Decision decision, Score score, BuyerNotes notes, Bike bike) {
    }

    private record Snapshot(OffsetDateTime at, List<Entry> entries) {
    }

    private final AlertRepository listings;
    private final BikePageRepository pages;
    private final AlertRules rules;
    private final TelegramProperties props;
    private final CrawlProperties crawl;
    private final BuyerProperties buyer;
    private final MarketPrices marketPrices;
    private final Scorer scorer;
    private Snapshot snapshot;

    public BikePageService(AlertRepository listings, BikePageRepository pages, AlertRules rules, TelegramProperties props,
                           CrawlProperties crawl, BuyerProperties buyer, MarketPrices marketPrices, Scorer scorer) {
        this.listings = listings;
        this.pages = pages;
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
                entries(now).stream().map(Entry::bike).toList());
    }

    /** Empty when the bike is not on sale any more or no longer fits. */
    public Optional<Card> card(long id, OffsetDateTime now) {
        return entries(now).stream().filter(e -> e.bike().id() == id).findFirst().map(this::card);
    }

    private Card card(Entry e) {
        PreFilterResult result = e.decision().result();
        boolean scored = e.score() != null && e.score().reliable();
        return new Card(e.bike(), e.candidate().description(), e.candidate().details(),
                result.checks().stream().map(c -> check(c, result)).toList(),
                scored ? ScoreNote.good(e.score(), Integer.MAX_VALUE) : List.of(),
                scored ? ScoreNote.bad(e.score(), Integer.MAX_VALUE) : List.of(),
                ReviewNotes.damage(result), e.notes().toCheck().stream().map(ReviewNotes.Note::text).toList(),
                e.notes().question(), pages.prices(e.bike().id()));
    }

    private synchronized List<Entry> entries(OffsetDateTime now) {
        if (snapshot == null || now.isAfter(snapshot.at().plus(KEEP))) {
            snapshot = new Snapshot(now, evaluate(now));
        }
        return snapshot.entries();
    }

    private List<Entry> evaluate(OffsetDateTime now) {
        List<AlertRepository.Candidate> chosen = new ArrayList<>();
        List<AlertRules.Decision> decisions = new ArrayList<>();
        for (AlertRepository.Candidate c : listings.active(props.categories())) {
            AlertRules.Decision d = rules.decide(c);
            if (d.outcome() == AlertRules.Outcome.SEND || d.outcome() == AlertRules.Outcome.REVIEW) {
                chosen.add(c);
                decisions.add(d);
            }
        }
        if (chosen.isEmpty()) {
            return List.of();
        }
        Market market = marketPrices.load();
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
            // ads without a price are not in stillForSale, so nothing is said about them
            boolean maybeGone = c.price() != null && !seen.contains(c.id());
            entries.add(new Entry(c, d, score, notes, bike(c, d, price, score, notes, extras.get(c.id()), maybeGone)));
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
