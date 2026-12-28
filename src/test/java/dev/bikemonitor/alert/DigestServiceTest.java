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
import org.mockito.ArgumentCaptor;

import java.io.IOException;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class DigestServiceTest {

    private static final String GRAVEL = "gravel-krosiniai-dviraciai";
    private static final String FITS = "Hidrauliniai diskiniai stabdžiai, 700c ratai, tinka 175-185 cm ūgiui. ";
    private static final String GREAT = FITS + "Shimano GRX RX600, karboninė šakė, svoris 9.9 kg, 2025 m., rida 500 km, yra dokumentai";
    private static final String POOR = FITS + "Shimano Claris, 2017 m., svoris 13 kg, rida 9000 km, plieninė šakė";
    /** 09:05 in Vilnius. */
    private static final OffsetDateTime MORNING = OffsetDateTime.parse("2026-12-24T07:05:00Z");

    private final AlertRepository repository = mock(AlertRepository.class);
    private final TelegramClient telegram = mock(TelegramClient.class);
    private DigestService service;

    @BeforeEach
    void setUp() {
        service = service(2);
        when(telegram.isConfigured()).thenReturn(true);
        when(repository.sweptSince(any(), any())).thenReturn(true);
    }

    private DigestService service(int size) {
        TelegramProperties tp = new TelegramProperties(true, "t", "c", List.of(GRAVEL), null, null, null,
                List.of(), List.of(), Duration.ofHours(24), 5, 10);
        CrawlProperties cp = new CrawlProperties(2, 10, 200, 8000, List.of(), List.of(GRAVEL), 50,
                Duration.ofHours(24), 20, Duration.ofDays(3));
        BuyerProperties buyer = new BuyerProperties(180, 3, new BigDecimal("300"), new BigDecimal("600"),
                new BigDecimal("800"), MechanicalDiscPolicy.REJECT, MechanicalDiscPolicy.ACCEPT, MechanicalDiscPolicy.REVIEW, List.of(GRAVEL));
        PreFilter preFilter = new PreFilter(buyer.toProfile());
        return new DigestService(repository, new AlertRules(tp, cp, preFilter), telegram, tp, new DigestProperties(size, "09:00"),
                cp, new MarketPrices(mock(EvalRepository.class), preFilter, buyer),
                new Scorer(new ScoreProperties(25, 20, 20, 15, 10, 5)));
    }

    private static AlertRepository.Candidate bike(long id, String title, String description) {
        return new AlertRepository.Candidate(id, "digest", "https://x/" + id, title, new BigDecimal("700"), null, "EUR",
                "Vilnius", List.of("Naudotas"), description, List.of(GRAVEL), true, Map.of(), null, null);
    }

    private String sent() throws Exception {
        ArgumentCaptor<String> text = ArgumentCaptor.forClass(String.class);
        verify(telegram).sendMessage(text.capture());
        return text.getValue();
    }

    @Test
    void sendsTheBestMatchesNewOnesFirst() throws Exception {
        var great = bike(1, "Cube Nuroad <b>", GREAT);
        var good = bike(2, "Scott gravel", GREAT.replace("RX600", "RX400"));
        var poor = bike(3, "Kona gravel", POOR);
        var unclear = bike(4, "Trek gravel", GREAT.replace("Hidrauliniai diskiniai stabdžiai, ", ""));
        var mechanical = bike(5, "Giant gravel", GREAT.replace("Hidrauliniai", "Mechaniniai"));
        when(repository.stillForSale(any(), any())).thenReturn(List.of(poor, great, unclear, mechanical, good));
        when(repository.listedInDigest()).thenReturn(Set.of(1L));

        service.run(MORNING);

        String text = sent();
        assertTrue(text.startsWith("📋 Лучшие велосипеды в продаже: 2 из 3 подходящих"), text);
        assertTrue(text.contains("1. 🆕 <a href=\"https://x/2\">Scott gravel</a>\n700 € · Vilnius · рама на рост 175–185 cm"), text);
        assertTrue(text.contains("2. <a href=\"https://x/1\">Cube Nuroad &lt;b&gt;</a>"), text);
        assertTrue(text.contains("⭐ отличный вариант (") && text.contains("🆕 впервые"), text);
        assertFalse(text.contains("Kona") || text.contains("Trek") || text.contains("Giant"), text);
        verify(repository).recordSent(eq(good), eq(AlertRules.Outcome.SEND), eq(MORNING));
        verify(repository).recordSent(eq(great), eq(AlertRules.Outcome.SEND), eq(MORNING));
        verify(repository, never()).recordSent(eq(poor), any(), any());
    }

    @Test
    void comesOnceADayAndNotBeforeTheTime() throws Exception {
        when(repository.stillForSale(any(), any())).thenReturn(List.of(bike(1, "Cube Nuroad", GREAT)));

        service.run(MORNING.minusMinutes(10)); // 08:55
        verify(telegram, never()).sendMessage(any());
        service.run(MORNING);
        service.run(MORNING.plusMinutes(2));
        verify(telegram, times(1)).sendMessage(any());
        service.run(MORNING.plusDays(1));
        verify(telegram, times(2)).sendMessage(any());
    }

    @Test
    void lateStartSendsTheMissedListAndARestartDoesNotRepeatIt() throws Exception {
        when(repository.stillForSale(any(), any())).thenReturn(List.of(bike(1, "Cube Nuroad", GREAT)));
        service.run(MORNING.plusHours(12));
        verify(telegram, times(1)).sendMessage(any());

        // midnight in Vilnius, not in UTC
        when(repository.digestSentSince(OffsetDateTime.parse("2026-12-24T00:00:00+02:00"))).thenReturn(true);
        service(2).run(MORNING.plusHours(12));
        verify(telegram, times(1)).sendMessage(any());
    }

    @Test
    void waitsForAFreshSweep() throws Exception {
        when(repository.stillForSale(any(), any())).thenReturn(List.of(bike(1, "Cube Nuroad", GREAT)));
        when(repository.sweptSince(any(), any())).thenReturn(false);
        service.run(MORNING);
        verify(telegram, never()).sendMessage(any());

        when(repository.sweptSince(List.of(GRAVEL), MORNING.plusMinutes(5).minusHours(24))).thenReturn(true);
        service.run(MORNING.plusMinutes(5));
        verify(telegram, times(1)).sendMessage(any());
    }

    @Test
    void failedSendIsRetried() throws Exception {
        when(repository.stillForSale(any(), any())).thenReturn(List.of(bike(1, "Cube Nuroad", GREAT)));
        doThrow(new IOException("down")).when(telegram).sendMessage(any());
        service.run(MORNING);
        verify(repository, never()).recordSent(any(), any(), any());
        doNothing().when(telegram).sendMessage(any());
        service.run(MORNING.plusMinutes(2));
        verify(repository, times(1)).recordSent(any(), any(), any());
    }

    @Test
    void nothingToOfferSendsNothingAndSizeZeroSwitchesOff() throws Exception {
        service.run(MORNING);
        service.run(MORNING.plusMinutes(2));
        verify(repository, times(1)).stillForSale(any(), any());
        service(0).run(MORNING);
        verify(telegram, never()).sendMessage(any());
        assertEquals(15, new DigestProperties(15, "09:00").size());
    }
}
