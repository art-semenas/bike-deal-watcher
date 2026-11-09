package dev.bikemonitor.eval.attribute;

/** Where a value came from. Everything here is a seller claim, not a verified fact. */
public enum Source {
    DETAILS_TABLE, LIST_PARAMS, TITLE, DESCRIPTION, INFERRED, NONE
}
