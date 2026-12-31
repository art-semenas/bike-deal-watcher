package dev.bikemonitor.crawl;

import tools.jackson.databind.ObjectMapper;
import dev.bikemonitor.SingleInstance;
import dev.bikemonitor.alert.AlertRepository;
import dev.bikemonitor.alert.AlertRules;
import dev.bikemonitor.alert.BikeMarkRepository;
import dev.bikemonitor.alert.BikeMarkRepository.Mark;
import dev.bikemonitor.alert.BikePageRepository;
import dev.bikemonitor.alert.DecisionRepository;
import dev.bikemonitor.alert.DecisionService;
import dev.bikemonitor.alert.HealthService;
import dev.bikemonitor.alert.RulesVersion;
import dev.bikemonitor.eval.attribute.ListingInput;
import dev.bikemonitor.eval.prefilter.BuyerProfile;
import dev.bikemonitor.eval.prefilter.BuyerProperties;
import dev.bikemonitor.eval.prefilter.EvalRepository;
import dev.bikemonitor.eval.prefilter.MechanicalDiscPolicy;
import dev.bikemonitor.eval.prefilter.PreFilter;
import dev.bikemonitor.eval.price.MarketPrices;
import dev.bikemonitor.eval.score.ScoreProperties;
import dev.bikemonitor.eval.score.Scorer;
import dev.bikemonitor.listing.Listing;
import dev.bikemonitor.listing.ListingDetails;
import dev.bikemonitor.listing.ListingRepository;
import dev.bikemonitor.skelbiu.BlockedException;
import dev.bikemonitor.skelbiu.PageGoneException;
import dev.bikemonitor.skelbiu.SkelbiuClient;
import dev.bikemonitor.skelbiu.SkelbiuDetailParser;
import dev.bikemonitor.skelbiu.SkelbiuParser;
import dev.bikemonitor.telegram.TelegramClient;
import dev.bikemonitor.telegram.TelegramProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.jdbc.test.autoconfigure.JdbcTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * SQL and crawl logic against a throwaway PostgreSQL with the real Liquibase changelog. The site is mocked.
 * Skipped when Docker is not running. Every test is rolled back.
 */
@JdbcTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Testcontainers(disabledWithoutDocker = true)
class CrawlDatabaseTest {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17");

    private static final String GRAVEL = "gravel-krosiniai-dviraciai";
    private static final String CITY = "miesto-dviraciai";
    private static final String BASE = "https://www.skelbiu.lt/skelbimai/transportas/dviraciai/";
    private static final String LISTING_PAGE = "<div class='item-title-container'><h1>x</h1></div>";

    @Autowired
    private JdbcClient jdbc;

    private final ObjectMapper mapper = new ObjectMapper();
    private final SkelbiuClient site = mock(SkelbiuClient.class);
    private final OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
    private ListingRepository listings;
    private CrawlRunRepository runs;

    @BeforeEach
    void setUp() {
        listings = new ListingRepository(jdbc, mapper);
        runs = new CrawlRunRepository(jdbc);
    }

    private static CrawlProperties props(String... categories) {
        return new CrawlProperties(1, 10, 200, 0, List.of(categories).stream().map(c -> BASE + c + "/").toList(),
                List.of(GRAVEL), 50, Duration.ofHours(24), 20, Duration.ofDays(3));
    }

    private void crawl(CrawlService.Mode mode, String... categories) {
        new CrawlService(site, new SkelbiuParser(), listings, runs, props(categories), new CrawlLock(), new SiteProblems(jdbc)).run(mode);
    }

    private void checkGone(String... categories) {
        new GoneCheckService(site, new SkelbiuDetailParser(), listings, props(categories), new CrawlLock(), new SiteProblems(jdbc)).checkMissing();
    }

    private static String url(long id) {
        return "https://www.skelbiu.lt/skelbimai/x-" + id + ".html";
    }

    private static String page(long... ids) {
        StringBuilder html = new StringBuilder("<html>");
        for (long id : ids) {
            html.append("<a class='standard-list-item' data-item-id='").append(id).append("' href='").append(url(id))
                    .append("'><div class='collapsed-info'><div class='title'>Bike ").append(id)
                    .append("</div><div class='price'>700 €</div><div class='second-line'>Vilnius, prieš 1 d.</div></div></a>");
        }
        return html.toString();
    }

    private void save(long id, String price, String category, OffsetDateTime when) {
        listings.upsert(new Listing(id, url(id), "Bike " + id, new BigDecimal(price), "EUR", "Vilnius", null,
                List.of(), null), category, when);
    }

