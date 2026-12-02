package com.directory.config;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Settings of the directory. The two keys are secrets, given by environment variables
 * ({@code DIRECTORY_API_KEY}, {@code DIRECTORY_HASH_KEY}); the service refuses to start without them.
 *
 * @param apiKey           shared with the Venus backend, sent in the {@code X-Directory-Key} header
 * @param hashKey          HMAC key applied to the phone hashes before storage: without it, stored values
 *                         cannot be matched against phone numbers, even with a copy of the database
 * @param negativeMaxScore a rating at or below this score is negative
 * @param minNegativesShown negative ratings of a number are shown only from this many (fewer: hidden, not counted)
 * @param lookupsPerDay    lookups per author per 24 hours (against scraping)
 */
@Validated
@ConfigurationProperties(prefix = "directory")
public record DirectoryProperties(
        @NotNull @Size(min = 32) String apiKey,
        @NotNull @Size(min = 32) String hashKey,
        @Min(1) @Max(4) int negativeMaxScore,
        @Min(1) @Max(20) int minNegativesShown,
        @Min(1) @Max(10_000) int lookupsPerDay
) {
}
