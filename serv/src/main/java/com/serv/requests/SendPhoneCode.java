package com.serv.requests;

import com.serv.common.InputLimits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** A number to confirm by SMS (typed form, read like the profile's) and the language of the SMS text. */
public record SendPhoneCode(
        @NotBlank @Size(max = InputLimits.DIRECTORY_PHONE_INPUT_MAX) String phone,
        @Pattern(regexp = "^[a-z]{2}$") String language
) { }
