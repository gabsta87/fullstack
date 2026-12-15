package com.serv.common;

import java.util.EnumSet;
import java.util.Set;

/**
 * What an admin may do, besides reading the dashboard (logs, settings, team). Super admins hold every right.
 * Each right is a Spring authority {@code RIGHT_<name>}: SecurityConfig maps the admin routes to them.
 */
public enum AdminRight {
    /** Daily moderation: users, profiles, certifications, reports, comments, support messages, directory ratings. */
    MODERATION,
    /** Staff management: invite admins, change their rights, act on their accounts (never on a super admin). */
    STAFF,
    /** Legal texts: publish a new version. */
    LEGAL,
    /** Site settings: settings values, mail server and SMS provider, directory address and pairing, zones and services. */
    SITE;

    public static final String AUTHORITY_PREFIX = "RIGHT_";

    /** Admins created before the rights existed, and invited admins without an explicit choice. */
    public static Set<AdminRight> defaults() {
        return EnumSet.of(MODERATION);
    }

    public String authority() {
        return AUTHORITY_PREFIX + name();
    }
}
