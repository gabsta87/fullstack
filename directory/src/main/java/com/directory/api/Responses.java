package com.directory.api;

import com.directory.model.Category;
import com.directory.model.Rating;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Response bodies. Lookups never say who wrote a rating; moderation gives the author's pseudonym. */
public final class Responses {

    private Responses() {}

    /**
     * What an advertiser sees about a number. Negative ratings are left out entirely (not even counted)
     * while there are fewer than the configured minimum, to protect against a single false accusation.
     */
    public record LookupResult(
            boolean known,
            int ratings,
            int positive,
            int neutral,
            int negative,
            Double averageScore,
            Map<Category, Integer> categories,
            List<Review> reviews,
            // The caller's own rating of this number, if any (also when hidden by an admin)
            MyRating mine
    ) {}

    public record Review(int score, Set<Category> categories, String comment, Instant date) {
        public static Review of(Rating r) {
            return new Review(r.getScore(), r.getCategories(), r.getComment(), r.getUpdatedAt());
        }
    }

    public record MyRating(int score, Set<Category> categories, String comment, Instant date, boolean hidden) {
        public static MyRating of(Rating r) {
            return r == null ? null
                    : new MyRating(r.getScore(), r.getCategories(), r.getComment(), r.getUpdatedAt(), r.isHidden());
        }
    }

    /** A rating as admins see it: the author's pseudonym and the number's entry id, never the number. */
    public record ModerationRating(Long id, Long entryId, String authorRef, int score, Set<Category> categories,
                                   String comment, Instant createdAt, Instant updatedAt,
                                   boolean hidden, String hiddenReason, Instant hiddenAt) {
        public static ModerationRating of(Rating r) {
            return new ModerationRating(r.getId(), r.getEntry().getId(), r.getAuthorRef(), r.getScore(),
                    r.getCategories(), r.getComment(), r.getCreatedAt(), r.getUpdatedAt(),
                    r.isHidden(), r.getHiddenReason(), r.getHiddenAt());
        }
    }

    /** How the moderation list is grouped: one row per author, or per number. */
    public enum GroupBy { AUTHOR, NUMBER }

    /** Column the grouped list is sorted on: last change (default), number of ratings, hidden ones, mean score. */
    public enum GroupSort { LAST, RATINGS, HIDDEN, AVERAGE }

    /**
     * Ratings of one author (authorRef, entryId null) or of one number (entryId, authorRef null):
     * how many, how many hidden, their mean score and the last change.
     */
    public record RatingGroup(String authorRef, Long entryId, long ratings, long hidden, Double average, Instant lastUpdate) {}

    /** average: mean score of every rating matching the filters (all pages), null when none. */
    public record PageResult<T>(List<T> items, long total, int page, int size, Double average) {}
}
