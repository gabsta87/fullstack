package com.directory.service;

import com.directory.api.Requests.RatingRequest;
import com.directory.api.Responses.*;
import com.directory.config.DirectoryProperties;
import com.directory.model.Category;
import com.directory.model.PhoneEntry;
import com.directory.model.Rating;
import com.directory.repository.PhoneEntryRepository;
import com.directory.repository.RatingRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.JpaSort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Clock;
import java.time.Duration;
import java.util.*;

/**
 * Ratings of phone numbers by advertisers.
 * <ul>
 *   <li>One rating per author and number; rating again replaces it.</li>
 *   <li>Positive (4-5), neutral (3) and negative (1-2 by default) ratings. Negative ones are shown only
 *       once a number has enough of them (2 by default, from different authors): one person alone
 *       cannot brand a number.</li>
 *   <li>Reasons (categories) only on ratings of 3 or less; "other" needs a comment.</li>
 *   <li>Ratings hidden by an admin are neither shown nor counted.</li>
 * </ul>
 * Logs never contain phone hashes, pseudonyms or comments: only database ids.
 */
@Slf4j
@Service
public class DirectoryService {

    public static final int MODERATION_PAGE_MAX = 100;

    private final PhoneEntryRepository entryRepository;
    private final RatingRepository ratingRepository;
    private final PhoneKeys phoneKeys;
    private final DirectoryProperties properties;
    private final RateLimiter lookups;

    public DirectoryService(PhoneEntryRepository entryRepository, RatingRepository ratingRepository,
                            PhoneKeys phoneKeys, DirectoryProperties properties) {
        this.entryRepository = entryRepository;
        this.ratingRepository = ratingRepository;
        this.phoneKeys = phoneKeys;
        this.properties = properties;
        this.lookups = new RateLimiter(properties.lookupsPerDay(), Duration.ofDays(1), Clock.systemUTC());
    }

    // ── Advertisers (through Venus) ─────────────────────────────────────────

    /** A saved rating, and whether it is a new one (a number this author had not rated yet). */
    public record Saved(MyRating rating, boolean created) {}

    @Transactional
    public Saved rate(RatingRequest request) {
        Set<Category> categories = request.categories() == null ? Set.of() : request.categories();
        String comment = request.comment() == null || request.comment().isBlank() ? null : request.comment().trim();
        if (request.score() >= 4 && !categories.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Reasons are for ratings of 3 or less");
        }
        if (categories.contains(Category.OTHER) && comment == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "\"Other\" needs a comment");
        }

        String key = phoneKeys.keyOf(request.phoneHash());
        PhoneEntry entry = entryRepository.findByPhoneKey(key).orElseGet(() -> entryRepository.save(new PhoneEntry(key)));
        Rating rating = ratingRepository.findByEntryAndAuthorRef(entry, request.authorRef())
                .orElseGet(() -> new Rating(entry, request.authorRef()));
        boolean isNew = rating.getId() == null;
        rating.update(request.score(), categories, comment);
        ratingRepository.save(rating);

