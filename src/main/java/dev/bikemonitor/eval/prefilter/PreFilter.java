package dev.bikemonitor.eval.prefilter;

import dev.bikemonitor.eval.attribute.BikeAttributes;
import dev.bikemonitor.eval.attribute.BikeAttributesExtractor;
import dev.bikemonitor.eval.attribute.BikeType;
import dev.bikemonitor.eval.attribute.BrakeType;
import dev.bikemonitor.eval.attribute.Contradiction;
import dev.bikemonitor.eval.attribute.Fact;
import dev.bikemonitor.eval.attribute.ListingInput;
import dev.bikemonitor.eval.attribute.Signal;
import dev.bikemonitor.eval.attribute.SignalType;
import dev.bikemonitor.eval.attribute.Source;
import dev.bikemonitor.eval.attribute.WheelSize;
import dev.bikemonitor.eval.component.FactoryBrakeCatalog;
import dev.bikemonitor.eval.text.KeywordRule;
import dev.bikemonitor.eval.text.Keywords;
import dev.bikemonitor.eval.text.NormalizedText;
import dev.bikemonitor.eval.text.TextNormalizer;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

/**
 * Cheap first pass without any LLM: removes listings that clearly cannot match, so that the limited
 * extraction quota is not spent on them. It works with whatever is known; a listing without a description
 * simply has more UNKNOWN checks.
 */
public final class PreFilter {

    /** 29" and 28"/700c share the rim diameter, and a gravel bike rarely has anything else. */
    private static final Set<String> MINOR_FOR_GRAVEL = Set.of("WHEELS_UNKNOWN", "WHEELS_29_NEEDS_CHECK");

    /** Makers of folding bikes only. A seller who chose one of them for a gravel bike chose a wrong maker. */
    private static final Set<String> FOLDING_ONLY_MAKERS = Set.of("brompton");

    private final BuyerProfile profile;
    private final SizeRule sizeRule;
    private final BikeAttributesExtractor extractor = new BikeAttributesExtractor();

    public PreFilter(BuyerProfile profile) {
        this.profile = profile;
        this.sizeRule = new SizeRule(profile);
    }

    public PreFilterResult evaluate(ListingInput in) {
        BikeAttributes a = extractor.extract(in);
        List<PreFilterResult.Check> checks = new ArrayList<>();
        List<String> warnings = new ArrayList<>();

        checks.add(price(in));
        Optional<String> several = SeveralBikes.find(in.title());
        checks.add(type(in, a, several.isPresent()));
        if (several.isPresent()) {
            // one of the bikes may fit even if the facts that were read say otherwise, and the other way round
            checks.add(check("several", CheckStatus.UNKNOWN, PreFilterResult.SEVERAL_BIKES, several.get()));
        } else {
            checks.add(sizeRule.evaluate(a));
            checks.add(brakes(in, a, warnings));
            checks.add(wheels(a, warnings));
            handlebar(in).ifPresent(checks::add);
            maker(a).ifPresent(checks::add);
        }
        checks.add(condition(a, warnings));
        for (Contradiction c : a.contradictions) {
            warnings.add("CONTRADICTION_" + c.attribute().toUpperCase());
        }

        CheckStatus overall = CheckStatus.PASS;
        for (PreFilterResult.Check c : checks) {
            if (c.status() == CheckStatus.FAIL) {
                overall = CheckStatus.FAIL;
                break;
            }
            if (c.status() == CheckStatus.UNKNOWN && !isMinor(c, in)) {
                overall = CheckStatus.UNKNOWN;
            }
        }
        return new PreFilterResult(overall, checks, warnings, a);
    }

    /** Stays UNKNOWN in the checks, but is not enough to make the whole listing unclear. */
    private boolean isMinor(PreFilterResult.Check c, ListingInput in) {
        return MINOR_FOR_GRAVEL.contains(c.reasonCode())
                && in.category() != null && profile.gravelCategories().contains(in.category());
    }

    private PreFilterResult.Check price(ListingInput in) {
        if (in.price() == null) {
            return check("price", CheckStatus.UNKNOWN, "PRICE_MISSING", null);
        }
        if (in.currency() != null && !"EUR".equalsIgnoreCase(in.currency())) {
            return check("price", CheckStatus.UNKNOWN, "PRICE_CURRENCY_NOT_EUR", in.currency());
        }
        String shown = in.price().stripTrailingZeros().toPlainString();
        if (in.price().compareTo(profile.minPriceEur()) < 0) {
            return check("price", CheckStatus.FAIL, "PRICE_BELOW_MIN", shown);
        }
        if (in.price().compareTo(profile.maxPriceEur()) > 0) {
            return check("price", CheckStatus.FAIL, "PRICE_ABOVE_MAX", shown);
        }
        return check("price", CheckStatus.PASS, "PRICE_IN_RANGE", shown);
    }

