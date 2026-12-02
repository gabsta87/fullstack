package com.serv.requests;

import com.serv.common.DirectoryCategory;
import com.serv.common.InputLimits;
import jakarta.validation.constraints.*;

import java.util.Set;

/** Phone directory request bodies. Phone numbers never reach Venus: only their hash, computed in the browser. */
public final class DirectoryRequests {

    private DirectoryRequests() {}

    public record PhoneHash(@NotNull @Pattern(regexp = InputLimits.PHONE_HASH_PATTERN) String phoneHash) {}

    public record Rating(
            @NotNull @Pattern(regexp = InputLimits.PHONE_HASH_PATTERN) String phoneHash,
            @NotNull @Min(1) @Max(5) Integer score,
            @Size(max = InputLimits.DIRECTORY_CATEGORIES_MAX) Set<@NotNull DirectoryCategory> categories,
            @Size(max = InputLimits.DIRECTORY_COMMENT_MAX) String comment
    ) {}

    public record Hide(@Size(max = InputLimits.DIRECTORY_HIDE_REASON_MAX) String reason) {}

    /** Empty or null removes the address (the directory is then unavailable). */
    public record Config(@Size(max = InputLimits.DIRECTORY_URL_MAX) String url) {}

    /** Pairing: the directory's address and the one-time code written in its logs. */
    public record Pair(
            @NotBlank @Size(max = InputLimits.DIRECTORY_URL_MAX) String url,
            @NotNull @Size(max = InputLimits.DIRECTORY_PAIRING_CODE_MAX) @Pattern(regexp = InputLimits.DIRECTORY_PAIRING_CODE_PATTERN) String code
    ) {}
}
