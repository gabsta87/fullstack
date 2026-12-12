package com.serv.requests;

import com.serv.common.DirectoryCategory;
import com.serv.common.InputLimits;
import jakarta.validation.constraints.*;

import java.util.Set;

/**
 * Phone directory request bodies. Numbers travel in bodies, never in URLs (which end up in logs); they are checked
 * and put in E.164 form by PhoneNumbers (an invalid number: 400).
 */
public final class DirectoryRequests {

    private DirectoryRequests() {}

    public record Phone(@NotBlank @Size(max = InputLimits.DIRECTORY_PHONE_INPUT_MAX) String phone) {}

    public record Rating(
            @NotBlank @Size(max = InputLimits.DIRECTORY_PHONE_INPUT_MAX) String phone,
            @NotNull @Min(1) @Max(5) Integer score,
            @Size(max = InputLimits.DIRECTORY_CATEGORIES_MAX) Set<@NotNull DirectoryCategory> categories,
            @Size(max = InputLimits.DIRECTORY_COMMENT_MAX) String comment
    ) {}

    public record Hide(@Size(max = InputLimits.DIRECTORY_HIDE_REASON_MAX) String reason) {}
}
