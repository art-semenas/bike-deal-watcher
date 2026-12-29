package dev.bikemonitor.alert;

import dev.bikemonitor.eval.attribute.BikeAttributes;
import dev.bikemonitor.eval.attribute.Fact;
import dev.bikemonitor.eval.attribute.ListingInput;
import dev.bikemonitor.eval.attribute.Material;
import dev.bikemonitor.eval.attribute.UsageFacts;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Function;

/** Facts for comparing bikes side by side, in words and in a fixed order. null: the ad does not tell it or contradicts itself. */
final class BikeFacts {

    private BikeFacts() {
    }

    static Map<String, String> of(ListingInput in, BikeAttributes a) {
        Map<String, String> facts = new LinkedHashMap<>();
        put(facts, "Год", a.modelYear, String::valueOf);
        Integer km = UsageFacts.read(in, a).mileageKm();
        facts.put("Пробег", km == null ? null : km + " км");
        put(facts, "Состояние", a.condition, c -> switch (c) {
            case NEW -> "новый";
            case LIKE_NEW -> "как новый";
            case USED -> "б/у";
        });
        put(facts, "Вес", a.weightKg, kg -> kg.toString().replaceAll("\\.0$", "") + " кг");
        put(facts, "Материал рамы", a.frameMaterial, BikeFacts::material);
        put(facts, "Вилка", a.forkMaterial, BikeFacts::material);
        put(facts, "Колёса", a.wheelSize, w -> switch (w) {
            case W700C -> "700C";
            case W650B -> "650B";
            case W29 -> "29″";
            case W27_5 -> "27,5″";
            case W26 -> "26″";
            case KIDS -> "детские";
        });
        put(facts, "Покрышки", a.tireWidthMm, mm -> mm + " мм");
        put(facts, "Сквозные оси", a.thruAxles, yes -> yes ? "есть" : "нет");
        return facts;
    }

    private static String material(Material m) {
        return switch (m) {
            case ALUMINIUM -> "алюминий";
            case CARBON -> "карбон";
            case STEEL -> "сталь";
            case TITANIUM -> "титан";
        };
    }

    private static <T> void put(Map<String, String> facts, String name, Fact<T> fact, Function<T, String> words) {
        facts.put(name, fact.known() && !fact.conflicting() ? words.apply(fact.value()) : null);
    }
}
