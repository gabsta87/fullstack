package com.serv.requests;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

/** The 6-digit code received by SMS. */
public record ConfirmPhoneCode(@NotNull @Pattern(regexp = "^\\s*[0-9]{6}\\s*$") String code) { }