    private String status(long externalId) {
        return jdbc.sql("SELECT status FROM listing WHERE external_id = :id").param("id", externalId)
                .query(String.class).single();
    }

    private List<String> modes() {
        return jdbc.sql("SELECT mode FROM crawl_run ORDER BY id").query(String.class).list();
    }

    // --- web page

    @Test
    void readsPhotoPricesAndTheLastGoodCrawlForTheWebPage() {
        BikePageRepository pages = new BikePageRepository(jdbc);
        assertEquals(null, pages.lastCrawl(List.of(GRAVEL)));
        listings.upsert(new Listing(1, url(1), "Bike 1", new BigDecimal("700"), "EUR", "Vilnius", null, List.of(),
                "https://skelbiu-img.dgn.lt/1/a.jpg"), GRAVEL, now.minusDays(2));
        save(2, "500", GRAVEL, now);
        listings.upsert(new Listing(1, url(1), "Bike 1", new BigDecimal("650"), "EUR", "Vilnius", null, List.of(),
                "https://skelbiu-img.dgn.lt/1/a.jpg"), GRAVEL, now);
        long id = jdbc.sql("SELECT id FROM listing WHERE external_id = 1").query(Long.class).single();
        jdbc.sql("""
                INSERT INTO crawl_run (started_at, finished_at, mode, category, status)
                VALUES (:old, :old, 'full', :cat, 'ok'), (:now, :now, 'full', :cat, 'failed'), (:now, :now, 'full', :other, 'ok')
                """).param("old", now.minusHours(3)).param("now", now).param("cat", GRAVEL).param("other", CITY).update();

        assertEquals(id, pages.idOfAd(jdbc.sql("SELECT external_id FROM listing WHERE id = :id").param("id", id).query(Long.class).single()).orElseThrow());
        assertTrue(pages.idOfAd(987654).isEmpty());
        BikePageRepository.Extra extra = pages.extras(List.of(id)).get(id);
        assertEquals("https://skelbiu-img.dgn.lt/1/a.jpg", extra.imageUrl());
        assertEquals(now.toEpochSecond(), extra.lastSeen().toEpochSecond());
        assertEquals(List.of("700.00", "650.00"), pages.prices(id).stream().map(p -> p.price().toPlainString()).toList());
        assertEquals(now.minusHours(3).toEpochSecond(), pages.lastCrawl(List.of(GRAVEL)).toEpochSecond());
        assertTrue(pages.extras(List.of()).isEmpty());
        assertFalse(extra.removed());
    }

    @Test
    void marksAndNotesAreKeptSeparatelyAndStayAfterTheAdIsGone() {
        save(1, "700", GRAVEL, now);
        long id = jdbc.sql("SELECT id FROM listing").query(Long.class).single();
        BikeMarkRepository marks = new BikeMarkRepository(jdbc);

        marks.setMark(id, Mark.CONTACTED, now);
        marks.setNote(id, "Atsakė: 2021 m.", now);
        jdbc.sql("UPDATE listing SET status = 'removed'").update();

        BikeMarkRepository.BikeMark saved = marks.all().get(id);
        assertEquals(Mark.CONTACTED, saved.mark());
        assertEquals("Atsakė: 2021 m.", saved.note());
        AlertRepository alerts = new AlertRepository(jdbc, mapper);
        assertTrue(alerts.active(List.of(GRAVEL)).isEmpty());
        assertEquals("Bike 1", alerts.byIds(marks.all().keySet()).get(0).title());
        assertTrue(alerts.byIds(List.of()).isEmpty());
        assertTrue(new BikePageRepository(jdbc).extras(List.of(id)).get(id).removed());

        assertEquals("Atsakė: 2021 m.", marks.setMark(id, null, now).orElseThrow().note());
        assertEquals(null, marks.setNote(id, null, now).orElseThrow().note());
        assertTrue(marks.setMark(id + 1, Mark.VIEWED, now).isEmpty());
    }

    // --- categories

    @Test
    void listingStaysInGravelAfterAnotherCategoryIsCrawled() {
        save(1, "700", GRAVEL, now);
        save(1, "700", CITY, now);

        assertEquals(1, listings.findPendingDetails(List.of(GRAVEL), 10).size());
        List<ListingInput> gravel = new EvalRepository(jdbc, mapper).activeListings(List.of(GRAVEL));
        assertEquals(GRAVEL, gravel.get(0).category());
        AlertRepository alerts = new AlertRepository(jdbc, mapper);
        List<AlertRepository.Candidate> candidates = alerts.newListings(List.of(GRAVEL), now.minusHours(1));
        assertEquals(1, candidates.size());
        assertTrue(candidates.get(0).categories().containsAll(List.of(GRAVEL, CITY)));
        assertEquals(1, alerts.newListings(List.of(CITY, GRAVEL), now.minusHours(1)).size());
        assertTrue(alerts.newListings(List.of("bmx"), now.minusHours(1)).isEmpty());
    }

