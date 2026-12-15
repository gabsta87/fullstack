package com.serv.common;

/**
 * Settings the admins can change without a redeployment, with their default value and allowed range.
 * Stored by name: never rename a value (the stored row would be ignored and the default used again).
 */
public enum SettingKey {

    /** How long a certification is valid once approved, in months. Applies to certifications approved afterwards. */
    CERTIFICATION_VALIDITY_MONTHS(8, 1, 36),
    /** How many months before its end a certification can be renewed. Must be shorter than the validity. */
    CERTIFICATION_RENEWAL_MONTHS(2, 0, 12),
    /** Storage for photos and videos of a free account, in MB. */
    STORAGE_LIMIT_MB(50, 10, 10_240),
    /** Phone directory: days of access an advertiser gets from their first visit, before having to rate numbers. */
    DIRECTORY_INITIAL_ACCESS_DAYS(7, 0, 365),
    /** Phone directory: days of access opened by each new rating (not added up: counted from the last one). */
    DIRECTORY_ACCESS_DAYS_PER_RATING(5, 1, 60),
    /** Phone directory: minutes an advertiser waits between two ratings. */
    DIRECTORY_RATING_INTERVAL_MINUTES(45, 0, 1_440),
    /**
     * Days an advertiser keeps a public profile after a new version of the worker terms, to accept it
     * (0: hidden at once). Applies to the versions published afterwards.
     */
    TERMS_ACCEPTANCE_DAYS(30, 0, 365),
    /**
     * Test environments only: 1 sends real (paid) SMS, 0 writes their texts to the logs. Needs an SMS provider
     * ({@link ConfigKey#SMS_PROVIDER}). Unknown in production, where the codes must never reach the logs.
     */
    REAL_SMS(1, 0, 1, true),
    /**
     * Test environments only: 1 sends the emails through the mail server saved in the dashboard, 0 through the one
     * of the server's configuration (a catch-all inbox such as the Mailtrap sandbox). Never written to the logs:
     * they hold valid password-reset links.
     */
    REAL_MAIL(0, 0, 1, true);

    private final int defaultValue;
    private final int min;
    private final int max;
    private final boolean testOnly;

    SettingKey(int defaultValue, int min, int max) {
        this(defaultValue, min, max, false);
    }

    SettingKey(int defaultValue, int min, int max, boolean testOnly) {
        this.defaultValue = defaultValue;
        this.min = min;
        this.max = max;
        this.testOnly = testOnly;
    }

    public int defaultValue() { return defaultValue; }
    public int min() { return min; }
    public int max() { return max; }
    /** Only exists where {@code app.test-settings=true} (development, staging), never in production. */
    public boolean testOnly() { return testOnly; }
}
