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

    /** Countries whose mobile numbers can receive a verification SMS (decided: Switzerland and its neighbours). */
    public static final java.util.Set<String> SMS_REGIONS = java.util.Set.of("CH", "LI", "FR", "DE", "IT", "AT");

    /** Why a stored number (E.164) cannot receive a verification SMS. */
    public enum SmsRefusal { NOT_INTERNATIONAL, COUNTRY, NOT_MOBILE }

    /**
     * Whether this stored number can receive a verification SMS: a mobile number of {@link #SMS_REGIONS}
     * (also against "SMS pumping", robots making a site send SMS to premium numbers abroad).
     */
    public static Optional<SmsRefusal> smsRefusal(String stored) {
        if (stored == null || !stored.startsWith("+")) return Optional.of(SmsRefusal.NOT_INTERNATIONAL);
        try {
            Phonenumber.PhoneNumber number = UTIL.parse(stored, DEFAULT_REGION);
            if (!SMS_REGIONS.contains(UTIL.getRegionCodeForNumber(number))) return Optional.of(SmsRefusal.COUNTRY);
            PhoneNumberUtil.PhoneNumberType type = UTIL.getNumberType(number);
            if (type != PhoneNumberUtil.PhoneNumberType.MOBILE
                    && type != PhoneNumberUtil.PhoneNumberType.FIXED_LINE_OR_MOBILE) {
                return Optional.of(SmsRefusal.NOT_MOBILE);
            }
            return Optional.empty();
        } catch (NumberParseException e) {
            return Optional.of(SmsRefusal.NOT_INTERNATIONAL);
        }
    }

    /** The end of a number, for messages and logs that must not show it ("…67"). */
    public static String masked(String stored) {
        if (stored == null || stored.length() < 2) return "…";
        return "…" + stored.substring(stored.length() - 2);
    }
}
