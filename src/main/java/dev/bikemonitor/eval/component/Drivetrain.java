package dev.bikemonitor.eval.component;

/** chainrings is 1 or 2 (front), speeds is the number of rear gears. Either can be null. */
public record Drivetrain(Integer chainrings, Integer speeds) {

    public String label() {
        if (chainrings != null && speeds != null) {
            return chainrings + "x" + speeds;
        }
        if (speeds != null) {
            return speeds + "-speed";
        }
        return chainrings == null ? null : chainrings + "x";
    }
}
