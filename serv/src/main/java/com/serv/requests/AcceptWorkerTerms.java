package com.serv.requests;

import com.serv.common.InputLimits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

/**
 * The advertiser accepts the worker terms they were shown: the language and version of that text
 * (the server checks it is still the current one).
 */
public record AcceptWorkerTerms(
        @NotNull @Pattern(regexp = InputLimits.SITE_LANGUAGE_PATTERN) String language,
        @NotNull @Min(1) @Max(InputLimits.LEGAL_VERSION_MAX) Integer version) {
}
