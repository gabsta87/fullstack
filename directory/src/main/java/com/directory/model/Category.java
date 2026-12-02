package com.directory.model;

/** Reasons that can be attached to a rating of 3 or less (several per rating). */
public enum Category {
    HYGIENE,
    /** Haggling, stinginess */
    NEGOTIATION,
    /** Odd behaviour, compulsive lying */
    ODD_BEHAVIOUR,
    DANGEROUS,
    DRUGS_ALCOHOL,
    THEFT,
    VIOLENCE,
    /** Agreed services not respected, sexual assault */
    AGREEMENT_VIOLATED,
    HARASSMENT,
    /** Requires a comment */
    OTHER
}
