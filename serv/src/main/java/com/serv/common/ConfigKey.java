package com.serv.common;

import com.serv.database.entities.Email;

import java.util.Arrays;
import java.util.List;
import java.util.function.Predicate;
import java.util.regex.Pattern;

/**
 * Configuration of the site's outside services, changed from the dashboard without a restart. Saved one
 * {@link Group} at a time; until then the server's own configuration (application*.properties) applies.
 * Stored by name: never rename a value.
 */
public enum ConfigKey {

    /** A public host name: no IP address and no bare name (the server must not be pointed at its own network). */
    MAIL_HOST(Group.MAIL, matches("(?=.{4,253}$)([a-z0-9]([a-z0-9-]{0,61}[a-z0-9])?\\.)+[a-z][a-z0-9-]{0,61}[a-z0-9]")),
    /** The usual SMTP submission ports only. */
    MAIL_PORT(Group.MAIL, matches("25|465|587|2465|2525|2587")),
    /** Always encrypted: STARTTLS (587, 2525) or TLS from the start (465). */
    MAIL_SECURITY(Group.MAIL, matches("STARTTLS|SSL")),
    MAIL_USERNAME(Group.MAIL, matches("[^\\p{Cntrl}]{1,254}")),
    MAIL_PASSWORD(Group.MAIL, matches("[^\\p{Cntrl}]{1,500}"), true),
    /** Address the emails are sent from. */
    MAIL_SENDER(Group.MAIL, Email::isValid),

    SMS_PROVIDER(Group.SMS, matches("none|aspsms")),
    /** Sender name shown on the phone: 11 letters or digits at most. */
    SMS_SENDER(Group.SMS, matches("(?=.*[A-Za-z])[A-Za-z0-9 ]{1,11}")),
    ASPSMS_USERKEY(Group.SMS, matches("[A-Za-z0-9]{4,64}")),
    ASPSMS_PASSWORD(Group.SMS, matches("[^\\p{Cntrl}]{1,200}"), true),

    /** Contact address given in the security emails. */
    SUPPORT_EMAIL(Group.SITE, Email::isValid),
    /** New accounts stay locked until the link received by email is opened. */
    EMAIL_VERIFICATION_REQUIRED(Group.SITE, matches("true|false"));

    public enum Group { MAIL, SMS, SITE }

    private final Group group;
    private final Predicate<String> valid;
    private final boolean secret;

    ConfigKey(Group group, Predicate<String> valid) {
        this(group, valid, false);
    }

    ConfigKey(Group group, Predicate<String> valid, boolean secret) {
        this.group = group;
        this.valid = valid;
        this.secret = secret;
    }

    private static Predicate<String> matches(String regex) {
        return Pattern.compile(regex).asMatchPredicate();
    }

    public Group group() { return group; }

    public boolean isValid(String value) { return value != null && valid.test(value); }

    /** Encrypted in the database, never sent back to the dashboard nor written to a log. */
    public boolean secret() { return secret; }

    public static List<ConfigKey> of(Group group) {
        return Arrays.stream(values()).filter(k -> k.group == group).toList();
    }
}
