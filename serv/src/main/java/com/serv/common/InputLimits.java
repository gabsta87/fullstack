package com.serv.common;

/**
 * Single source of truth for the size and format limits applied to user input.
 * Keep the front-end validators in sync with these values.
 */
public final class InputLimits {

    private InputLimits() {}

    public static final int EMAIL_MAX = 254;
    /** BCrypt only uses the first 72 bytes of a password. */
    public static final int PASSWORD_MIN = 8;
    public static final int PASSWORD_MAX_BYTES = 72;
    /** Upper bound for a password typed at login (never hashed beyond 72 bytes anyway). */
    public static final int PASSWORD_INPUT_MAX = 128;

    public static final int USERNAME_MAX = 50;
    /** Pending "notify me when back" alerts per visitor. */
    public static final int AVAILABILITY_ALERTS_MAX = 200;
    public static final int DESCRIPTION_MAX = 5000;
    public static final int SHORT_DESCRIPTION_MAX = 45;
    /** Digits with an optional leading '+', 6 to 20 characters (same rule as the front). */
    public static final String PHONE_PATTERN = "^$|^(?=.{6,20}$)\\+?[0-9]+$";

    public static final int COMMENT_MAX = 2000;
    public static final int REASON_MAX = 1000;
    public static final int NAME_MAX = 100;
    public static final int LEGAL_CONTENT_MAX = 200_000;
    /** Legal text keys: upper-case words, e.g. ADULT_NOTICE. */
    public static final String LEGAL_KEY_PATTERN = "[A-Z][A-Z_]{0,39}";
    /** Site language codes (front data.json keys). */
    public static final String SITE_LANGUAGE_PATTERN = "fr|en|de|es|pt|it|ru|ua|ar";
    /** Highest legal text version accepted in a request (versions start at 1). */
    public static final int LEGAL_VERSION_MAX = 1_000_000;
    public static final int LIST_MAX = 50;

    // Support messages (users -> admins)
    public static final int SUPPORT_SUBJECT_MAX = 150;
    public static final int SUPPORT_MESSAGE_MAX = 4000;
    /** Tickets waiting for an admin at the same time, per user. */
    public static final int SUPPORT_OPEN_TICKETS_MAX = 5;
    /** Messages in one ticket (both sides). */
    public static final int SUPPORT_MESSAGES_PER_TICKET_MAX = 200;
    /** Messages a user can send per hour, new tickets included. */
    public static final int SUPPORT_MESSAGES_PER_HOUR = 20;
    /** Admin search text in the support inbox. */
    public static final int SEARCH_MAX = 100;

    public static final int MAX_CREDIT_DAYS = 3650;

    // Phone directory (same limits as the directory service)
    /** SHA-256 of the normalized phone number, computed in the browser, lower-case hex. */
    public static final String PHONE_HASH_PATTERN = "^[0-9a-f]{64}$";
    public static final int DIRECTORY_COMMENT_MAX = 1000;
    public static final int DIRECTORY_HIDE_REASON_MAX = 500;
    public static final int DIRECTORY_CATEGORIES_MAX = 10;
    public static final int DIRECTORY_PAGE_MAX = 100;
    public static final int DIRECTORY_URL_MAX = 255;
    /** Pairing code of the directory, as typed (dashes, spaces and case do not matter): 12 letters or digits. */
    public static final int DIRECTORY_PAIRING_CODE_MAX = 32;
    public static final String DIRECTORY_PAIRING_CODE_PATTERN = "^[ -]*([A-Za-z0-9][ -]*){12}$";
}
