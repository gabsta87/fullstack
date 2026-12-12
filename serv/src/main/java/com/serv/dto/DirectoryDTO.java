package com.serv.dto;

import com.serv.common.DirectoryCategory;
import com.serv.database.entities.DirectoryRating;
import com.serv.database.entities.VenusUser;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Phone directory data: what advertisers see (never who wrote a rating), and the moderation view of the admins. */
public final class DirectoryDTO {

    private DirectoryDTO() {}

    /**
     * What an advertiser sees about a number: counts, average, reasons and unsigned reviews. Negative ratings are
     * left out entirely (not even counted) while there are fewer than the minimum, against a single false accusation.
     */
    public record LookupResult(
            boolean known,
            int ratings,
            int positive,
            int neutral,
            int negative,
            Double averageScore,
            Map<DirectoryCategory, Integer> categories,
            List<Review> reviews,
            MyRating mine
    ) {}

    public record Review(int score, Set<DirectoryCategory> categories, String comment, Instant date) {
        public static Review of(DirectoryRating r) {
            return new Review(r.getScore(), r.getCategories(), r.getComment(), r.getUpdatedAt());
        }
    }

    /** The advertiser's own rating (also shown when an admin hid it). */
    public record MyRating(int score, Set<DirectoryCategory> categories, String comment, Instant date, boolean hidden) {
        public static MyRating of(DirectoryRating r) {
            return r == null ? null
                    : new MyRating(r.getScore(), r.getCategories(), r.getComment(), r.getUpdatedAt(), r.isHidden());
        }
    }

    /** average: mean score of every rating matching the filters (all pages), null when none. */
    public record Page<T>(List<T> items, long total, int page, int size, Double average) {}

    /** How the moderation list is grouped: one row per author, or per number. */
    public enum GroupBy { AUTHOR, NUMBER }

    /** Column of the grouped list's order: last change (default), number of ratings, hidden ones, mean score. */
    public enum GroupSort { LAST, RATINGS, HIDDEN, AVERAGE }

    /**
     * Where the advertiser stands.
     *
     * @param accessUntil   end of the current access (initial period or last new rating)
     * @param nextRatingAt  when the next rating may be sent, null if now
     */
    public record Status(boolean hasAccess, Instant accessUntil, Instant nextRatingAt,
                         int accessDaysPerRating, int ratingIntervalMinutes) {}

    /** The author of a rating, for the admins. Null when the account was deleted. */
    public record Author(String id, String username, String email, boolean banned, boolean locked) {
        public static Author of(VenusUser user) {
            return user == null ? null : new Author(user.getId().toString(), user.getUsername(),
                    user.getEmail() != null ? user.getEmail().toString() : null, user.isBanned(), user.isLocked());
        }
    }

    public record AdminRating(Long id, Long entryId, String phone, Author author, int score,
                              Set<DirectoryCategory> categories, String comment, Instant createdAt, Instant updatedAt,
                              boolean hidden, String hiddenReason, Instant hiddenAt) {
        public static AdminRating of(DirectoryRating r) {
            return new AdminRating(r.getId(), r.getEntry().getId(), r.getEntry().getPhone(), Author.of(r.getAuthor()),
                    r.getScore(), r.getCategories(), r.getComment(), r.getCreatedAt(), r.getUpdatedAt(),
                    r.isHidden(), r.getHiddenReason(), r.getHiddenAt());
        }
    }

    /**
     * Ratings of one author (author set, entry null; author null too for deleted accounts) or of one number (entry
     * and phone set): how many, how many hidden, their mean score and the last change.
     */
    public record AdminRatingGroup(Author author, Long entryId, String phone, long ratings, long hidden, Double average,
                                   Instant lastUpdate) {}
}
