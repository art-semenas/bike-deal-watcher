package dev.bikemonitor.alert;

import dev.bikemonitor.crawl.CrawlProperties;
import dev.bikemonitor.eval.prefilter.BuyerProperties;
import dev.bikemonitor.eval.attribute.ListingInput;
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
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

import java.io.IOException;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(OutputCaptureExtension.class)
class AlertServiceTest {

    private static final String GRAVEL = "gravel-krosiniai-dviraciai";
    private static final String GOOD = "Hidrauliniai diskiniai stabdžiai, 700c ratai, tinka 175-185 cm ūgiui, puikios būklės. "
            + "Pirktas 2025 m., rida 900 km, yra dokumentai";

    private final AlertRepository repository = mock(AlertRepository.class);
    private final TelegramClient telegram = mock(TelegramClient.class);
    private final EvalRepository market = mock(EvalRepository.class);
    private AlertService service;

    @BeforeEach
    void setUp() {
        TelegramProperties tp = new TelegramProperties(true, "t", "c", List.of(GRAVEL), null, null, null,
                List.of(), List.of(), Duration.ofHours(24), 5, 10);
        CrawlProperties cp = new CrawlProperties(2, 10, 200, 8000, List.of(), List.of(GRAVEL), 50,
                Duration.ofHours(24), 20, Duration.ofDays(3));
        BuyerProperties buyer = new BuyerProperties(180, 3, new BigDecimal("300"), new BigDecimal("600"),
                new BigDecimal("800"), MechanicalDiscPolicy.REJECT, MechanicalDiscPolicy.ACCEPT, MechanicalDiscPolicy.REVIEW, List.of(GRAVEL));
        PreFilter preFilter = new PreFilter(buyer.toProfile());
        service = new AlertService(repository, new AlertRules(tp, cp, preFilter), telegram,
                tp, buyer, new MarketPrices(market, preFilter, buyer),
                new Scorer(new ScoreProperties(25, 20, 20, 15, 10, 5)));
        when(telegram.isConfigured()).thenReturn(true);
        when(repository.claim(any(), any(), any())).thenReturn(true);
    }

    private static AlertRepository.Candidate bike(long id, String kind, String description, boolean ready) {
        return new AlertRepository.Candidate(id, kind, "https://x/" + id, "Bike <" + id + ">", new BigDecimal("700"),
                "price_drop".equals(kind) ? new BigDecimal("1000") : null, "EUR", "Vilnius", List.of("Naudotas"), description,
                List.of(GRAVEL), ready, Map.of(), null, null);
    }

    @Test
    void sendsMatchesAndUnclearAndOnlyLogsTheRest(CapturedOutput output) throws Exception {
        var match = bike(1, "new", GOOD, true);
        var unclear = bike(2, "new", "700c ratai, L dydis, puikios būklės. Buvo įbrėžimų", true);
        var mechanical = bike(3, "new", GOOD.replace("Hidrauliniai", "Mechaniniai"), true);
        var waiting = bike(4, "new", null, false);
        var badDrop = bike(5, "price_drop", GOOD.replace("Hidrauliniai", "Mechaniniai"), true);
        when(repository.newListings(any(), any())).thenReturn(List.of(match, unclear, mechanical, waiting));
        when(repository.priceDrops(any(), any(), anyInt())).thenReturn(List.of(badDrop));

        service.run();

        ArgumentCaptor<String> sent = ArgumentCaptor.forClass(String.class);
        verify(telegram, times(2)).sendMessage(sent.capture());
        String good = sent.getAllValues().get(0);
        assertTrue(good.startsWith("✅ Подходит") && good.contains("Bike &lt;1&gt;"), good);
        assertFalse(good.contains("Неясно") || good.contains("Проверить") || good.contains("<code>"), good);
        String review = sent.getAllValues().get(1);
        assertTrue(review.startsWith("❓ Нужно уточнить"), review);
        assertTrue(review.contains("тип тормозов не указан"), review);
        assertTrue(review.contains("<code>Sveiki! ") && review.contains("Kokie stabdžiai"), review);
        assertTrue(review.contains("Ar dviratis tiktų 180 cm ūgio žmogui?"), review);

        verify(repository).claim(eq(match), any(), any());
        verify(repository).claim(eq(unclear), any(), any());
        verify(repository, never()).claim(eq(mechanical), any(), any());
        verify(repository, never()).claim(eq(waiting), any(), any());
        verify(repository, never()).claim(eq(badDrop), any(), any());

        service.run(); // the same drops are not logged again
        assertEquals(3, output.getAll().split("No alert \\(", -1).length);
        assertTrue(output.getAll().contains("No alert (new): BRAKES_MECHANICAL"));
    }