    @Test
    void soldBikesAreKeptForPriceComparison() {
        save(1, "700", GRAVEL, now.minusDays(2));
        save(2, "800", GRAVEL, now);
        save(3, "900", CITY, now);
        jdbc.sql("UPDATE listing SET status = 'removed' WHERE external_id = 1").update();
        EvalRepository repository = new EvalRepository(jdbc, mapper);

        assertEquals(List.of("Bike 2", "Bike 1"),
                repository.pricedListings(List.of(GRAVEL)).stream().map(ListingInput::title).toList());
        assertEquals(List.of("Bike 2"),
                repository.activeListings(List.of(GRAVEL)).stream().map(ListingInput::title).toList());
    }

    @Test
    void priceDropIsFoundOnce() {
        save(1, "700", GRAVEL, now.minusDays(2));
        save(1, "600", GRAVEL, now);
        save(2, "700", GRAVEL, now.minusDays(2));
        save(2, "690", GRAVEL, now);
        AlertRepository alerts = new AlertRepository(jdbc, mapper);

        List<AlertRepository.Candidate> drops = alerts.priceDrops(List.of(GRAVEL), now.minusHours(1), 5);
        assertEquals(1, drops.size());
        assertEquals(0, new BigDecimal("700").compareTo(drops.get(0).oldPrice()));
        assertEquals(0, new BigDecimal("700").compareTo(drops.get(0).highestPrice()));
        assertEquals(2, Duration.between(drops.get(0).firstSeen(), now.plusSeconds(1)).toDays());
        alerts.recordSent(drops.get(0), AlertRules.Outcome.SEND, now);
        assertTrue(alerts.priceDrops(List.of(GRAVEL), now.minusHours(1), 5).isEmpty());
    }

    @Test
    void alertCandidateCarriesTheParameterTable() {
        save(1, "700", GRAVEL, now);
        AlertRepository alerts = new AlertRepository(jdbc, mapper);
        assertFalse(alerts.newListings(List.of(GRAVEL), now.minusHours(1)).get(0).detailsReady());

        long id = listings.findPendingDetails(List.of(GRAVEL), 1).get(0).id();
        listings.saveDetails(id, new ListingDetails("text", Map.of("Stabdžių tipas", "Hidrauliniai")), now);
        AlertRepository.Candidate c = alerts.newListings(List.of(GRAVEL), now.minusHours(1)).get(0);
        assertTrue(c.detailsReady());
        assertEquals("Hidrauliniai", c.details().get("Stabdžių tipas"));

        save(2, "700", GRAVEL, now.plusSeconds(1));
        long failed = listings.findPendingDetails(List.of(GRAVEL), 1).get(0).id();
        for (int i = 0; i < 3; i++) {
            listings.markDetailsFailed(failed);
        }
        assertTrue(alerts.newListings(List.of(GRAVEL), now.minusHours(1)).get(1).detailsReady());
    }

    // --- daily list

    @Test
    void dailyListOffersOnlyBikesConfirmedByTheLastSweep() throws Exception {
        save(2, "700", GRAVEL, now.minusDays(40)); // not in the list any more, page not opened yet
        save(3, "700", GRAVEL, now.minusDays(40)); // not in the list, but its page still works
        save(4, "700", CITY, now);
        AlertRepository alerts = new AlertRepository(jdbc, mapper);
        assertFalse(alerts.sweptSince(List.of(GRAVEL), now.minusHours(24)));
        assertTrue(alerts.stillForSale(List.of(GRAVEL), now.minusDays(3)).isEmpty(), "no sweep yet");

        when(site.fetchPage(any(), anyInt())).thenReturn(page(1));
        crawl(CrawlService.Mode.FULL, GRAVEL);
        jdbc.sql("UPDATE listing SET gone_checked_at = :now WHERE external_id = 3").param("now", now).update();

        assertTrue(alerts.sweptSince(List.of(GRAVEL), now.minusHours(24)));
        assertFalse(alerts.sweptSince(List.of(GRAVEL, CITY), now.minusHours(24)));
        List<AlertRepository.Candidate> bikes = alerts.stillForSale(List.of(GRAVEL), now.minusDays(3));
        assertEquals(List.of("Bike 1", "Bike 3"), bikes.stream().map(AlertRepository.Candidate::title).toList());

        assertFalse(alerts.digestSentSince(now.minusHours(1)));
        alerts.recordSent(bikes.get(0), AlertRules.Outcome.SEND, now);
        assertTrue(alerts.digestSentSince(now.minusHours(1)));
        assertFalse(alerts.digestSentSince(now.plusSeconds(1)));
        assertEquals(java.util.Set.of(bikes.get(0).id()), alerts.listedInDigest());
        assertTrue(alerts.newListings(List.of(GRAVEL), now.minusHours(1)).stream()
                .anyMatch(c -> c.title().equals("Bike 1")), "the daily list does not replace the alert");
    }

