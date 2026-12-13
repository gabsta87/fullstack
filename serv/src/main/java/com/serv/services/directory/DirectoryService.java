package com.serv.services.directory;

import com.serv.common.DirectoryCategory;
import com.serv.common.InputLimits;
import com.serv.common.PhoneNumbers;
import com.serv.common.SettingKey;
import com.serv.database.entities.Admin;
import com.serv.database.entities.DirectoryAccess;
import com.serv.database.entities.DirectoryPhoneEntry;
import com.serv.database.entities.DirectoryRating;
import com.serv.database.entities.Worker;
import com.serv.database.repositories.DirectoryAccessRepository;
import com.serv.database.repositories.DirectoryPhoneEntryRepository;
import com.serv.database.repositories.DirectoryRatingRepository;
import com.serv.database.repositories.UserRepository;
import com.serv.dto.DirectoryDTO.*;
import com.serv.requests.DirectoryRequests;
import com.serv.services.AbuseProtectionService;
import com.serv.services.AdminAuditService;
import com.serv.services.SettingsService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.JpaSort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Duration;
import java.time.Instant;
import java.util.*;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * The phone directory: advertisers rate the phone numbers of their clients and look a number up before meeting
 * someone.
 * <ul>
 *   <li>One rating per author and number; rating again replaces it, the author can withdraw it.</li>
 *   <li>Positive (4-5), neutral (3) and negative (1-2) ratings. Negative ones are shown only once a number has
 *       {@link #MIN_NEGATIVES_SHOWN} of them (different authors): one person alone cannot brand a number.</li>
 *   <li>Reasons only on ratings of 3 or less; "other" needs a comment. Ratings hidden by an admin are neither
 *       shown nor counted.</li>
 *   <li>Access: from the first visit, the initial period set by the admins; then each new rating (a number not rated
 *       before) opens a few days, counted from that rating (not added up). Ratings, new or changed, are spaced by a
 *       waiting time set by the admins. Rating needs no access: it is how access is earned. Lookups are limited per
 *       day (AbuseProtectionService).</li>
 *   <li>Lookups never say who wrote a rating; the admins see the author's account.</li>
 * </ul>
 * Logs never contain phone numbers or comments: only account, rating and entry ids.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class DirectoryService {

    /** Highest score counted as negative. */
    static final int NEGATIVE_MAX_SCORE = 2;
    /** Negative ratings of a number are shown (and counted) only from this many. */
    static final int MIN_NEGATIVES_SHOWN = 2;
    /** The most advertisers one moderation search matches. */
    static final int SEARCH_AUTHORS_MAX = 100;
    private static final Pattern ENTRY_QUERY = Pattern.compile("#?\\s*(\\d{1,18})");
    /** Placeholder for the "in" list when no author is asked (an empty list is not valid SQL everywhere). */
    private static final List<UUID> NO_AUTHORS = List.of(new UUID(0, 0));

    private final DirectoryAccessRepository accessRepository;
    private final DirectoryPhoneEntryRepository entryRepository;
    private final DirectoryRatingRepository ratingRepository;
    private final UserRepository userRepository;
    private final SettingsService settings;
    private final AbuseProtectionService abuse;
    private final AdminAuditService audit;

    // ── Advertisers ──────────────────────────────────────────────────────────

    /** Also starts the initial access on the advertiser's first visit. */
    @Transactional
    public Status status(Worker worker) {
        return statusOf(accessOf(worker), Instant.now());
    }

    @Transactional
    public LookupResult lookup(Worker worker, String rawPhone) {
        requireUnlocked(worker);
        String phone = phoneOf(rawPhone);
        DirectoryAccess access = accessOf(worker);
        Instant now = Instant.now();
        if (!now.isBefore(accessUntil(access))) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Rate a number to open the directory again.");
        }
        if (!abuse.tryDirectoryLookup(worker.getId())) {
            log.warn("SECURITY directory lookup limit reached by worker {}", worker.getId());
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "Too many lookups today.");
        }
        log.info("DIRECTORY lookup by worker {}", worker.getId());

        Optional<DirectoryPhoneEntry> entry = entryRepository.findByPhone(phone);
        if (entry.isEmpty()) return empty(null);
        List<DirectoryRating> all = ratingRepository.findByEntry(entry.get());
        DirectoryRating mine = all.stream()
                .filter(r -> r.getAuthor() != null && r.getAuthor().getId().equals(worker.getId()))
                .findFirst().orElse(null);
        List<DirectoryRating> visible = all.stream().filter(r -> !r.isHidden()).toList();

        long negatives = visible.stream().filter(r -> r.getScore() <= NEGATIVE_MAX_SCORE).count();
        boolean showNegatives = negatives >= MIN_NEGATIVES_SHOWN;
        List<DirectoryRating> shown = visible.stream()
                .filter(r -> showNegatives || r.getScore() > NEGATIVE_MAX_SCORE)
                .sorted(Comparator.comparing(DirectoryRating::getUpdatedAt).reversed())
                .toList();
        if (shown.isEmpty()) return empty(mine);

        int positive = (int) shown.stream().filter(r -> r.getScore() >= 4).count();
        int negative = (int) shown.stream().filter(r -> r.getScore() <= NEGATIVE_MAX_SCORE).count();
        int neutral = shown.size() - positive - negative;
        double average = shown.stream().mapToInt(DirectoryRating::getScore).average().orElse(0);
        Map<DirectoryCategory, Integer> categories = new EnumMap<>(DirectoryCategory.class);
        shown.forEach(r -> r.getCategories().forEach(c -> categories.merge(c, 1, Integer::sum)));

        return new LookupResult(true, shown.size(), positive, neutral, negative, Math.round(average * 10) / 10.0,
                categories, shown.stream().map(Review::of).toList(), MyRating.of(mine));
    }

    private static LookupResult empty(DirectoryRating mine) {
        return new LookupResult(false, 0, 0, 0, 0, null, Map.of(), List.of(), MyRating.of(mine));
    }

    @Transactional
    public Status rate(Worker worker, DirectoryRequests.Rating request) {
        requireUnlocked(worker);
        String phone = phoneOf(request.phone());
        Set<DirectoryCategory> categories = request.categories() == null ? Set.of() : request.categories();
        String comment = request.comment() == null || request.comment().isBlank() ? null : request.comment().trim();
        if (request.score() >= 4 && !categories.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Reasons are for ratings of 3 or less.");
        }
        if (categories.contains(DirectoryCategory.OTHER) && comment == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "\"Other\" needs a comment.");
        }

        accessOf(worker); // creates the row on a first visit
        DirectoryAccess access = accessRepository.lockByWorkerId(worker.getId()).orElseThrow();
        Instant now = Instant.now();
        Instant next = nextRatingAt(access);
        if (next != null && now.isBefore(next)) {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "Please wait before rating again.");
        }

        DirectoryPhoneEntry entry = entryRepository.findByPhone(phone)
                .orElseGet(() -> entryRepository.save(new DirectoryPhoneEntry(phone)));
        DirectoryRating rating = ratingRepository.findByEntryAndAuthorId(entry, worker.getId())
                .orElseGet(() -> new DirectoryRating(entry, worker));
        boolean created = rating.getId() == null;
        rating.update(request.score(), categories, comment);
        ratingRepository.save(rating);

        access.setLastRatingAt(now);
        if (created) access.setLastPublicationAt(now);
        accessRepository.save(access);
        log.info("DIRECTORY rating {} {} by worker {} on entry {}", rating.getId(), created ? "added" : "changed",
                worker.getId(), entry.getId());
        return statusOf(access, now);
    }

    /** The author withdraws their rating (always allowed). A number left without any rating is forgotten. */
    @Transactional
    public void remove(Worker worker, String rawPhone) {
        requireUnlocked(worker);
        DirectoryPhoneEntry entry = entryRepository.findByPhone(phoneOf(rawPhone))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No rating."));
        DirectoryRating rating = ratingRepository.findByEntryAndAuthorId(entry, worker.getId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No rating."));
        deleteRating(rating);
        log.info("DIRECTORY rating {} withdrawn by worker {}", rating.getId(), worker.getId());
    }

    // ── Admins ───────────────────────────────────────────────────────────────

    /** What the admin filters on: some authors (null: every one) and one number. */
    private record Filter(List<UUID> authorIds, Long entryId) {}

    /**
     * The admin's filters: one account (workerId), one number (entryId), and a search: a phone number (PhoneNumbers: 6 digits
     * or more), "#12" or "12" (an entry), anything else finds the advertisers whose pseudo or e-mail contains it. Empty when nothing can
     * match (unknown number, no advertiser found, two different numbers).
     */
    private Optional<Filter> filter(UUID workerId, Long entryId, String query) {
        List<UUID> authors = workerId == null ? null : List.of(workerId);
        String q = query == null ? "" : query.strip();
        if (q.length() > InputLimits.SEARCH_MAX) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Search too long.");
        }
        if (q.isEmpty()) return Optional.of(new Filter(authors, entryId));

        Optional<String> phone = PhoneNumbers.normalize(q);
        var entryQuery = ENTRY_QUERY.matcher(q);
        Long asked = null;
        if (phone.isPresent()) {
            Optional<DirectoryPhoneEntry> entry = entryRepository.findByPhone(phone.get());
            if (entry.isEmpty()) return Optional.empty();
            asked = entry.get().getId();
        } else if (entryQuery.matches()) {
            asked = Long.parseLong(entryQuery.group(1));
        }
        if (asked != null) {
            if (entryId != null && !entryId.equals(asked)) return Optional.empty();
            return Optional.of(new Filter(authors, asked));
        }

        String pattern = "%" + q.toLowerCase(Locale.ROOT).replace("!", "!!").replace("%", "!%").replace("_", "!_") + "%";
        List<UUID> found = accessRepository.findWorkerIdsByNameOrEmail(pattern, PageRequest.of(0, SEARCH_AUTHORS_MAX));
        if (authors != null) found = found.stream().filter(authors::contains).toList();
        if (found.isEmpty()) return Optional.empty();
        return Optional.of(new Filter(found, entryId));
    }

    private static void checkPage(int page, int size) {
        if (page < 0 || size < 1 || size > InputLimits.DIRECTORY_PAGE_MAX) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid page.");
        }
    }

    /** Ratings with their number and their author's account, newest change first (see filter). */
    @Transactional(readOnly = true)
    public Page<AdminRating> search(UUID workerId, Long entryId, Boolean hidden, String query, int page, int size) {
        checkPage(page, size);
        Optional<Filter> filter = filter(workerId, entryId, query);
        if (filter.isEmpty()) return new Page<>(List.of(), 0, page, size, null);
        boolean anyAuthor = filter.get().authorIds() == null;
        List<UUID> authors = anyAuthor ? NO_AUTHORS : filter.get().authorIds();
        var result = ratingRepository.search(anyAuthor, authors, filter.get().entryId(), hidden, PageRequest.of(page, size));
        return new Page<>(result.getContent().stream().map(AdminRating::of).toList(), result.getTotalElements(), page, size,
                ratingRepository.averageScore(anyAuthor, authors, filter.get().entryId(), hidden));
    }

    /** The ratings grouped by author (with their account) or by number, with the same search, sorted on one column. */
    @Transactional(readOnly = true)
    public Page<AdminRatingGroup> groups(GroupBy by, Boolean hidden, String query, GroupSort sort, boolean descending,
                                         int page, int size) {
        if (by == null) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid grouping.");
        checkPage(page, size);
        Optional<Filter> filter = filter(null, null, query);
        if (filter.isEmpty()) return new Page<>(List.of(), 0, page, size, null);
        boolean anyAuthor = filter.get().authorIds() == null;
        List<UUID> authors = anyAuthor ? NO_AUTHORS : filter.get().authorIds();

        // Sorted on an aggregate, then on the group key so that pages never overlap
        String column = switch (sort == null ? GroupSort.LAST : sort) {
            case LAST -> "max(r.updatedAt)";
            case RATINGS -> "count(r)";
            case HIDDEN -> "sum(case when r.hidden = true then 1 else 0 end)";
            case AVERAGE -> "avg(r.score)";
        };
        Sort order = JpaSort.unsafe(descending ? Sort.Direction.DESC : Sort.Direction.ASC, column)
                .andUnsafe(Sort.Direction.ASC, by == GroupBy.AUTHOR ? "r.author.id" : "r.entry.id");
        PageRequest request = PageRequest.of(page, size, order);

        if (by == GroupBy.AUTHOR) {
            var result = ratingRepository.groupByAuthor(anyAuthor, authors, filter.get().entryId(), hidden, request);
            Set<UUID> ids = result.getContent().stream().map(row -> (UUID) row[0]).filter(Objects::nonNull).collect(Collectors.toSet());
            Map<UUID, Author> accounts = new HashMap<>();
            userRepository.findAllById(ids).forEach(u -> accounts.put(u.getId(), Author.of(u)));
            return new Page<>(result.getContent().stream().map(row -> new AdminRatingGroup(
                    row[0] == null ? null : accounts.get((UUID) row[0]), null, null,
                    count(row[1]), count(row[2]), average(row[3]), (Instant) row[4])).toList(),
                    result.getTotalElements(), page, size, null);
        }
        var result = ratingRepository.groupByNumber(anyAuthor, authors, filter.get().entryId(), hidden, request);
        return new Page<>(result.getContent().stream().map(row -> new AdminRatingGroup(
                null, ((Number) row[0]).longValue(), (String) row[1],
                count(row[2]), count(row[3]), average(row[4]), (Instant) row[5])).toList(),
                result.getTotalElements(), page, size, null);
    }

    private static long count(Object value) {
        return value == null ? 0 : ((Number) value).longValue();
    }

    private static Double average(Object value) {
        return value == null ? null : ((Number) value).doubleValue();
    }

    @Transactional
    public AdminRating hide(Admin admin, long ratingId, String reason) {
        String cleanReason = reason == null || reason.isBlank() ? null : reason.trim();
        DirectoryRating rating = find(ratingId);
        rating.hide(cleanReason);
        ratingRepository.save(rating);
        logModeration(admin, "DIRECTORY_RATING_HIDDEN", rating,
                "Directory rating #" + ratingId + " hidden" + (cleanReason == null ? "" : ": " + cleanReason));
        return AdminRating.of(rating);
    }

    @Transactional
    public AdminRating unhide(Admin admin, long ratingId) {
        DirectoryRating rating = find(ratingId);
        rating.unhide();
        ratingRepository.save(rating);
        logModeration(admin, "DIRECTORY_RATING_SHOWN", rating, "Directory rating #" + ratingId + " shown again");
        return AdminRating.of(rating);
    }

    @Transactional
    public void delete(Admin admin, long ratingId) {
        DirectoryRating rating = find(ratingId);
        logModeration(admin, "DIRECTORY_RATING_DELETED", rating, "Directory rating #" + ratingId + " deleted");
        deleteRating(rating);
    }

    // ── Rules ────────────────────────────────────────────────────────────────

    private Status statusOf(DirectoryAccess access, Instant now) {
        Instant until = accessUntil(access);
        Instant next = nextRatingAt(access);
        return new Status(now.isBefore(until), until, next != null && now.isBefore(next) ? next : null,
                settings.get(SettingKey.DIRECTORY_ACCESS_DAYS_PER_RATING),
                settings.get(SettingKey.DIRECTORY_RATING_INTERVAL_MINUTES));
    }

    /** The later of: end of the initial period, a few days after the last new rating. Never added up. */
    private Instant accessUntil(DirectoryAccess access) {
        Instant initialEnd = access.getFirstUseAt().plus(Duration.ofDays(settings.get(SettingKey.DIRECTORY_INITIAL_ACCESS_DAYS)));
        if (access.getLastPublicationAt() == null) return initialEnd;
        Instant earned = access.getLastPublicationAt().plus(Duration.ofDays(settings.get(SettingKey.DIRECTORY_ACCESS_DAYS_PER_RATING)));
        return earned.isAfter(initialEnd) ? earned : initialEnd;
    }

    private Instant nextRatingAt(DirectoryAccess access) {
        return access.getLastRatingAt() == null ? null
                : access.getLastRatingAt().plus(Duration.ofMinutes(settings.get(SettingKey.DIRECTORY_RATING_INTERVAL_MINUTES)));
    }

    private DirectoryAccess accessOf(Worker worker) {
        return accessRepository.findById(worker.getId()).orElseGet(() -> {
            log.info("DIRECTORY first visit of worker {}", worker.getId());
            return accessRepository.save(new DirectoryAccess(worker.getId(), Instant.now()));
        });
    }

    private static String phoneOf(String raw) {
        return PhoneNumbers.normalize(raw)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid phone number."));
    }

    private static void requireUnlocked(Worker worker) {
        if (worker.isLocked()) throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Account locked.");
    }

    private DirectoryRating find(long ratingId) {
        return ratingRepository.findById(ratingId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Rating not found."));
    }

    private void deleteRating(DirectoryRating rating) {
        DirectoryPhoneEntry entry = rating.getEntry();
        ratingRepository.delete(rating);
        ratingRepository.flush();
        if (ratingRepository.countByEntry(entry) == 0) entryRepository.delete(entry);
    }

    /** The author's account when it still exists, otherwise a snapshot naming the rating (never the number). */
    private void logModeration(Admin admin, String action, DirectoryRating rating, String details) {
        Object target = rating.getAuthor() != null ? rating.getAuthor()
                : Map.of("type", "DIRECTORY_RATING", "ratingId", rating.getId(), "entryId", rating.getEntry().getId());
        audit.log(admin, action, target, details, null);
    }
}