    @Test
    void missingWheelSizeIsMentionedOnlyWhenSomethingElseIsUnclear() throws Exception {
        var onlyWheels = bike(1, "new", GOOD.replace("700c ratai, ", ""), true);
        var alsoBrakes = bike(2, "new", "Tinka 175-185 cm ūgiui", true);
        when(repository.newListings(any(), any())).thenReturn(List.of(onlyWheels, alsoBrakes));

        service.run();

        ArgumentCaptor<String> sent = ArgumentCaptor.forClass(String.class);
        verify(telegram, times(2)).sendMessage(sent.capture());
        String match = sent.getAllValues().get(0);
        assertTrue(match.startsWith("✅ Подходит") && !match.contains("Неясно") && !match.contains("<code>"), match);
        String review = sent.getAllValues().get(1);
        assertTrue(review.startsWith("❓") && review.contains("размер колёс не указан")
                && review.contains("Koks ratų dydis?"), review);
    }

    @Test
    void adWithSeveralBikesAsksWhichOneFits() throws Exception {
        var c = new AlertRepository.Candidate(1, "new", "https://x/1", "Scott metrix XL + Canyon L", new BigDecimal("465"),
                null, "EUR", "Kaunas", List.of("Naudotas"), GOOD, List.of(GRAVEL), true, Map.of("Rėmo dydis", "XL"), null, null);
        when(repository.newListings(any(), any())).thenReturn(List.of(c));

        service.run();

        ArgumentCaptor<String> sent = ArgumentCaptor.forClass(String.class);
        verify(telegram).sendMessage(sent.capture());
        String text = sent.getValue();
        assertTrue(text.startsWith("❓") && text.contains("несколько велосипедов") && !text.contains("рама ") && !text.contains("⭐"), text);
        assertTrue(text.contains("Kuris dviratis tiktų 180 cm ūgio žmogui"), text);
    }

    @Test
    void oldChangedBikeStillMatchesButTellsWhatToCheck() throws Exception {
        String ad = """
                Hidrauliniai diskiniai stabdžiai, 700c, L (tinka apie 175–185 cm ūgiui)
                Priekinis pavarų perjungiklis: Shimano 105
                Galinis pavarų perjungiklis: Shimano Ultegra
                Vairas siuo metu 46cm plocio, Gianto, bet pridesiu originalu Syncrosso 42cm""";
        var c = new AlertRepository.Candidate(1, "price_drop", "https://x/1", "Scott speedster gravel 10",
                new BigDecimal("500"), new BigDecimal("650"), "EUR", "Vilnius", List.of("Naudotas"), ad, List.of(GRAVEL),
                true, Map.of("Pavarų skaičius", "22"), new BigDecimal("650"), OffsetDateTime.now().minusDays(32));
        when(repository.priceDrops(any(), any(), anyInt())).thenReturn(List.of(c));

        service.run();

        ArgumentCaptor<String> sent = ArgumentCaptor.forClass(String.class);
        verify(telegram).sendMessage(sent.capture());
        String text = sent.getValue();
        assertTrue(text.startsWith("✅ Подходит") && !text.contains("Неясно"), text);
        for (String part : List.of("Проверить:", "не указаны: год, пробег, документы", "не новее 2022 года",
                "pridesiu originalu", "цена упала на 23% (было 650)", "продаётся давно",
                "<code>Sveiki! Kelintų metų dviratis ir kiek maždaug nuvažiuota? Ar turite pirkimo dokumentus?",
                "Kada keista grandinė ir kasetė?", "ar dviratis buvo kritęs?")) {
            assertTrue(text.contains(part), part + " | " + text);
        }
    }

