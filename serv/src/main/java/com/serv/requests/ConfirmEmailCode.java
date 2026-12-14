package com.serv.requests;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

/** The 6-digit code received at the new address. */
public record ConfirmEmailCode(@NotNull @Pattern(regexp = "^\\s*[0-9]{6}\\s*$") String code) { }