    // --- saved decisions

    private DecisionService decisions(String maxPrice) throws Exception {
        TelegramProperties tp = new TelegramProperties(true, "secret-token", "c", List.of(GRAVEL), null, null, null,
                List.of(), List.of(), Duration.ofHours(24), 5, 10);
        BuyerProperties buyer = new BuyerProperties(180, 3, new BigDecimal("300"), new BigDecimal("600"),
                new BigDecimal(maxPrice), MechanicalDiscPolicy.REJECT, MechanicalDiscPolicy.ACCEPT, MechanicalDiscPolicy.REVIEW, List.of(GRAVEL));
        ScoreProperties score = new ScoreProperties(25, 20, 20, 15, 10, 5);
        PreFilter preFilter = new PreFilter(buyer.toProfile());
        return new DecisionService(new AlertRepository(jdbc, mapper), new DecisionRepository(jdbc),
                new AlertRules(tp, props(GRAVEL), preFilter), new RulesVersion(buyer, score, tp), tp,
                new MarketPrices(new EvalRepository(jdbc, mapper), preFilter, buyer), new Scorer(score));
    }

    private List<String> history(String where) {
        return jdbc.sql("SELECT concat_ws(' ', title, old_outcome, outcome, reason) FROM decision_history WHERE "
                + where + " ORDER BY id").query(String.class).list();
    }

    @Test
    void decisionsAreSavedWhenTheyChange() throws Exception {
        save(1, "700", GRAVEL, now);
        save(2, "900", GRAVEL, now);
        save(3, "700", GRAVEL, now); // its page was not read yet
        save(4, "700", CITY, now);
        jdbc.sql("""
                UPDATE listing SET details_fetched_at = now(), params = '["Naudotas"]', description =
                  'Hidrauliniai diskiniai stabdžiai, 700c ratai, tinka 175-185 cm ūgiui, puikios būklės' WHERE external_id IN (1, 2, 4)
                """).update();

        DecisionService service = decisions("800");
        service.run(now);
        assertEquals(List.of("Bike 1 SEND", "Bike 2 DROP PRICE_ABOVE_MAX (900)"), history("latest"));

        service.run(now.plusMinutes(5)); // too early
        decisions("800").run(now.plusMinutes(6)); // restart, nothing changed
        assertEquals(2, history("true").size());
        assertEquals(1, jdbc.sql("SELECT count(*) FROM rules_version").query(Integer.class).single());
        assertFalse(jdbc.sql("SELECT settings FROM rules_version").query(String.class).single().contains("secret"));

        DecisionService richer = decisions("1000");
        richer.run(now.plusHours(1));
        assertEquals(List.of("Bike 2 DROP SEND"), history("by_rules"));
        assertEquals(1, jdbc.sql("SELECT max(id) - min(id) FROM rules_version").query(Integer.class).single());

        save(1, "1100", GRAVEL, now.plusHours(2)); // the bike changed, not the rules
        richer.run(now.plusHours(2));
        assertEquals(List.of("Bike 2 DROP SEND"), history("by_rules"));
        assertEquals(List.of("Bike 1 SEND DROP PRICE_ABOVE_MAX (1100)", "Bike 2 DROP SEND"),
                history("latest").stream().sorted().toList());
    }

