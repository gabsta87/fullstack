package com.serv.dto;

import com.serv.common.DirectoryCategory;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Phone directory data. The first records mirror the directory service's answers (read from it and sent
 * on as they are); the admin ones add the author's account, which only Venus knows.
 */
public final class DirectoryDTO {

    private DirectoryDTO() {}

    /** What an advertiser sees about a number: counts, average, reasons and unsigned reviews. */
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

    public record Review(int score, Set<DirectoryCategory> categories, String comment, Instant date) {}

    /** The advertiser's own rating (also shown when an admin hid it). */
    public record MyRating(int score, Set<DirectoryCategory> categories, String comment, Instant date, boolean hidden) {}

    /** A rating as stored in the directory: the author is a pseudonym, the number an entry id. */
    public record ModerationRating(Long id, Long entryId, String authorRef, int score, Set<DirectoryCategory> categories,
                                   String comment, Instant createdAt, Instant updatedAt,
                                   boolean hidden, String hiddenReason, Instant hiddenAt) {}

    /** average: mean score of every rating matching the filters (all pages), null when none. */
    public record Page<T>(List<T> items, long total, int page, int size, Double average) {}

    /** How the moderation list is grouped: one row per author, or per number. */
    public enum GroupBy { AUTHOR, NUMBER }

    /** Column of the grouped list's order: last change (default), number of ratings, hidden ones, mean score. */
    public enum GroupSort { LAST, RATINGS, HIDDEN, AVERAGE }

    /** Ratings of one author (authorRef) or of one number (entryId): count, hidden count, mean score, last change. */
    public record RatingGroup(String authorRef, Long entryId, long ratings, long hidden, Double average, Instant lastUpdate) {}

    /** A new rating (a number the author had not rated yet) or a change. */
    public record Saved(MyRating rating, boolean created) {}

    // ── Venus side ───────────────────────────────────────────────────────────

    /**
     * Where the advertiser stands.
     *
     * @param available     false while the directory is not set up (address or keys missing)
     * @param accessUntil   end of the current access (initial period or last new rating)
     * @param nextRatingAt  when the next rating may be sent, null if now
     */
    public record Status(boolean available, boolean hasAccess, Instant accessUntil, Instant nextRatingAt,
                         int accessDaysPerRating, int ratingIntervalMinutes) {}

    /** The author of a rating, for the admins. Null when the account was deleted. */
    public record Author(String id, String username, String email, boolean banned, boolean locked) {}

    public record AdminRating(Long id, Long entryId, Author author, int score, Set<DirectoryCategory> categories,
                              String comment, Instant createdAt, Instant updatedAt,
                              boolean hidden, String hiddenReason, Instant hiddenAt) {
        public static AdminRating of(ModerationRating r, Author author) {
            return new AdminRating(r.id(), r.entryId(), author, r.score(), r.categories(), r.comment(),
                    r.createdAt(), r.updatedAt(), r.hidden(), r.hiddenReason(), r.hiddenAt());
        }
    }

    /** A group for the admins: the author's account (null when grouped by number, or deleted) instead of the pseudonym. */
    public record AdminRatingGroup(Author author, Long entryId, long ratings, long hidden, Double average, Instant lastUpdate) {
        public static AdminRatingGroup of(RatingGroup g, Author author) {
            return new AdminRatingGroup(author, g.entryId(), g.ratings(), g.hidden(), g.average(), g.lastUpdate());
        }
    }

    /**
     * Directory settings for the dashboard (never the keys).
     * @param keysConfigured     a server key and an authors' key are available (environment or pairing)
     * @param reachable          the directory answered its health check; null when no address is set
     * @param keyAccepted        the directory answers with our key (true), refuses it (false: pair again), unknown (null)
     * @param keyFromEnvironment DIRECTORY_API_KEY is set: no pairing, no renewal from the dashboard
     * @param pairedAt           when Venus paired with this address (null: not paired)
     * @param keyChangedAt       when the current key was drawn: the pairing or the last renewal (null: not paired)
     * @param httpAllowed        DIRECTORY_ALLOW_HTTP: a local test stack may use an http address
     */
    public record Config(String url, boolean keysConfigured, Boolean reachable, Boolean keyAccepted, boolean keyFromEnvironment,
                         java.time.LocalDateTime pairedAt, java.time.LocalDateTime keyChangedAt,
                         boolean httpAllowed) {}
}