        log.info("Rating {} {} on entry {}", rating.getId(), isNew ? "created" : "updated", entry.getId());
        return new Saved(MyRating.of(rating), isNew);
    }

    /** The author withdraws their rating. A number left without any rating is forgotten. */
    @Transactional
    public void remove(String phoneHash, String authorRef) {
        PhoneEntry entry = entryRepository.findByPhoneKey(phoneKeys.keyOf(phoneHash))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No rating"));
        Rating rating = ratingRepository.findByEntryAndAuthorRef(entry, authorRef)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No rating"));
        deleteRating(rating);
        log.info("Rating {} removed by its author", rating.getId());
    }

    @Transactional(readOnly = true)
    public LookupResult lookup(String phoneHash, String authorRef) {
        if (!lookups.tryAcquire(authorRef)) {
            log.warn("SECURITY lookup limit reached by an author ({} per day)", properties.lookupsPerDay());
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "Too many lookups today");
        }
        Optional<PhoneEntry> entry = entryRepository.findByPhoneKey(phoneKeys.keyOf(phoneHash));
        if (entry.isEmpty()) return empty(null);

        List<Rating> all = ratingRepository.findByEntry(entry.get());
        Rating mine = all.stream().filter(r -> r.getAuthorRef().equals(authorRef)).findFirst().orElse(null);
        List<Rating> visible = all.stream().filter(r -> !r.isHidden()).toList();

        int negativeMax = properties.negativeMaxScore();
        long negatives = visible.stream().filter(r -> r.getScore() <= negativeMax).count();
        boolean showNegatives = negatives >= properties.minNegativesShown();
        List<Rating> shown = visible.stream()
                .filter(r -> showNegatives || r.getScore() > negativeMax)
                .sorted(Comparator.comparing(Rating::getUpdatedAt).reversed())
                .toList();
        if (shown.isEmpty()) return empty(mine);

        int positive = (int) shown.stream().filter(r -> r.getScore() >= 4).count();
        int negative = (int) shown.stream().filter(r -> r.getScore() <= negativeMax).count();
        int neutral = shown.size() - positive - negative;
        double average = shown.stream().mapToInt(Rating::getScore).average().orElse(0);

        Map<Category, Integer> categories = new EnumMap<>(Category.class);
        shown.forEach(r -> r.getCategories().forEach(c -> categories.merge(c, 1, Integer::sum)));

        return new LookupResult(true, shown.size(), positive, neutral, negative,
                Math.round(average * 10) / 10.0, categories,
                shown.stream().map(Review::of).toList(), MyRating.of(mine));
    }

    private static LookupResult empty(Rating mine) {
        return new LookupResult(false, 0, 0, 0, 0, null, Map.of(), List.of(), MyRating.of(mine));
    }

    // ── Moderation (admins, through Venus) ──────────────────────────────────

    /**
     * Newest change first. Every filter is optional: some authors' ratings (none given: every author), one number's,
     * hidden or not.
     */
    @Transactional(readOnly = true)
    public PageResult<ModerationRating> search(List<String> authorRefs, Long entryId, Boolean hidden, int page, int size) {
        checkPage(page, size);
        boolean anyAuthor = anyAuthor(authorRefs);
        List<String> refs = anyAuthor ? NO_REFS : authorRefs;
        Page<Rating> result = ratingRepository.search(anyAuthor, refs, entryId, hidden, PageRequest.of(page, size));
        return new PageResult<>(result.getContent().stream().map(ModerationRating::of).toList(),
                result.getTotalElements(), page, size, ratingRepository.averageScore(anyAuthor, refs, entryId, hidden));
    }

    /** The moderation list grouped by author or by number, with the same filters, sorted on one column. */
    @Transactional(readOnly = true)
    public PageResult<RatingGroup> groups(GroupBy by, Boolean hidden, List<String> authorRefs, Long entryId,
                                          GroupSort sort, boolean descending, int page, int size) {
        if (by == null) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid grouping");
        checkPage(page, size);
        boolean anyAuthor = anyAuthor(authorRefs);
        List<String> refs = anyAuthor ? NO_REFS : authorRefs;
        // Sorted on an aggregate, then on the group key so that pages never overlap
        String column = switch (sort == null ? GroupSort.LAST : sort) {
            case LAST -> "max(r.updatedAt)";
            case RATINGS -> "count(r)";
            case HIDDEN -> "sum(case when r.hidden = true then 1 else 0 end)";
            case AVERAGE -> "avg(r.score)";
        };
        Sort order = JpaSort.unsafe(descending ? Sort.Direction.DESC : Sort.Direction.ASC, column)
                .andUnsafe(Sort.Direction.ASC, by == GroupBy.AUTHOR ? "r.authorRef" : "r.entry.id");
        PageRequest request = PageRequest.of(page, size, order);
        Page<Object[]> result = by == GroupBy.AUTHOR
                ? ratingRepository.groupByAuthor(anyAuthor, refs, entryId, hidden, request)
                : ratingRepository.groupByNumber(anyAuthor, refs, entryId, hidden, request);
        List<RatingGroup> items = result.getContent().stream().map(row -> new RatingGroup(
                by == GroupBy.AUTHOR ? (String) row[0] : null,
                by == GroupBy.NUMBER ? ((Number) row[0]).longValue() : null,
                ((Number) row[1]).longValue(),
                row[2] == null ? 0 : ((Number) row[2]).longValue(),
                row[3] == null ? null : ((Number) row[3]).doubleValue(),
                (java.time.Instant) row[4])).toList();
        return new PageResult<>(items, result.getTotalElements(), page, size, null);
    }

    /** Placeholder for the "in" list when no author is asked (an empty list is not valid SQL everywhere). */
    private static final List<String> NO_REFS = List.of("");
    /** The most authors one search may name (Venus sends the accounts matching a name or an e-mail). */
    static final int MAX_AUTHOR_REFS = 100;

    private static boolean anyAuthor(List<String> authorRefs) {
        if (authorRefs == null || authorRefs.isEmpty()) return true;
        if (authorRefs.size() > MAX_AUTHOR_REFS) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Too many authors");
        return false;
    }

    private static void checkPage(int page, int size) {
        if (page < 0 || size < 1 || size > MODERATION_PAGE_MAX) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid page");
        }
    }

    @Transactional
    public ModerationRating hide(Long ratingId, String reason) {
        Rating rating = find(ratingId);
        rating.hide(reason == null || reason.isBlank() ? null : reason.trim());
        log.info("MODERATION rating {} hidden", ratingId);
        return ModerationRating.of(ratingRepository.save(rating));
    }

    @Transactional
    public ModerationRating unhide(Long ratingId) {
        Rating rating = find(ratingId);
        rating.unhide();
        log.info("MODERATION rating {} shown again", ratingId);
        return ModerationRating.of(ratingRepository.save(rating));
    }

    @Transactional
    public void delete(Long ratingId) {
        deleteRating(find(ratingId));
        log.info("MODERATION rating {} deleted", ratingId);
    }

    private Rating find(Long ratingId) {
        return ratingRepository.findById(ratingId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Rating not found"));
    }

    private void deleteRating(Rating rating) {
        PhoneEntry entry = rating.getEntry();
        ratingRepository.delete(rating);
        ratingRepository.flush();
        if (ratingRepository.countByEntry(entry) == 0) entryRepository.delete(entry);
    }
}