    @Test
    void alertCanBeClaimedOnlyOnce() {
        save(1, "700", GRAVEL, now);
        AlertRepository alerts = new AlertRepository(jdbc, mapper);
        AlertRepository.Candidate bike = alerts.newListings(List.of(GRAVEL), now.minusHours(1)).get(0);
        assertTrue(alerts.claim(bike, AlertRules.Outcome.SEND, now));
        assertFalse(alerts.claim(bike, AlertRules.Outcome.SEND, now));
        assertEquals(List.of("Bike 1"), alerts.interrupted().stream().map(AlertRepository.Interrupted::title).toList());

        alerts.release(bike.id());
        assertEquals(1, alerts.newListings(List.of(GRAVEL), now.minusHours(1)).size());

        assertTrue(alerts.claim(bike, AlertRules.Outcome.SEND, now));
        alerts.delivered(bike.id());
        alerts.release(bike.id()); // a delivered alert stays
        assertEquals(0, alerts.interrupted().size());
        assertEquals(0, alerts.newListings(List.of(GRAVEL), now.minusHours(1)).size());
    }

    @Test
    void lastAnswerAndAnnouncedRulesAreRemembered() throws Exception {
        for (int i = 1; i <= 3; i++) {
            save(i, "700", GRAVEL, now);
        }
        AlertRepository alerts = new AlertRepository(jdbc, mapper);
        List<AlertRepository.Candidate> bikes = alerts.newListings(List.of(GRAVEL), now.minusHours(1));
        alerts.claim(bikes.get(0), AlertRules.Outcome.REVIEW, now);
        alerts.recordSent(bikes.get(0).withKind("rules"), AlertRules.Outcome.SEND, now);
        alerts.recordSent(bikes.get(0).withKind("price_drop"), AlertRules.Outcome.REVIEW, now);
        alerts.recordSent(bikes.get(1), AlertRules.Outcome.SEND, now);
        jdbc.sql("INSERT INTO notification (listing_id, kind, sent_at) VALUES (:id, 'new', now())")
                .param("id", bikes.get(2).id()).update(); // a row from before the answer was saved

        Map<Long, AlertRules.Outcome> told = alerts.lastTold(false);
        assertEquals(AlertRules.Outcome.REVIEW, told.get(bikes.get(0).id()));
        assertEquals(AlertRules.Outcome.SEND, told.get(bikes.get(1).id()));
        assertTrue(told.containsKey(bikes.get(2).id()) && told.get(bikes.get(2).id()) == null);
        Map<Long, AlertRules.Outcome> repeated = alerts.lastTold(true);
        assertEquals(AlertRules.Outcome.SEND, repeated.get(bikes.get(0).id()));
        assertTrue(repeated.containsKey(bikes.get(1).id()) && repeated.get(bikes.get(1).id()) == null);

        DecisionRepository rules = new DecisionRepository(jdbc);
        assertTrue(rules.lastAnnounced().isEmpty());
        List<Long> ids = new ArrayList<>();
        for (String hash : List.of("a", "b")) {
            ids.add(jdbc.sql("INSERT INTO rules_version (hash, settings, first_used) VALUES (:hash, '', now()) RETURNING id")
                    .param("hash", hash).query(Long.class).single());
        }
        rules.announced(ids.get(1), now);
        rules.announced(ids.get(0), now.plusHours(1)); // back to the older settings
        assertEquals(ids.get(0), rules.lastAnnounced().orElseThrow());
    }

    // --- gravel bikes in other categories

    @Test
    void gravelBikeInAnotherCategoryIsReadAndAnnounced() throws Exception {
        String html = page(1, 2).replace("Bike 1", "Stevens Gavere 56 cm");
        when(site.fetchPage(any(), anyInt())).thenReturn(html);
        when(site.fetchListing(any())).thenReturn(LISTING_PAGE);
        crawl(CrawlService.Mode.FULL, CITY);

        AlertRepository alerts = new AlertRepository(jdbc, mapper);
        TelegramProperties tp = new TelegramProperties(true, "t", "c", List.of(GRAVEL), null, null, null,
                List.of(), List.of(), Duration.ofHours(24), 5, 10);
        AlertRules rules = new AlertRules(tp, props(CITY), new PreFilter(BuyerProfile.defaults()));
        List<AlertRepository.Candidate> found = alerts.newListings(List.of(GRAVEL), now.minusHours(1));
        assertEquals(List.of("Stevens Gavere 56 cm"), found.stream().map(AlertRepository.Candidate::title).toList());
        assertEquals(AlertRules.Outcome.WAIT, rules.decide(found.get(0)).outcome());

        new DetailService(site, new SkelbiuDetailParser(), listings, props(CITY), new CrawlLock(), new SiteProblems(jdbc))
                .fetchPending();
        verify(site, times(1)).fetchListing(any());
        verify(site).fetchListing(url(1));
        assertEquals(AlertRules.Outcome.REVIEW,
                rules.decide(alerts.newListings(List.of(GRAVEL), now.minusHours(1)).get(0)).outcome());
        assertEquals(1, alerts.stillForSale(List.of(GRAVEL), now.minusDays(3)).size());
        assertEquals(1, alerts.active(List.of(GRAVEL)).size());

        // the seller changed the title
        when(site.fetchPage(any(), anyInt())).thenReturn(page(1, 2));
        crawl(CrawlService.Mode.FULL, CITY);
        assertEquals(0, alerts.active(List.of(GRAVEL)).size());
    }

