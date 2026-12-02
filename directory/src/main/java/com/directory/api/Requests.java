package com.directory.api;

import com.directory.model.Category;
import com.directory.model.Rating;
import jakarta.validation.constraints.*;

import java.util.Set;

/** Request bodies. Phone numbers never travel: only their hash, computed in the browser. */
public final class Requests {

    private Requests() {}

    /** SHA-256 of the normalized number, in lower-case hex. */
    public static final String PHONE_HASH = "^[0-9a-f]{64}$";
    /** Pseudonym of the author, computed by Venus (never an account id). */
    public static final String AUTHOR_REF = "^[A-Za-z0-9_-]{16,64}$";

    public record RatingRequest(
            @NotNull @Pattern(regexp = PHONE_HASH) String phoneHash,
            @NotNull @Pattern(regexp = AUTHOR_REF) String authorRef,
            @NotNull @Min(1) @Max(5) Integer score,
            @Size(max = 10) Set<@NotNull Category> categories,
            @Size(max = Rating.COMMENT_MAX) String comment
    ) {}

    public record PhoneAndAuthor(
            @NotNull @Pattern(regexp = PHONE_HASH) String phoneHash,
            @NotNull @Pattern(regexp = AUTHOR_REF) String authorRef
    ) {}

    public record HideRequest(@Size(max = Rating.HIDDEN_REASON_MAX) String reason) {}
}