    @Test
    void saysWhenTheBrakesAreOnlyKnownFromTheModel() throws Exception {
        var trek = new AlertRepository.Candidate(1, "new", "https://x/1", "Trek Checkpoint Alr 4",
                new BigDecimal("750"), null, "EUR", "Vilnius", List.of("Naudotas"),
                GOOD.replace("Hidrauliniai diskiniai", "Diskiniai"), List.of(GRAVEL), true, Map.of(), null, null);
        var triban = new AlertRepository.Candidate(2, "new", "https://x/2", "Triban Grvl 520 – M dydis",
                new BigDecimal("550"), null, "EUR", "Klaipėda", List.of("Naudotas"),
                GOOD.replace("Hidrauliniai diskiniai", "Mechaniniai"), List.of(GRAVEL), true, Map.of(), null, null);
        when(repository.newListings(any(), any())).thenReturn(List.of(trek, triban));

        service.run();

        ArgumentCaptor<String> sent = ArgumentCaptor.forClass(String.class);
        verify(telegram, times(2)).sendMessage(sent.capture());
        String hyrd = sent.getAllValues().get(1);
        assertTrue(hyrd.startsWith("✅ Подходит") && hyrd.contains("• тормоза с завода TRP HY/RD")
                && hyrd.contains("Ar stabdžiai originalūs, TRP HY/RD?"), hyrd);
        String text = sent.getAllValues().get(0);
        assertTrue(text.startsWith("✅ Подходит") && !text.contains("Неясно"), text);
        assertTrue(text.contains("Проверить:\n• тип тормозов продавец не указал; с завода на этой модели гидравлические")
                && text.contains("<code>Sveiki! Ar diskiniai stabdžiai hidrauliniai?"), text);
    }

    @Test
    void newBikeWithPriceDropIsAnnouncedOnce() throws Exception {
        var drop = bike(1, "price_drop", GOOD, true);
        var fresh = bike(1, "new", GOOD, true);
        when(repository.priceDrops(any(), any(), anyInt())).thenReturn(List.of(drop));
        when(repository.newListings(any(), any())).thenReturn(List.of(fresh));

        service.run();

        verify(telegram, times(1)).sendMessage(any());
        verify(repository).claim(eq(drop), any(), any());
        verify(repository).claim(eq(fresh), any(), any());
    }

    private static ListingInput sold(long id, String title, String price) {
        return new ListingInput(id, null, title, null, new BigDecimal(price), "EUR", null, GRAVEL, List.of("Naudotas"),
                Map.of("Rėmo medžiaga", "Aliuminis"));
    }

    @Test
    void tellsHowThePriceComparesWithSimilarBikes() throws Exception {
        when(market.pricedListings(any())).thenReturn(List.of(sold(11, "Cube Nuroad Pro", "900"),
                sold(12, "Cube Nuroad", "1000"), sold(13, "Cube Nuroad One", "950"), sold(14, "Cube Nuroad Ex", "1300"),
                sold(15, "Cube Nuroad Race", "1100")));
        var nuroad = new AlertRepository.Candidate(1, "new", "https://x/1", "Cube Nuroad gravel", new BigDecimal("500"), null,
                "EUR", "Vilnius", List.of("Naudotas"), GOOD, List.of(GRAVEL), true, Map.of("Rėmo medžiaga", "Aliuminis"),
                null, null);
        when(repository.newListings(any(), any())).thenReturn(List.of(nuroad, bike(2, "new", GOOD, true)));

        service.run();

        ArgumentCaptor<String> sent = ArgumentCaptor.forClass(String.class);
        verify(telegram, times(2)).sendMessage(sent.capture());
        String text = sent.getAllValues().get(0);
        assertTrue(text.contains("на 50% дешевле похожих: обычно просят 1000 € (5 объявлений, Cube Nuroad, алюминий)"), text);
        assertTrue(text.startsWith("✅ Подходит") && text.contains("цена намного ниже похожих"), text);
        assertTrue(text.contains("⭐ Оценка: ") && text.contains(" из 100)") && text.contains("\n👍 "), text);
        assertTrue(sent.getAllValues().get(1).contains("⭐ Оценки нет"), sent.getAllValues().get(1));
        assertTrue(sent.getAllValues().get(1).contains("мало данных, чтобы сравнить цену"), sent.getAllValues().get(1));
        verify(market, times(1)).pricedListings(any());
    }

