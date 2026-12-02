package com.directory.config;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Settings of the directory. The keys are secrets, given by environment variables; the service refuses
 * to start without {@code DIRECTORY_HASH_KEY}.
 *
 * @param apiKey           optional ({@code DIRECTORY_API_KEY}): the key of the Venus backend, set by hand on both sides.
 *                         Empty: Venus pairs with a one-time code instead (see PairingService)
 * @param hashKey          HMAC key applied to the phone hashes before storage: without it, stored values
 *                         cannot be matched against phone numbers, even with a copy of the database
 * @param negativeMaxScore a rating at or below this score is negative
 * @param minNegativesShown negative ratings of a number are shown only from this many (fewer: hidden, not counted)
 * @param lookupsPerDay    lookups per author per 24 hours (against scraping)
 * @param pairingCodeMinutes validity of a pairing code
 */
@Validated
@ConfigurationProperties(prefix = "directory")
public record DirectoryProperties(
        @Pattern(regexp = "^$|^.{32,}$") String apiKey,
        @NotNull @Size(min = 32) String hashKey,
        @Min(1) @Max(4) int negativeMaxScore,
        @Min(1) @Max(20) int minNegativesShown,
        @Min(1) @Max(10_000) int lookupsPerDay,
        @Min(1) @Max(1440) int pairingCodeMinutes
) {
}
