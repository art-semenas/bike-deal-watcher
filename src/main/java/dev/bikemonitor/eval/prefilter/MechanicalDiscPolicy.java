package dev.bikemonitor.eval.prefilter;

/** What to do with mechanical disc brakes. Rim brakes are always rejected. */
public enum MechanicalDiscPolicy {
    REJECT, REVIEW, ACCEPT
}