    @Test
    void namesTheEquipmentOfTheAd() throws Exception {
        var canyon = new AlertRepository.Candidate(1, "new", "https://x/1", "Canyon Endurace Allroad 2025",
                new BigDecimal("750"), null, "EUR", "Kėdainių r.", List.of("Naudotas"),
                "Parduodamas gravel dviratis. " + GOOD + ". Shimano CUES pavaru sistema 2x10.", List.of(GRAVEL), true,
                Map.of("Pavarų skaičius", "20"), null, null);
        var several = new AlertRepository.Candidate(2, "new", "https://x/2", "Cube Nuroad graveliai L ir XL",
                new BigDecimal("700"), null, "EUR", "Vilnius", List.of("Naudotas"), "Shimano Claris pavaros. " + GOOD,
                List.of(GRAVEL), true, Map.of(), null, null);
        when(repository.newListings(any(), any())).thenReturn(List.of(canyon, several));

        service.run();

        ArgumentCaptor<String> sent = ArgumentCaptor.forClass(String.class);
        verify(telegram, times(2)).sendMessage(sent.capture());
        assertTrue(sent.getAllValues().get(0).contains("\n⚙️ Shimano CUES 2x10\nрама "), sent.getAllValues().get(0));
        // it is not clear which of the bikes has it
        assertTrue(sent.getAllValues().get(1).contains("\nнесколько велосипедов")
                && !sent.getAllValues().get(1).contains("⚙️"), sent.getAllValues().get(1));
    }

    @Test
    void failedSendIsNotRecorded() throws Exception {
        when(repository.newListings(any(), any())).thenReturn(List.of(bike(1, "new", GOOD, true)));
        doThrow(new IOException("down")).when(telegram).sendMessage(any());
        service.run();
        verify(repository).release(1);
        verify(repository, never()).delivered(anyLong());
    }

    @Test
    void alertIsWrittenDownBeforeSending() throws Exception {
        var first = bike(1, "new", GOOD, true);
        when(repository.newListings(any(), any())).thenReturn(List.of(first, bike(2, "new", GOOD, true)));
        when(repository.claim(eq(first), any(), any())).thenReturn(false); // sent already

        service.run();

        InOrder order = inOrder(repository, telegram);
        order.verify(repository).claim(argThat(c -> c.id() == 2), any(), any());
        order.verify(telegram).sendMessage(contains("Bike &lt;2&gt;"));
        order.verify(repository).delivered(2);
        verify(telegram, times(1)).sendMessage(any());
    }

    @Test
    void crashWhileSendingGivesAShortNote() throws Exception {
        when(repository.interrupted()).thenReturn(List.of(
                new AlertRepository.Interrupted(1, "Cube <Nuroad>", "https://x/1", new BigDecimal("700.00"))));

        service.run();

        verify(telegram).sendMessage("ℹ️ Приложение остановилось, пока отправляло сообщение об этом велосипеде. "
                + "Возможно, вы его уже получили.\n\n<b>Cube &lt;Nuroad&gt;</b>\n700 €\nhttps://x/1");
        verify(repository).delivered(1);
    }
}