    private PreFilterResult.Check type(ListingInput in, BikeAttributes a, boolean severalBikes) {
        NormalizedText title = TextNormalizer.normalize(in.title());
        KeywordRule.Hit wanted = Keywords.WANTED.firstPositive(title);
        if (wanted != null) {
            return check("type", CheckStatus.FAIL, "TYPE_WANTED_AD", title.span(wanted.start(), wanted.end()));
        }
        KeywordRule.Hit frameset = Keywords.FRAMESET.firstPositive(title);
        if (frameset == null && !title.plain().contains("dviratis")) {
            frameset = Keywords.FRAME_ONLY.firstPositive(title);
        }
        if (frameset != null) {
            return check("type", CheckStatus.FAIL, "TYPE_FRAMESET", title.span(frameset.start(), frameset.end()));
        }
        // in an ad with several bikes another one may still be a gravel bike
        Optional<String> otherModel = severalBikes ? Optional.empty() : OtherModels.find(in);
        if (otherModel.isPresent()) {
            return check("type", CheckStatus.FAIL, "TYPE_OTHER_MODEL", otherModel.get());
        }
        Fact<BikeType> bt = a.bikeType;
        if (bt.known() && (bt.value() == BikeType.GRAVEL || bt.value() == BikeType.CYCLOCROSS)) {
            return check("type", CheckStatus.PASS, "TYPE_GRAVEL_KEYWORD", bt.evidence());
        }
        boolean gravelCategory = in.category() != null && profile.gravelCategories().contains(in.category());
        if (!gravelCategory && GravelBikes.namesGravel(in.title(), in.params())) {
            return check("type", CheckStatus.PASS, "TYPE_GRAVEL_NAMED", null);
        }
        // an explicit other type in the title beats the category
        if (bt.known() && bt.source() == Source.TITLE) {
            return check("type", CheckStatus.FAIL, "TYPE_OTHER_KEYWORD", bt.evidence());
        }
        if (in.category() == null) {
            return check("type", CheckStatus.UNKNOWN, "TYPE_UNCLEAR", null);
        }
        if (gravelCategory) {
            return check("type", CheckStatus.PASS, "TYPE_BY_CATEGORY", in.category());
        }
        // gravel bikes are sometimes filed under other categories, but then the text names the type
        return check("type", CheckStatus.FAIL, "TYPE_OTHER_CATEGORY", in.category());
    }

    private PreFilterResult.Check brakes(ListingInput in, BikeAttributes a, List<String> warnings) {
        Fact<BrakeType> b = a.brakes;
        Optional<FactoryBrakeCatalog.Entry> factory = FactoryBrakes.find(in, a);
        if (factory.isPresent()) {
            FactoryBrakeCatalog.Entry e = factory.get();
            String model = e.brand() + " " + e.model();
            return switch (e.brakes()) {
                case HYDRAULIC -> check("brakes", CheckStatus.PASS, PreFilterResult.BRAKES_FACTORY_HYDRAULIC, model);
                case MECHANICAL -> byPolicy(profile.mechanicalDiscBrakes(), PreFilterResult.BRAKES_FACTORY_MECHANICAL,
                        true, model, warnings);
                case CABLE_HYDRAULIC -> byPolicy(profile.cableHydraulicDiscBrakes(),
                        PreFilterResult.BRAKES_FACTORY_CABLE_HYDRAULIC, true, model, warnings);
            };
        }
        if (b.conflicting()) {
            return check("brakes", CheckStatus.UNKNOWN, "BRAKES_CONFLICT", b.evidence());
        }
        if (!b.known()) {
            return check("brakes", CheckStatus.UNKNOWN, "BRAKES_UNKNOWN", null);
        }
        switch (b.value()) {
            case HYDRAULIC_DISC:
                return check("brakes", CheckStatus.PASS, "BRAKES_HYDRAULIC_DISC", b.evidence());
            case MECHANICAL:
            case MECHANICAL_DISC:
                // plain "mechanical" may also mean rim brakes, so only a stated disc brake can pass
                return byPolicy(profile.mechanicalDiscBrakes(), "BRAKES_MECHANICAL",
                        b.value() == BrakeType.MECHANICAL_DISC, b.evidence(), warnings);
            case RIM:
                return check("brakes", CheckStatus.FAIL, "BRAKES_RIM", b.evidence());
            case FRONT_HYDRAULIC:
                return check("brakes", CheckStatus.UNKNOWN, "BRAKES_REAR_UNKNOWN", b.evidence());
            default:
                return check("brakes", CheckStatus.UNKNOWN, "BRAKES_DISC_TYPE_UNKNOWN", b.evidence());
        }
    }

    private static PreFilterResult.Check byPolicy(MechanicalDiscPolicy policy, String code, boolean disc,
                                                  String evidence, List<String> warnings) {
        if (policy == MechanicalDiscPolicy.REJECT) {
            return check("brakes", CheckStatus.FAIL, code, evidence);
        }
        warnings.add(code);
        boolean accepted = policy == MechanicalDiscPolicy.ACCEPT && disc;
        return check("brakes", accepted ? CheckStatus.PASS : CheckStatus.UNKNOWN, code, evidence);
    }