    // --- contacts of sellers

    @Test
    void contactsAreNotStored() {
        listings.upsert(new Listing(1, url(1), "Cube Nuroad tel. 860000000", new BigDecimal("700"), "EUR", "Vilnius", null,
                List.of(), null), GRAVEL, now);
        long id = listings.findPendingDetails(List.of(GRAVEL), 10).get(0).id();
        listings.saveDetails(id, new ListingDetails("GRX 600, tel. +370 600 00000", Map.of()), now);

        assertEquals("Cube Nuroad tel. [kontaktas] | GRX 600, tel. [kontaktas]",
                jdbc.sql("SELECT title || ' | ' || description FROM listing").query(String.class).single());
        // the clean-up of older ads is registered under this name
        assertEquals(1, jdbc.sql("SELECT count(*) FROM databasechangelog WHERE id = '012-remove-contacts'")
                .query(Integer.class).single());
    }

    // --- one copy of the app

    @Test
    void secondCopyGetsItsTurnOnlyAfterTheFirstStops() throws Exception {
        try (SingleInstance first = copyOfTheApp(); SingleInstance second = copyOfTheApp()) {
            assertTrue(first.acquire());
            assertTrue(first.acquire());
            assertFalse(second.acquire());

            first.close();
            assertTrue(second.acquire());
            assertFalse(first.acquire());
        }
    }

