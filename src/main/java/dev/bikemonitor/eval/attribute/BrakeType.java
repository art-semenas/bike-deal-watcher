package dev.bikemonitor.eval.attribute;

/** FRONT_HYDRAULIC: the ad calls only the front brake hydraulic and says nothing about the rear one. */
public enum BrakeType {
    HYDRAULIC_DISC, MECHANICAL_DISC, MECHANICAL, RIM, DISC_UNSPECIFIED, FRONT_HYDRAULIC
}
