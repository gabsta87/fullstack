package com.serv.common;

import com.google.i18n.phonenumbers.NumberParseException;
import com.google.i18n.phonenumbers.PhoneNumberUtil;
import com.google.i18n.phonenumbers.Phonenumber;

import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Phone numbers as stored (directory entries, advertisers' numbers), so that every way of typing the same number
 * gives the same value (same rules as front/.../utils/phone.ts):
 * <ul>
 *   <li>with an international prefix ("+33 6…", "0033 6…"): any country, must be a valid number, E.164 form
 *       ("+33612345678");</li>
 *   <li>without a prefix and valid as a Swiss number ("079 123 45 67"): Swiss, E.164 form ("+41791234567");</li>
 *   <li>without a prefix and not Swiss: the country cannot be told (the same digits are valid in many countries),
 *       so the number is kept as typed, digits only ("06 12 34 56 78" gives "0612345678").</li>
 * </ul>
 * Stored forms never clash: E.164 starts with "+", the others are digits only.
 */
public final class PhoneNumbers {

    public static final String DEFAULT_REGION = "CH";
    /** Digits of a number kept without a country (E.164 allows 15 at most). */
    public static final int NATIONAL_DIGITS_MIN = 6;
    public static final int NATIONAL_DIGITS_MAX = 15;

    /** What may be typed: an optional "+", then digits and the usual separators. */
    private static final Pattern TYPED = Pattern.compile("^\\+?[0-9 .\\-/()]+$");
    private static final PhoneNumberUtil UTIL = PhoneNumberUtil.getInstance();

    private PhoneNumbers() {}

    /** The stored form of a number (see the class doc); empty when it cannot be a phone number. */
    public static Optional<String> normalize(String input) {
        if (input == null || input.length() > InputLimits.DIRECTORY_PHONE_INPUT_MAX) return Optional.empty();
        String typed = input.strip();
        if (typed.isEmpty() || !TYPED.matcher(typed).matches()) return Optional.empty();
        String digits = typed.replaceAll("[^0-9]", "");
        boolean international = typed.startsWith("+") || digits.startsWith("00");

        Optional<String> parsed = e164(typed);
        if (international || parsed.isPresent()) return parsed;
        if (digits.length() < NATIONAL_DIGITS_MIN || digits.length() > NATIONAL_DIGITS_MAX) return Optional.empty();
        return Optional.of(digits);
    }

    /** E.164 form of a valid number, read as Swiss when it has no international prefix. */
    private static Optional<String> e164(String typed) {
        try {
            Phonenumber.PhoneNumber number = UTIL.parse(typed, DEFAULT_REGION);
            if (!UTIL.isValidNumber(number)) return Optional.empty();
            return Optional.of(UTIL.format(number, PhoneNumberUtil.PhoneNumberFormat.E164));
        } catch (NumberParseException e) {
            return Optional.empty();
        }
    }
}
