package dev.bikemonitor.eval.attribute;

import dev.bikemonitor.eval.component.Brand;
import dev.bikemonitor.eval.component.ComponentClassifier;
import dev.bikemonitor.eval.component.Drivetrain;
import dev.bikemonitor.eval.component.GroupsetInfo;
import dev.bikemonitor.eval.text.TextNormalizer;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.BiPredicate;
import java.util.function.BinaryOperator;

/**
 * Combines the structured fields, the description and the title of a listing into one BikeAttributes.
 * Priority when sources agree on nothing: structured fields, then description, then title.
 * A vague brake value ("disc") is made exact by another source ("hydraulic disc").
 * Disagreements are never hidden: they are listed in contradictions and the fact is marked conflicting. The one
 * exception is a brand in the description when the field and the title agree on another: it is the brand of a part.
 */
public final class BikeAttributesExtractor {

    private static final int MAX_TEXT = 6000;

    public BikeAttributes extract(ListingInput in) {
        BikeAttributes structured = AttributeExtractor.fromStructured(in.details(), in.params());
        BikeAttributes description = AttributeExtractor.fromText(
                TextNormalizer.normalize(TextNormalizer.limit(in.description(), MAX_TEXT)), Source.DESCRIPTION);
        BikeAttributes title = AttributeExtractor.fromText(TextNormalizer.normalize(in.title()), Source.TITLE);
        return merge(structured, description, title);
    }

    static BikeAttributes merge(BikeAttributes s, BikeAttributes d, BikeAttributes t) {
        BikeAttributes r = new BikeAttributes();
        List<Contradiction> c = r.contradictions;

        // sellers pick a wrong maker from the list and then write the right one in the model field
        Fact<Brand> inModel = s.model.known()
                ? AttributeExtractor.brand(TextNormalizer.normalize(s.model.value()), s.model.source()) : Fact.unknown();
        boolean brandIsClear = s.brand.known() && t.brand.known() && brandsCompatible(s.brand.value(), t.brand.value());
        r.brand = pickExact("brand", c, BikeAttributesExtractor::brandsCompatible, BikeAttributesExtractor::exactBrand,
                s.brand, inModel, brandIsClear ? Fact.unknown() : d.brand, t.brand);
        r.model = pick("model", c, (a, b) -> a.equalsIgnoreCase(b), s.model, d.model, t.model);
        r.modelYear = pick("model_year", c, Objects::equals, s.modelYear, d.modelYear, t.modelYear);
        r.frameSizeCm = pick("frame_size_cm", c, Objects::equals, s.frameSizeCm, d.frameSizeCm, t.frameSizeCm);
        r.sizeLabel = pick("size_label", c, Objects::equals, s.sizeLabel, d.sizeLabel, t.sizeLabel);
        r.riderHeight = pick("rider_height", c, Objects::equals, s.riderHeight, d.riderHeight, t.riderHeight);
        r.frameMaterial = pick("frame_material", c, Objects::equals, s.frameMaterial, d.frameMaterial, t.frameMaterial);
        r.forkMaterial = pick("fork_material", c, Objects::equals, s.forkMaterial, d.forkMaterial, t.forkMaterial);
        r.brakes = pickExact("brakes", c, BikeAttributesExtractor::brakesCompatible, BikeAttributesExtractor::exactBrakes,
                s.brakes, d.brakes, t.brakes);
        r.wheelSize = pick("wheel_size", c, AttributeExtractor::wheelCompatible, s.wheelSize, d.wheelSize, t.wheelSize);
        r.thruAxles = pick("thru_axles", c, Objects::equals, s.thruAxles, d.thruAxles, t.thruAxles);
        r.tireWidthMm = pick("tire_width_mm", c, Objects::equals, s.tireWidthMm, d.tireWidthMm, t.tireWidthMm);
        r.condition = pick("condition", c, BikeAttributesExtractor::conditionCompatible, s.condition, d.condition, t.condition);
        r.weightKg = pick("weight_kg", c, Objects::equals, s.weightKg, d.weightKg, t.weightKg);
        r.hasReceipt = pick("has_receipt", c, Objects::equals, s.hasReceipt, d.hasReceipt, t.hasReceipt);
        r.hasWarranty = pick("has_warranty", c, Objects::equals, s.hasWarranty, d.hasWarranty, t.hasWarranty);
        r.negotiable = pick("negotiable", c, Objects::equals, s.negotiable, d.negotiable, t.negotiable);
        r.deliveryAvailable = pick("delivery_available", c, Objects::equals,
                s.deliveryAvailable, d.deliveryAvailable, t.deliveryAvailable);
        r.pedalsIncluded = pick("pedals_included", c, Objects::equals, s.pedalsIncluded, d.pedalsIncluded, t.pedalsIncluded);
        r.drivetrain = pickExact("drivetrain", c, BikeAttributesExtractor::drivetrainCompatible,
                BikeAttributesExtractor::exactDrivetrain, s.drivetrain, d.drivetrain, t.drivetrain);
        r.groupset = pick("groupset", c, BikeAttributesExtractor::groupsetCompatible, s.groupset, d.groupset, t.groupset);
        r.bikeType = mergeType(d.bikeType, t.bikeType);

        if (r.groupset.known() && r.drivetrain.known()) {
            GroupsetInfo refined = ComponentClassifier.infer(r.groupset.value(), r.drivetrain.value());
            if (refined != r.groupset.value()) {
                r = withGroupset(r, new Fact<>(refined, r.groupset.evidence(), r.groupset.source(),
                        Confidence.LOW, r.groupset.conflicting()));
            }
        }

        for (BikeAttributes x : List.of(s, d, t)) {
            r.signals.addAll(x.signals);
            for (String e : x.maintenanceEvidence) {
                if (r.maintenanceEvidence.size() < 6 && !r.maintenanceEvidence.contains(e)) {
                    r.maintenanceEvidence.add(e);
                }
            }
        }
        return r;
    }

