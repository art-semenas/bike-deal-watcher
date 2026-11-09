package dev.bikemonitor.eval.attribute;

import dev.bikemonitor.eval.component.Brand;
import dev.bikemonitor.eval.component.Drivetrain;
import dev.bikemonitor.eval.component.GroupsetInfo;

import java.util.ArrayList;
import java.util.List;

/**
 * Everything the rules could read from one listing. Every field is a Fact: unknown (null value) is not the
 * same as bad. Filled by AttributeExtractor / BikeAttributesExtractor and read-only afterwards.
 */
public final class BikeAttributes {

    public Fact<BikeType> bikeType = Fact.unknown();
    public Fact<Brand> brand = Fact.unknown();
    public Fact<String> model = Fact.unknown();
    public Fact<Integer> modelYear = Fact.unknown();
    public Fact<Integer> frameSizeCm = Fact.unknown();
    public Fact<String> sizeLabel = Fact.unknown();
    public Fact<HeightRange> riderHeight = Fact.unknown();
    public Fact<Material> frameMaterial = Fact.unknown();
    public Fact<Material> forkMaterial = Fact.unknown();
    public Fact<Drivetrain> drivetrain = Fact.unknown();
    public Fact<GroupsetInfo> groupset = Fact.unknown();
    public Fact<BrakeType> brakes = Fact.unknown();
    public Fact<WheelSize> wheelSize = Fact.unknown();
    public Fact<Boolean> thruAxles = Fact.unknown();
    /** Installed tire width. It is not the frame's maximum clearance. */
    public Fact<Integer> tireWidthMm = Fact.unknown();
    public Fact<Condition> condition = Fact.unknown();
    public Fact<Double> weightKg = Fact.unknown();
    public Fact<Boolean> hasReceipt = Fact.unknown();
    public Fact<Boolean> hasWarranty = Fact.unknown();
    public Fact<Boolean> negotiable = Fact.unknown();
    public Fact<Boolean> deliveryAvailable = Fact.unknown();
    public Fact<Boolean> pedalsIncluded = Fact.unknown();

    public List<String> maintenanceEvidence = new ArrayList<>();
    public List<Signal> signals = new ArrayList<>();
    public List<Contradiction> contradictions = new ArrayList<>();

    public boolean hasSignal(SignalType type) {
        return signals.stream().anyMatch(s -> s.type() == type && !s.negated());
    }
}
