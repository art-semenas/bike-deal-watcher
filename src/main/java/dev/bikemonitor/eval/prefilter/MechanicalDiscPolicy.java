package dev.bikemonitor.eval.prefilter;

/**
 * What to do with mechanical disc brakes and, each in a setting of its own, with hydraulic calipers pulled by a cable
 * (TRP HY/RD) and with a flat handlebar. Rim brakes are always rejected.
 */
public enum MechanicalDiscPolicy {
    REJECT, REVIEW, ACCEPT
}