    private static BikeAttributes withGroupset(BikeAttributes r, Fact<GroupsetInfo> g) {
        r.groupset = g;
        return r;
    }

    /** Gravel or cyclocross anywhere wins. Otherwise the title's type, then the description's. */
    private static Fact<BikeType> mergeType(Fact<BikeType> description, Fact<BikeType> title) {
        for (Fact<BikeType> f : List.of(description, title)) {
            if (f.known() && (f.value() == BikeType.GRAVEL || f.value() == BikeType.CYCLOCROSS)) {
                return f;
            }
        }
        return title.known() ? title : description;
    }

    @SafeVarargs
    private static <T> Fact<T> pick(String attribute, List<Contradiction> out, BiPredicate<T, T> compatible,
                                    Fact<T>... facts) {
        return pickExact(attribute, out, compatible, (first, next) -> first, facts);
    }

    /** exact joins two facts with compatible values into the more exact one; later facts are compared with that. */
    @SafeVarargs
    private static <T> Fact<T> pickExact(String attribute, List<Contradiction> out, BiPredicate<T, T> compatible,
                                         BinaryOperator<Fact<T>> exact, Fact<T>... facts) {
        Fact<T> chosen = null;
        boolean conflict = false;
        List<Fact<T>> internal = new ArrayList<>();
        for (Fact<T> f : facts) {
            if (f.conflicting()) {
                conflict = true;
                if (!f.known()) {
                    internal.add(f);
                }
            }
            if (!f.known()) {
                continue;
            }
            if (chosen == null) {
                chosen = f;
            } else if (!compatible.test(chosen.value(), f.value())) {
                out.add(new Contradiction(attribute, chosen.source(), String.valueOf(chosen.value()), chosen.evidence(),
                        f.source(), String.valueOf(f.value()), f.evidence()));
                conflict = true;
            } else {
                chosen = exact.apply(chosen, f);
            }
        }
        for (Fact<T> f : internal) {
            out.add(new Contradiction(attribute, f.source(), "(conflicting statements)", f.evidence(),
                    Source.NONE, null, null));
        }
        if (chosen == null) {
            return internal.isEmpty() ? Fact.unknown() : internal.get(0);
        }
        return conflict ? chosen.asConflicting() : chosen;
    }