    /** Empty when the ad gives no reason to think of a flat bar, or when the buyer does not mind one. */
    private Optional<PreFilterResult.Check> handlebar(ListingInput in) {
        if (profile.flatHandlebar() == MechanicalDiscPolicy.ACCEPT) {
            return Optional.empty();
        }
        return Handlebar.find(in).map(h -> {
            if (!h.flat()) {
                return check("handlebar", CheckStatus.UNKNOWN, "HANDLEBAR_UNCLEAR", h.evidence());
            }
            return check("handlebar", profile.flatHandlebar() == MechanicalDiscPolicy.REJECT ? CheckStatus.FAIL
                    : CheckStatus.UNKNOWN, "HANDLEBAR_FLAT", h.evidence());
        });
    }

    private static Optional<PreFilterResult.Check> maker(BikeAttributes a) {
        if (!a.brand.known() || a.brand.conflicting()
                || !FOLDING_ONLY_MAKERS.contains(a.brand.value().name().toLowerCase(Locale.ROOT))) {
            return Optional.empty();
        }
        return Optional.of(check("maker", CheckStatus.UNKNOWN, "MAKER_IMPOSSIBLE", a.brand.value().name()));
    }

    private PreFilterResult.Check wheels(BikeAttributes a, List<String> warnings) {
        Fact<WheelSize> w = a.wheelSize;
        if (!w.known()) {
            return check("wheels", CheckStatus.UNKNOWN, "WHEELS_UNKNOWN", null);
        }
        if (w.conflicting()) {
            return check("wheels", CheckStatus.UNKNOWN, "WHEELS_CONFLICT", w.evidence());
        }
        switch (w.value()) {
            case W700C:
                return check("wheels", CheckStatus.PASS, "WHEELS_700C", w.evidence());
            case W650B:
                warnings.add("WHEEL_650B");
                return check("wheels", CheckStatus.PASS, "WHEELS_650B", w.evidence());
            case W29:
                // 29" and 700c share the 622 mm rim, so this alone is not a reason to reject
                warnings.add("WHEEL_29_CHECK");
                return check("wheels", CheckStatus.UNKNOWN, "WHEELS_29_NEEDS_CHECK", w.evidence());
            case KIDS:
                // a 24" wheel together with an adult frame is a data error, not a reason to reject
                if (adultFrame(a)) {
                    warnings.add("WHEEL_SIZE_CONFLICT");
                    return check("wheels", CheckStatus.UNKNOWN, "WHEELS_KIDS_SIZE_CONFLICT", w.evidence());
                }
                return check("wheels", CheckStatus.FAIL, "WHEELS_KIDS_SIZE", w.evidence());
            default:
                warnings.add("WHEEL_SIZE_CHECK");
                return check("wheels", CheckStatus.UNKNOWN, "WHEELS_NEED_CHECK", w.evidence());
        }
    }

    private PreFilterResult.Check condition(BikeAttributes a, List<String> warnings) {
        for (Signal s : a.signals) {
            if (s.negated()) {
                continue;
            }
            switch (s.type()) {
                case PARTS_ONLY:
                    return check("condition", CheckStatus.FAIL, "CONDITION_PARTS_ONLY", s.evidence());
                case NOT_WORKING:
                    return check("condition", CheckStatus.FAIL, "CONDITION_NOT_WORKING", s.evidence());
                case CRASH:
                    return check("condition", CheckStatus.FAIL, "CONDITION_ACCIDENT", s.evidence());
                default:
                    break;
            }
        }
        for (Signal s : a.signals) {
            if (!s.negated() && (s.type() == SignalType.FALL || s.type() == SignalType.DENT
                    || s.type() == SignalType.CRACK)) {
                String w = s.type().name() + "_MENTIONED";
                if (!warnings.contains(w)) {
                    warnings.add(w);
                }
            }
        }
        for (Signal s : a.signals) {
            if (!s.negated() && s.type() == SignalType.BROKEN) {
                return check("condition", CheckStatus.UNKNOWN, "CONDITION_BROKEN_PART", s.evidence());
            }
        }
        if (a.condition.known()) {
            return check("condition", CheckStatus.PASS, "CONDITION_KNOWN", a.condition.evidence());
        }
        return check("condition", CheckStatus.UNKNOWN, "CONDITION_UNKNOWN", null);
    }

    private static boolean adultFrame(BikeAttributes a) {
        if (a.frameSizeCm.known() && a.frameSizeCm.value() >= 50) {
            return true;
        }
        if (a.sizeLabel.known()) {
            String label = a.sizeLabel.value();
            if (label.equalsIgnoreCase("m") || label.equalsIgnoreCase("m/l") || label.equalsIgnoreCase("l")
                    || label.equalsIgnoreCase("xl") || label.equalsIgnoreCase("xxl")) {
                return true;
            }
        }
        return a.riderHeight.known() && a.riderHeight.value().minCm() >= 160;
    }

    private static PreFilterResult.Check check(String name, CheckStatus status, String code, String evidence) {
        return new PreFilterResult.Check(name, status, code, evidence);
    }
}
