package com.serv.common;

/**
 * What an advertiser's profile says about their age. Whatever the choice, the profile is published only once an
 * admin certified the age (18 or more) from identity documents.
 */
public enum AgeDisplay {
    /** The age read on the identity document, with the "age certified" badge. */
    REAL,
    /** An age the advertiser chooses (18 to 99), without the badge. */
    CHOSEN,
    /** No age shown (and the profile is left out of age filters). */
    HIDDEN
}