    /** Diamant belongs to Trek and is sold in Trek shops, so sellers choose Trek as the maker. */
    private static boolean brandsCompatible(Brand a, Brand b) {
        return a.name().equalsIgnoreCase(b.name()) || diamantOfTrek(a, b) || diamantOfTrek(b, a);
    }

    private static Fact<Brand> exactBrand(Fact<Brand> first, Fact<Brand> next) {
        return diamantOfTrek(first.value(), next.value()) ? next : first;
    }

    private static boolean diamantOfTrek(Brand owner, Brand brand) {
        return owner.name().equals("Trek") && brand.name().equals("Diamant");
    }

    private static boolean brakesCompatible(BrakeType a, BrakeType b) {
        if (a == b) {
            return true;
        }
        if (a == BrakeType.FRONT_HYDRAULIC || b == BrakeType.FRONT_HYDRAULIC) {
            BrakeType other = a == BrakeType.FRONT_HYDRAULIC ? b : a;
            return other == BrakeType.HYDRAULIC_DISC || other == BrakeType.DISC_UNSPECIFIED;
        }
        if (a == BrakeType.DISC_UNSPECIFIED || b == BrakeType.DISC_UNSPECIFIED) {
            return a != BrakeType.RIM && b != BrakeType.RIM;
        }
        return (a == BrakeType.MECHANICAL && b == BrakeType.MECHANICAL_DISC)
                || (a == BrakeType.MECHANICAL_DISC && b == BrakeType.MECHANICAL);
    }

    /** "Disc" says less than "hydraulic disc"; "disc" in one place and "mechanical" in another make a mechanical disc. */
    private static Fact<BrakeType> exactBrakes(Fact<BrakeType> first, Fact<BrakeType> next) {
        if (first.value() == BrakeType.FRONT_HYDRAULIC || next.value() == BrakeType.FRONT_HYDRAULIC) {
            // the site's field or the title can say that both are hydraulic; plain "disc" says less
            return next.value() == BrakeType.HYDRAULIC_DISC || first.value() == BrakeType.DISC_UNSPECIFIED ? next : first;
        }
        if (first.value() == next.value() || !vague(first.value())) {
            return first;
        }
        if (vague(next.value())) {
            return Fact.of(BrakeType.MECHANICAL_DISC, first.evidence() + " | " + next.evidence(), first.source(),
                    Confidence.MEDIUM);
        }
        return next;
    }

    private static boolean vague(BrakeType b) {
        return b == BrakeType.DISC_UNSPECIFIED || b == BrakeType.MECHANICAL;
    }

    private static boolean conditionCompatible(Condition a, Condition b) {
        if (a == b) {
            return true;
        }
        return (a == Condition.NEW && b == Condition.LIKE_NEW) || (a == Condition.LIKE_NEW && b == Condition.NEW)
                || (a == Condition.LIKE_NEW && b == Condition.USED) || (a == Condition.USED && b == Condition.LIKE_NEW);
    }

    private static boolean drivetrainCompatible(Drivetrain a, Drivetrain b) {
        return a.speeds() == null || b.speeds() == null || a.speeds().equals(b.speeds());
    }

    /** The site's field gives only "11", the text can say "1x11". */
    private static Fact<Drivetrain> exactDrivetrain(Fact<Drivetrain> first, Fact<Drivetrain> next) {
        return complete(next.value()) && !complete(first.value()) ? next : first;
    }

    private static boolean complete(Drivetrain d) {
        return d.chainrings() != null && d.speeds() != null;
    }

    private static boolean groupsetCompatible(GroupsetInfo a, GroupsetInfo b) {
        if (!a.levelKnown() || !b.levelKnown()) {
            return true;
        }
        return a.levelMax() >= b.levelMin() && b.levelMax() >= a.levelMin();
    }
}
