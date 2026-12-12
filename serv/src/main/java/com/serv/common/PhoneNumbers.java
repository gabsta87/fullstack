package com.serv.common;

import com.google.i18n.phonenumbers.NumberParseException;
import com.google.i18n.phonenumbers.PhoneNumberUtil;
import com.google.i18n.phonenumbers.Phonenumber;

import java.util.Optional;

/**
 * Phone numbers of the directory, as stored: their E.164 form ("+41791234567"), so that every way of typing the
 * same number gives the same entry. Numbers typed without an international prefix are read as Swiss numbers (same
 * default as the front). Any country is accepted.
 */
public final class PhoneNumbers {

    public static final String DEFAULT_REGION = "CH";

    private static final PhoneNumberUtil UTIL = PhoneNumberUtil.getInstance();

    private PhoneNumbers() {}

    /** The E.164 form of a valid number; empty for anything else (too long, not a number, not a valid number). */
    public static Optional<String> toE164(String input) {
        if (input == null || input.isBlank() || input.length() > InputLimits.DIRECTORY_PHONE_INPUT_MAX) return Optional.empty();
        try {
            Phonenumber.PhoneNumber number = UTIL.parse(input.strip(), DEFAULT_REGION);
            if (!UTIL.isValidNumber(number)) return Optional.empty();
            return Optional.of(UTIL.format(number, PhoneNumberUtil.PhoneNumberFormat.E164));
        } catch (NumberParseException e) {
            return Optional.empty();
        }
    }
}