    private static SingleInstance copyOfTheApp() {
        return new SingleInstance(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
    }

    // --- problem reports

    private final TelegramClient telegram = mock(TelegramClient.class);
    private final List<String> messages = new ArrayList<>();

    private HealthService health() throws Exception {
        when(telegram.isConfigured()).thenReturn(true);
        doAnswer(i -> messages.add(i.getArgument(0))).when(telegram).sendMessage(any());
        return new HealthService(new SiteProblems(jdbc), telegram, new TelegramProperties(true, "t", "c", List.of(GRAVEL),
                null, null, null, List.of(), List.of(), Duration.ofHours(24), 5, 10));
    }

    private OffsetDateTime soon() {
        return OffsetDateTime.now(ZoneOffset.UTC).plusSeconds(1);
    }

    @Test
    void blockIsReportedOnceAndSoIsTheRecovery() throws Exception {
        HealthService health = health();
        when(site.fetchPage(any(), anyInt())).thenThrow(new BlockedException(403, "https://x"));
        crawl(CrawlService.Mode.INCREMENTAL, GRAVEL, CITY);
        verify(site, times(1)).fetchPage(any(), anyInt());
        health.run(soon());
        crawl(CrawlService.Mode.INCREMENTAL, GRAVEL);
        health.run(soon());
        health().run(soon()); // the app was restarted
        assertEquals(1, messages.size());
        assertTrue(messages.get(0).startsWith("⚠️ Skelbiu.lt не пускает приложение (HTTP 403)\n"), messages.get(0));

        doReturn(page(1)).when(site).fetchPage(any(), anyInt());
        crawl(CrawlService.Mode.INCREMENTAL, GRAVEL);
        health.run(soon());
        health.run(soon());
        assertEquals(2, messages.size());
        assertTrue(messages.get(1).startsWith("✅ Сбор объявлений снова работает"), messages.get(1));

        // comes and goes: silent for a while, reported when it is still there later
        doThrow(new BlockedException(429, "https://x")).when(site).fetchPage(any(), anyInt());
        crawl(CrawlService.Mode.INCREMENTAL, GRAVEL);
        health.run(soon());
        assertEquals(2, messages.size());
        health.run(soon().plusHours(7));
        assertEquals(3, messages.size());
        assertTrue(messages.get(2).contains("HTTP 429"), messages.get(2));
    }

    @Test
    void pageWithoutListingsIsReportedPerCategory() throws Exception {
        HealthService health = health();
        when(site.fetchPage(contains(GRAVEL), anyInt())).thenReturn("<html>new layout</html>");
        when(site.fetchPage(contains(CITY), anyInt())).thenReturn(page(1));
        crawl(CrawlService.Mode.INCREMENTAL, GRAVEL, CITY);
        health.run(soon());
        assertEquals(1, messages.size());
        assertTrue(messages.get(0).contains("«" + GRAVEL + "» не найдено"), messages.get(0));

        when(site.fetchPage(contains(GRAVEL), anyInt())).thenReturn(page(2));
        crawl(CrawlService.Mode.INCREMENTAL, GRAVEL);
        health.run(soon());
        assertEquals(2, messages.size());
    }

    @Test
    void blockedListingPagesAreNotClearedByAWorkingList() throws Exception {
        HealthService health = health();
        when(site.fetchPage(any(), anyInt())).thenReturn(page(1));
        when(site.fetchListing(any())).thenThrow(new BlockedException(403, "x"));
        crawl(CrawlService.Mode.INCREMENTAL, GRAVEL);
        DetailService details = new DetailService(site, new SkelbiuDetailParser(), listings, props(GRAVEL), new CrawlLock(),
                new SiteProblems(jdbc));
        assertFalse(details.fetchPending());
        health.run(soon());
        crawl(CrawlService.Mode.INCREMENTAL, GRAVEL);
        health.run(soon());
        assertEquals(1, messages.size());
        assertTrue(messages.get(0).contains("страницы не открываются"), messages.get(0));

        doReturn(LISTING_PAGE).when(site).fetchListing(any());
        assertTrue(details.fetchPending());
        health.run(soon());
        assertEquals(2, messages.size());
    }

    @Test
    void noSuccessfulCrawlForHoursIsReported() throws Exception {
        HealthService health = health();
        when(site.fetchPage(any(), anyInt())).thenReturn(page(1));
        crawl(CrawlService.Mode.INCREMENTAL, GRAVEL);
        jdbc.sql("UPDATE crawl_run SET started_at = started_at - interval '3 days', finished_at = finished_at - interval '3 days'").update();

        OffsetDateTime start = now;
        for (int minute = 0; minute < 360; minute += 10) {
            health.run(start.plusMinutes(minute)); // the computer was off for days: not a problem yet
        }
        assertEquals(0, messages.size());
        health.run(start.plusHours(9)); // it was asleep
        assertEquals(0, messages.size());
        for (int minute = 0; minute <= 380; minute += 10) {
            health.run(start.plusHours(9).plusMinutes(minute));
        }
        assertEquals(1, messages.size());
        assertTrue(messages.get(0).contains("не обновляются уже больше 6 часов"), messages.get(0));

        jdbc.sql("UPDATE crawl_run SET finished_at = :t").param("t", start.plusHours(16)).update();
        health.run(start.plusHours(16).plusMinutes(1));
        assertEquals(2, messages.size());
    }

    @Test
    void failedReportIsSentAgain() throws Exception {
        HealthService health = health();
        when(site.fetchPage(any(), anyInt())).thenThrow(new BlockedException(403, "x"));
        crawl(CrawlService.Mode.INCREMENTAL, GRAVEL);
        doThrow(new java.io.IOException("down")).when(telegram).sendMessage(any());
        health.run(soon());
        doAnswer(i -> messages.add(i.getArgument(0))).when(telegram).sendMessage(any());
        health.run(soon());
        assertEquals(1, messages.size());
    }

    // --- catch-up sweep

    @Test
    void incrementalRunBecomesFullSweepOnlyWhenOverdue() throws Exception {
        when(site.fetchPage(any(), anyInt())).thenReturn(page(1, 2));

        crawl(CrawlService.Mode.INCREMENTAL, GRAVEL);
        crawl(CrawlService.Mode.INCREMENTAL, GRAVEL);
        assertEquals(List.of("full", "incremental"), modes());

        jdbc.sql("UPDATE crawl_run SET started_at = started_at - interval '25 hours'").update();
        crawl(CrawlService.Mode.INCREMENTAL, GRAVEL);
        assertEquals(List.of("full", "incremental", "full"), modes());
    }

    @Test
    void failedSweepIsRetriedAfterAnHourNotAtOnce() throws Exception {
        when(site.fetchPage(any(), anyInt())).thenReturn("<html>changed layout</html>");
        crawl(CrawlService.Mode.INCREMENTAL, GRAVEL);
        assertEquals("failed", jdbc.sql("SELECT status FROM crawl_run").query(String.class).single());

        assertFalse(runs.isFullSweepDue(GRAVEL, Duration.ofHours(24), now.plusMinutes(30)));
        assertTrue(runs.isFullSweepDue(GRAVEL, Duration.ofHours(24), now.plusMinutes(70)));
        assertTrue(runs.isFullSweepDue(CITY, Duration.ofHours(24), now));
    }

    // --- sold bikes

    @Test
    void onlyListingsTheSiteReportsAsGoneAreRemoved() throws Exception {
        for (long id = 1; id <= 5; id++) {
            save(id, "700", GRAVEL, now.minusDays(40));
        }
        when(site.fetchPage(any(), anyInt())).thenReturn(page(1));
        when(site.fetchListing(url(2))).thenThrow(new PageGoneException(410, url(2)));
        when(site.fetchListing(url(3))).thenReturn(LISTING_PAGE);
        when(site.fetchListing(url(4))).thenReturn("<html>something else</html>");
        when(site.fetchListing(url(5))).thenThrow(new PageGoneException(404, url(5)));

        crawl(CrawlService.Mode.FULL, GRAVEL);
        assertEquals("active", status(2), "the sweep alone removes nothing");
        checkGone(GRAVEL);

        assertEquals(List.of("active", "removed", "active", "active", "removed"),
                List.of(status(1), status(2), status(3), status(4), status(5)));
        verify(site, never()).fetchListing(url(1));

        checkGone(GRAVEL);
        verify(site, times(1)).fetchListing(url(3)); // not asked again before gone-recheck

        when(site.fetchPage(any(), anyInt())).thenReturn(page(1, 2));
        crawl(CrawlService.Mode.INCREMENTAL, GRAVEL);
        assertEquals("active", status(2), "a listing that is back in the list is active again");
    }

    @Test
    void listingWithRemovedNoticeIsRemoved() throws Exception {
        save(2, "700", GRAVEL, now.minusDays(40));
        save(3, "700", GRAVEL, now);
        String removedPage = "<div class='item-title-container item-card disabled'>"
                + "<div class='ad-status removed'>Skelbimas pašalintas.</div></div>";
        when(site.fetchPage(any(), anyInt())).thenReturn(page(1));
        when(site.fetchListing(url(1))).thenReturn(LISTING_PAGE);
        when(site.fetchListing(url(2))).thenReturn(removedPage);
        when(site.fetchListing(url(3))).thenReturn(removedPage);

        crawl(CrawlService.Mode.FULL, GRAVEL);
        checkGone(GRAVEL);
        assertEquals("removed", status(2));

        save(3, "700", GRAVEL, now); // in the list a moment ago, sold before its details were read
        new DetailService(site, new SkelbiuDetailParser(), listings, props(GRAVEL), new CrawlLock(), new SiteProblems(jdbc)).fetchPending();
        assertEquals(List.of("active", "removed"), List.of(status(1), status(3)));
    }

    @Test
    void truncatedSweepDoesNotLookForRemovedListings() throws Exception {
        save(9, "700", GRAVEL, now.minusDays(40));
        when(site.fetchPage(any(), anyInt())).thenReturn(page(1, 2))
                .thenThrow(new PageGoneException(410, "page 2"));

        crawl(CrawlService.Mode.FULL, GRAVEL);
        checkGone(GRAVEL);

        assertFalse(jdbc.sql("SELECT complete FROM crawl_run").query(Boolean.class).single());
        verify(site, never()).fetchListing(any());
    }

    @Test
    void goneCheckStartsWithGravelAndStopsWhenBlocked() throws Exception {
        save(1, "700", CITY, now.minusDays(60));
        save(2, "700", GRAVEL, now.minusDays(40));
        when(site.fetchPage(contains(GRAVEL), anyInt())).thenReturn(page(11));
        when(site.fetchPage(contains(CITY), anyInt())).thenReturn(page(12));
        when(site.fetchListing(any())).thenThrow(new BlockedException(403, "x"));

        crawl(CrawlService.Mode.FULL, CITY, GRAVEL);
        checkGone(CITY, GRAVEL);

        verify(site, times(1)).fetchListing(any());
        verify(site).fetchListing(url(2));
        assertEquals("active", status(2));
    }

    @Test
    void unreadablePagesStopTheBatch() throws Exception {
        for (long id = 1; id <= 6; id++) {
            save(id, "700", GRAVEL, now.minusDays(40));
        }
        when(site.fetchPage(any(), anyInt())).thenReturn(page(11));
        when(site.fetchListing(any())).thenReturn("<html>captcha</html>");

        crawl(CrawlService.Mode.FULL, GRAVEL);
        checkGone(GRAVEL);

        verify(site, times(3)).fetchListing(any());
    }
}
