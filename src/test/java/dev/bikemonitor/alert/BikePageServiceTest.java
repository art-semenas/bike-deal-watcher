package dev.bikemonitor.alert;

import dev.bikemonitor.alert.AlertRules.Outcome;
import dev.bikemonitor.alert.BikeMarkRepository.BikeMark;
import dev.bikemonitor.alert.BikeMarkRepository.Mark;
import dev.bikemonitor.crawl.CrawlProperties;
import dev.bikemonitor.eval.attribute.ListingInput;
import dev.bikemonitor.eval.prefilter.BuyerProperties;
import dev.bikemonitor.eval.prefilter.CheckStatus;
import dev.bikemonitor.eval.prefilter.EvalRepository;
import dev.bikemonitor.eval.prefilter.MechanicalDiscPolicy;
import dev.bikemonitor.eval.prefilter.PreFilter;
import dev.bikemonitor.eval.price.MarketPrices;
import dev.bikemonitor.eval.score.ScoreProperties;
import dev.bikemonitor.eval.score.Scorer;
import dev.bikemonitor.telegram.TelegramProperties;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class BikePageServiceTest {

    private static final String GRAVEL = "gravel-krosiniai-dviraciai";
    private static final String FITS = "Hidrauliniai diskiniai stabdžiai, 700c ratai, tinka 175-185 cm ūgiui. ";
    private static final String GREAT = FITS + "Shimano GRX RX600, karboninė šakė, svoris 9.9 kg, 2025 m., rida 500 km, yra dokumentai";
    private static final String POOR = FITS + "Shimano Claris, 2017 m., svoris 13 kg, rida 9000 km, plieninė šakė";
    private static final OffsetDateTime NOW = OffsetDateTime.parse("2026-12-28T12:00:00Z");
    private static final String PHOTO = "https://skelbiu-img.dgn.lt/1_18_1/cube-nuroad.jpg";

    private final AlertRepository repository = mock(AlertRepository.class);
    private final BikePageRepository pages = mock(BikePageRepository.class);
    private final BikeMarkRepository marks = mock(BikeMarkRepository.class);
    private final EvalRepository evals = mock(EvalRepository.class);
    private final BikePageService service = service();

    private BikePageService service() {
        TelegramProperties tp = new TelegramProperties(true, "t", "c", List.of(GRAVEL), null, null, null,
                List.of(), List.of(), Duration.ofHours(24), 5, 10);
        CrawlProperties cp = new CrawlProperties(2, 10, 200, 8000, List.of(), List.of(GRAVEL), 50,
                Duration.ofHours(24), 20, Duration.ofDays(3));
        BuyerProperties buyer = new BuyerProperties(180, 3, new BigDecimal("300"), new BigDecimal("600"),
                new BigDecimal("800"), MechanicalDiscPolicy.REJECT, MechanicalDiscPolicy.ACCEPT, MechanicalDiscPolicy.REVIEW, List.of(GRAVEL));
        PreFilter preFilter = new PreFilter(buyer.toProfile());
        return new BikePageService(repository, pages, marks, new AlertRules(tp, cp, preFilter), tp, cp, buyer,
                new MarketPrices(evals, preFilter, buyer), new Scorer(new ScoreProperties(25, 20, 20, 15, 10, 5)));
    }

    private static AlertRepository.Candidate bike(long id, String title, String price, String description) {
        return new AlertRepository.Candidate(id, "active", "https://x/" + id, title, price == null ? null : new BigDecimal(price),
                null, "EUR", "Vilnius", List.of("Naudotas"), description, List.of(GRAVEL), true, Map.of(), null, NOW.minusDays(2));
    }

    private void onSale(AlertRepository.Candidate... bikes) {
        when(repository.active(any())).thenReturn(List.of(bikes));
    }

    @Test
    void showsMatchesFirstAndLeavesOutRejectedBikes() {
        onSale(bike(1, "Trek gravel", "700", GREAT.replace("Hidrauliniai diskiniai stabdžiai, ", "")), bike(2, "Kona gravel", "700", POOR),
                bike(3, "Giant gravel", "700", GREAT.replace("Hidrauliniai", "Mechaniniai")), bike(4, "Cube Nuroad", "700", GREAT));

        List<BikePageService.Bike> bikes = service.overview(NOW).bikes();

        assertEquals(List.of(4L, 2L, 1L), bikes.stream().map(BikePageService.Bike::id).toList());
        assertEquals(List.of(Outcome.SEND, Outcome.SEND, Outcome.REVIEW), bikes.stream().map(BikePageService.Bike::outcome).toList());
        assertEquals("гидравлические дисковые", bikes.get(0).brakes());
        assertEquals("на рост 175–185 cm", bikes.get(0).size());
        assertEquals(List.of("тип тормозов не указан"), bikes.get(2).unclear());
        assertNull(bikes.get(2).brakes());
    }

    @Test
    void tellsWhichAdsTheLastSweepDidNotSee() {
        var seen = bike(1, "Cube Nuroad", "700", GREAT);
        onSale(seen, bike(2, "Scott gravel", "700", GREAT), bike(3, "Trek gravel", null, GREAT));
        when(repository.stillForSale(any(), any())).thenReturn(List.of(seen));

        Map<Long, Boolean> gone = service.overview(NOW).bikes().stream()
                .collect(java.util.stream.Collectors.toMap(BikePageService.Bike::id, BikePageService.Bike::maybeGone));

        assertEquals(Map.of(1L, false, 2L, true, 3L, false), gone);
    }

    @Test
    void showsOnlyRealPhotos() {
        onSale(bike(1, "A gravel", "700", GREAT), bike(2, "B gravel", "700", GREAT), bike(3, "C gravel", "700", GREAT));
        when(pages.extras(any())).thenReturn(Map.of(1L, new BikePageRepository.Extra(PHOTO, NOW, false),
                2L, new BikePageRepository.Extra("https://static.skelbiu.lt/static/images/no-photo-new.svg", NOW, false),
                3L, new BikePageRepository.Extra("javascript:alert(1)", NOW, false)));

        for (BikePageService.Bike b : service.overview(NOW).bikes()) {
            assertEquals(b.id() == 1 ? PHOTO : null, b.imageUrl());
        }
    }

    @Test
    void theCardExplainsTheAnswerInTheWordsOfTelegram() {
        onSale(bike(1, "Kona gravel", "700", POOR.replace("Hidrauliniai diskiniai", "Diskiniai")));
        var prices = List.of(new BikePageRepository.PricePoint(new BigDecimal("700"), NOW));
        when(pages.prices(anyLong())).thenReturn(prices);

        BikePageService.Card card = service.card(1, NOW).orElseThrow();

        var brakes = card.checks().stream().filter(c -> c.name().equals("Тормоза")).findFirst().orElseThrow();
        assertEquals(CheckStatus.UNKNOWN, brakes.status());
        assertTrue(brakes.text().startsWith("дисковые тормоза, но неясно, гидравлика или механика"), brakes.text());
        assertTrue(card.question().startsWith("Sveiki! Ar diskiniai stabdžiai hidrauliniai, ar mechaniniai?"), card.question());
        assertTrue(card.weaknesses().contains("старый, 2017 год"), card.weaknesses().toString());
        assertTrue(card.toCheck().contains("износ цепи и кассеты"), card.toCheck().toString());
        assertEquals(prices, card.prices());
        assertTrue(service.card(2, NOW).isEmpty());
    }

    @Test
    void explainsARejectedBikeOnlyWhenAskedForAnyBike() {
        var mechanical = bike(1, "Kona gravel", "700", GREAT.replace("Hidrauliniai", "Mechaniniai"));
        onSale(mechanical);
        when(repository.byIds(List.of(1L))).thenReturn(List.of(mechanical));

        assertTrue(service.card(1, NOW).isEmpty());
        BikePageService.Card card = service.anyCard(1, NOW).orElseThrow();

        assertEquals(Outcome.DROP, card.bike().outcome());
        assertEquals("механические", card.checks().stream().filter(c -> c.status() == CheckStatus.FAIL).findFirst().orElseThrow().text());
        assertTrue(service.anyCard(2, NOW).isEmpty());
        assertTrue(service.prices(2, NOW).isEmpty());
    }

    @Test
    void doesNotJudgeABikeBeforeItsPageIsRead() {
        when(repository.byIds(List.of(1L))).thenReturn(List.of(new AlertRepository.Candidate(1, "active", "https://x/1", "Kona gravel",
                new BigDecimal("700"), null, "EUR", "Vilnius", List.of(), null, List.of(GRAVEL), false, Map.of(), null, NOW)));

        assertTrue(service.anyCard(1, NOW).isEmpty());
    }

    @Test
    void listsTheSimilarBikesBehindTheMedian() {
        onSale(bike(1, "Cube Nuroad L", "700", GREAT + ", aliuminio rėmas"));
        List<ListingInput> market = new java.util.ArrayList<>();
        for (long id = 10; id < 15; id++) {
            market.add(new ListingInput(id, null, "Cube Nuroad nr " + id, null, new BigDecimal(id * 100), "EUR", null, GRAVEL,
                    List.of("Naudotas"), Map.of("Rėmo medžiaga", "Aliuminis")));
        }
        when(evals.pricedListings(any())).thenReturn(market);
        when(repository.byIds(List.of(10L, 11L, 12L, 13L, 14L))).thenReturn(List.of(bike(10, "Cube Nuroad nr 10", "1000", null),
                bike(11, "Cube Nuroad nr 11", "1100", null)));
        when(pages.extras(any())).thenReturn(Map.of(11L, new BikePageRepository.Extra(null, NOW, true)));

        BikePageService.PriceContext p = service.prices(1, NOW).orElseThrow();

        assertEquals(new BigDecimal("1200"), p.median());
        assertEquals(5, p.count());
        assertEquals("Cube Nuroad", p.model());
        assertEquals(Map.of(10L, false, 11L, true), p.similar().stream()
                .collect(java.util.stream.Collectors.toMap(BikePageService.SimilarBike::id, BikePageService.SimilarBike::removed)));
    }

    @Test
    void anAdWithSeveralBikesHasNoFactsAboutOneBike() {
        onSale(bike(1, "Gravel dviračiai Cube, Scott, Trek", "700", GREAT));

        BikePageService.Card card = service.card(1, NOW).orElseThrow();

        assertTrue(card.bike().severalBikes());
        assertNull(card.bike().size());
        assertNull(card.bike().brakes());
        assertNull(card.bike().score());
        assertFalse(card.checks().isEmpty());
    }

    @Test
    void factsForComparingAreOnlyThoseTheAdTells() {
        onSale(bike(1, "Kona gravel", "700", POOR), bike(2, "Cube Nuroad", "700", FITS));

        assertEquals(Map.of("Год", "2017", "Пробег", "9000 км", "Состояние", "б/у", "Вес", "13 кг", "Вилка", "сталь",
                "Колёса", "700C"), known(1));
        assertEquals(Map.of("Состояние", "б/у", "Колёса", "700C"), known(2));
        assertEquals(List.of("Год", "Пробег", "Состояние"), service.card(2, NOW).orElseThrow().facts().keySet().stream().limit(3).toList());
    }

    private Map<String, String> known(long id) {
        return service.card(id, NOW).orElseThrow().facts().entrySet().stream().filter(f -> f.getValue() != null)
                .collect(java.util.stream.Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
    }

    @Test
    void aMarkedBikeStaysAfterItWasSoldOrNoLongerFits() {
        var sold = bike(1, "Cube Nuroad", "700", GREAT);
        var expensive = bike(2, "Scott gravel", "950", GREAT);
        onSale(bike(3, "Trek gravel", "700", GREAT), expensive);
        BikeMark note = new BikeMark(null, "pardavėjas atsakė", NOW);
        when(marks.all()).thenReturn(Map.of(1L, new BikeMark(Mark.VIEWED, null, NOW), 2L, note, 3L, new BikeMark(Mark.INTERESTING, null, NOW),
                4L, new BikeMark(null, null, NOW)));
        when(repository.byIds(Set.of(1L, 2L))).thenReturn(List.of(sold, expensive));
        when(pages.extras(any())).thenReturn(Map.of(1L, new BikePageRepository.Extra(PHOTO, NOW, true)));

        Map<Long, BikePageService.Bike> bikes = service.overview(NOW).bikes().stream()
                .collect(java.util.stream.Collectors.toMap(BikePageService.Bike::id, b -> b));

        assertEquals(Set.of(1L, 2L, 3L), bikes.keySet());
        assertTrue(bikes.get(1L).removed());
        assertFalse(bikes.get(1L).maybeGone());
        assertEquals(Outcome.DROP, bikes.get(2L).outcome());
        assertFalse(bikes.get(3L).removed());
        BikePageService.Card card = service.card(2, NOW).orElseThrow();
        assertEquals(note, card.mark());
        assertTrue(card.checks().contains(new BikePageService.Check("Цена", CheckStatus.FAIL, "выше 800 €")), card.checks().toString());
    }

    @Test
    void aNewMarkIsShownAtOnce() {
        onSale(bike(1, "Cube Nuroad", "700", GREAT));
        assertNull(service.card(1, NOW).orElseThrow().mark());
        BikeMark mark = new BikeMark(Mark.CONTACTED, null, NOW);
        when(marks.all()).thenReturn(Map.of(1L, mark));

        assertEquals(mark, service.card(1, NOW.plusSeconds(1)).orElseThrow().mark());
        assertEquals(Map.of(1L, mark), service.overview(NOW.plusSeconds(1)).marks());
    }

    @Test
    void doesNotEvaluateEverythingOnEveryClick() {
        onSale(bike(1, "Cube Nuroad", "700", GREAT));

        service.overview(NOW);
        service.card(1, NOW.plusSeconds(59));
        verify(repository, times(1)).active(any());

        service.overview(NOW.plusSeconds(61));
        verify(repository, times(2)).active(any());
    }
}
