package dev.bikemonitor.alert;

import dev.bikemonitor.crawl.CrawlProperties;
import dev.bikemonitor.eval.prefilter.BuyerProperties;
import dev.bikemonitor.eval.prefilter.EvalRepository;
import dev.bikemonitor.eval.prefilter.MechanicalDiscPolicy;
import dev.bikemonitor.eval.prefilter.PreFilter;
import dev.bikemonitor.eval.price.MarketPrices;
import dev.bikemonitor.eval.score.ScoreProperties;
import dev.bikemonitor.eval.score.Scorer;
import dev.bikemonitor.telegram.TelegramClient;
import dev.bikemonitor.telegram.TelegramProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class RulesUpdateServiceTest {

    private static final String GRAVEL = "gravel-krosiniai-dviraciai";
    private static final String FITS = "Hidrauliniai diskiniai stabdžiai, 700c ratai, tinka 175-185 cm ūgiui. ";
    private static final String GREAT = FITS + "Shimano GRX RX600, karboninė šakė, svoris 9.9 kg, 2025 m., rida 500 km, yra dokumentai";
    private static final String UNCLEAR = "700c ratai, tinka 175-185 cm ūgiui";
    private static final String MECHANICAL = FITS.replace("Hidrauliniai", "Mechaniniai");
    private static final OffsetDateTime NOW = OffsetDateTime.parse("2026-12-24T07:05:00Z");

    private final AlertRepository repository = mock(AlertRepository.class);
    private final DecisionRepository decisions = mock(DecisionRepository.class);
    private final TelegramClient telegram = mock(TelegramClient.class);
    private final List<String> messages = new ArrayList<>();
    private final Map<Long, AlertRules.Outcome> told = new HashMap<>();

    @BeforeEach
    void setUp() throws Exception {
        when(telegram.isConfigured()).thenReturn(true);
        doAnswer(i -> messages.add(i.getArgument(0))).when(telegram).sendMessage(any());
        when(repository.sweptSince(any(), any())).thenReturn(true);
        when(repository.lastTold(anyBoolean())).thenAnswer(i -> new HashMap<>(told));
        doAnswer(i -> told.put(i.getArgument(0, AlertRepository.Candidate.class).id(), i.getArgument(1)))
                .when(repository).recordSent(any(), any(), any());
        when(decisions.rulesId(any(), any())).thenReturn(7L);
        when(decisions.lastAnnounced()).thenReturn(Optional.empty());
    }

    private RulesUpdateService service(int maxPerRun) throws IOException {
        TelegramProperties tp = new TelegramProperties(true, "t", "c", List.of(GRAVEL), null, null, null,
                List.of(), List.of(), Duration.ofHours(24), 5, maxPerRun);
        CrawlProperties cp = new CrawlProperties(2, 10, 200, 8000, List.of(), List.of(GRAVEL), 50,
                Duration.ofHours(24), 20, Duration.ofDays(3));
        BuyerProperties buyer = new BuyerProperties(180, 3, new BigDecimal("300"), new BigDecimal("600"),
                new BigDecimal("800"), MechanicalDiscPolicy.REJECT, MechanicalDiscPolicy.ACCEPT, MechanicalDiscPolicy.REVIEW,
                List.of(GRAVEL));
        ScoreProperties score = new ScoreProperties(25, 20, 20, 15, 10, 5);
        PreFilter preFilter = new PreFilter(buyer.toProfile());
        return new RulesUpdateService(repository, decisions, new AlertRules(tp, cp, preFilter), new RulesVersion(buyer, score, tp),
                telegram, tp, buyer, cp, new MarketPrices(mock(EvalRepository.class), preFilter, buyer), new Scorer(score));
    }

    private static AlertRepository.Candidate bike(long id, String description, int daysAgo) {
        return new AlertRepository.Candidate(id, "digest", "https://x/" + id, "Bike <" + id + ">", new BigDecimal("700"), null,
                "EUR", "Vilnius", List.of("Naudotas"), description, List.of(GRAVEL), true, Map.of(), null, NOW.minusDays(daysAgo));
    }

    private void onSale(AlertRepository.Candidate... bikes) {
        when(repository.stillForSale(any(), any())).thenReturn(List.of(bikes));
    }

    @Test
    void firstTimeEveryBikeIsRepeated() throws Exception {
        onSale(bike(1, FITS, 9), bike(2, GREAT, 9), bike(3, UNCLEAR, 9), bike(4, MECHANICAL, 9), bike(5, MECHANICAL, 9),
                bike(6, GREAT, 0));
        told.put(1L, null); // from the time when the answer was not saved
        told.put(4L, null);
        RulesUpdateService service = service(10);
        service.run(NOW);

        assertEquals(5, messages.size(), messages.toString());
        String intro = messages.get(0);
        for (String part : List.of("Сообщения выше сделаны по старым правилам", "✅ Подходят: 2,", "❓ Нужно уточнить у продавца: 1,",
                "❌ Присылал раньше, но они не подходят: 1,", "Как читать сообщение")) {
            assertTrue(intro.contains(part), part + " | " + intro);
        }
        assertTrue(messages.get(1).startsWith("✅ Подходит · 🔄 проверено заново\n<a href=\"https://x/2\">Bike &lt;2&gt;</a>"),
                "the best bike comes first: " + messages.get(1));
        assertTrue(messages.get(2).contains("Bike &lt;1&gt;"), messages.get(2));
        assertTrue(messages.get(3).startsWith("❓") && messages.get(3).contains("Bike &lt;3&gt;</a>, 700 €, Vilnius\n• тип тормозов")
                && messages.get(3).contains("<code>Sveiki! Kokie stabdžiai"), messages.get(3));
        assertTrue(messages.get(4).startsWith("❌") && messages.get(4).contains("Bike &lt;4&gt;</a>, 700 €, Vilnius: механические тормоза"),
                messages.get(4));
        // 5 was never sent, 6 is new and gets an ordinary alert
        assertTrue(messages.stream().noneMatch(m -> m.contains("&lt;5&gt;") || m.contains("&lt;6&gt;")));
        assertEquals(AlertRules.Outcome.DROP, told.get(4L));
        verify(decisions).announced(7, NOW);

        service.run(NOW.plusMinutes(2));
        assertEquals(5, messages.size());
    }

    @Test
    void laterOnlyChangedAnswersAreSent() throws Exception {
        when(decisions.lastAnnounced()).thenReturn(Optional.of(6L));
        onSale(bike(1, GREAT, 9), bike(2, GREAT, 9), bike(3, UNCLEAR, 9), bike(4, MECHANICAL, 9));
        told.putAll(Map.of(1L, AlertRules.Outcome.SEND, 2L, AlertRules.Outcome.REVIEW, 3L, AlertRules.Outcome.REVIEW,
                4L, AlertRules.Outcome.DROP));
        service(10).run(NOW);

        assertEquals(2, messages.size(), messages.toString());
        assertTrue(messages.get(0).contains("Остальные сообщения верны") && messages.get(0).contains("✅ Подходят: 1,")
                && !messages.get(0).contains("❓") && !messages.get(0).contains("Как читать"), messages.get(0));
        assertTrue(messages.get(1).contains("Bike &lt;2&gt;"), messages.get(1));
    }

    @Test
    void nothingIsSentWhenNoAnswerChangedOrTheRulesAreTheSame() throws Exception {
        onSale(bike(1, GREAT, 9));
        told.put(1L, AlertRules.Outcome.SEND);
        when(decisions.lastAnnounced()).thenReturn(Optional.of(6L));
        service(10).run(NOW);
        verify(decisions).announced(7, NOW);

        told.put(1L, AlertRules.Outcome.REVIEW);
        when(decisions.lastAnnounced()).thenReturn(Optional.of(7L));
        service(10).run(NOW);
        assertEquals(0, messages.size());
    }

    @Test
    void longListGoesOnInTheNextRun() throws Exception {
        onSale(bike(1, GREAT, 9), bike(2, GREAT, 9), bike(3, UNCLEAR, 9));
        RulesUpdateService service = service(2);
        service.run(NOW);
        assertEquals(3, messages.size());
        verify(decisions, never()).announced(anyLong(), any());

        service.run(NOW.plusMinutes(2));
        assertEquals(4, messages.size(), "no second introduction");
        assertTrue(messages.get(3).startsWith("❓"), messages.get(3));
        verify(decisions, times(1)).announced(anyLong(), any());
    }

    @Test
    void failedMessageIsSentAgainAndSoldBikesAreNotOffered() throws Exception {
        onSale(bike(1, GREAT, 9));
        RulesUpdateService service = service(10);
        when(repository.sweptSince(any(), any())).thenReturn(false);
        service.run(NOW);
        assertEquals(0, messages.size());

        when(repository.sweptSince(any(), any())).thenReturn(true);
        doThrow(new IOException("down")).when(telegram).sendMessage(contains("Bike"));
        service.run(NOW);
        assertFalse(told.containsKey(1L));
        verify(decisions, never()).announced(anyLong(), any());

        doAnswer(i -> messages.add(i.getArgument(0))).when(telegram).sendMessage(any());
        service.run(NOW);
        assertEquals(AlertRules.Outcome.SEND, told.get(1L));
        verify(decisions).announced(7, NOW);
    }

    @Test
    void longListsAreSplitIntoMessagesTelegramTakes() throws Exception {
        List<AlertRepository.Candidate> many = new ArrayList<>();
        for (int i = 1; i <= 60; i++) {
            many.add(bike(i, i <= 30 ? UNCLEAR : MECHANICAL, 9));
            told.put((long) i, null);
        }
        onSale(many.toArray(AlertRepository.Candidate[]::new));
        service(20).run(NOW);
        assertTrue(messages.size() > 3 && messages.stream().allMatch(m -> m.length() <= 4096), "" + messages.size());
        for (int i = 1; i <= 60; i++) {
            String title = "&lt;" + i + "&gt;";
            assertEquals(1, messages.stream().filter(m -> m.contains(title)).count(), title);
        }
        assertEquals(60, told.values().stream().filter(o -> o != null).count());
    }
}
