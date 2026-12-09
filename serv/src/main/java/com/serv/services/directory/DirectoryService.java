package com.serv.services.directory;

import com.serv.common.DirectoryCategory;
import com.serv.common.InputLimits;
import com.serv.common.SettingKey;
import com.serv.database.entities.*;
import com.serv.database.repositories.DirectoryAccessRepository;
import com.serv.database.repositories.DirectoryConfigRepository;
import com.serv.database.repositories.UserRepository;
import com.serv.dto.DirectoryDTO.*;
import com.serv.requests.DirectoryRequests;
import com.serv.services.AdminAuditService;
import com.serv.services.SettingsService;
import com.serv.services.SseStreamService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.net.URI;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Venus side of the phone directory: who may use it and when, and the link between the advertisers'
 * accounts and their pseudonyms there.
 * <ul>
 *   <li>Access: from the first visit, the initial period set by the admins; then each new rating (a number
 *       not rated before) opens a few days, counted from that rating (not added up).</li>
 *   <li>Ratings, new or changed, are spaced by a waiting time set by the admins. Rating needs no access:
 *       it is how access is earned. Withdrawing one's rating is always allowed.</li>
 *   <li>Authors are sent as a pseudonym (keyed hash of the account id): the directory never sees an
 *       account; the admins see who wrote what through Venus.</li>
 * </ul>
 * Logs never contain phone hashes, pseudonyms or comments: only account ids.
 */
@Slf4j
@Service
public class DirectoryService {

    static final String CONFIG_UPDATED_EVENT = "SETTINGS_UPDATED";

    private final DirectoryClient client;
    private final DirectoryAccessRepository accessRepository;
    private final DirectoryConfigRepository configRepository;
    private final UserRepository userRepository;
    private final SettingsService settings;
    private final AdminAuditService audit;
    private final SseStreamService sse;
    private final DirectoryKeys keys;
    private final boolean allowHttp;

    public DirectoryService(DirectoryClient client, DirectoryAccessRepository accessRepository,
                            DirectoryConfigRepository configRepository, UserRepository userRepository,
                            SettingsService settings, AdminAuditService audit, SseStreamService sse,
                            DirectoryKeys keys, @Value("${app.directory.allow-http:false}") boolean allowHttp) {
        this.client = client;
        this.accessRepository = accessRepository;
        this.configRepository = configRepository;
        this.userRepository = userRepository;
        this.settings = settings;
        this.audit = audit;
        this.sse = sse;
        this.keys = keys;
        this.allowHttp = allowHttp;
    }

    // ── Advertisers ──────────────────────────────────────────────────────────

    /** Also starts the initial access on the advertiser's first visit. */
    @Transactional
    public Status status(Worker worker) {
        if (!isAvailable()) {
            return new Status(false, false, null, null,
                    settings.get(SettingKey.DIRECTORY_ACCESS_DAYS_PER_RATING),
                    settings.get(SettingKey.DIRECTORY_RATING_INTERVAL_MINUTES));
        }
        return statusOf(accessOf(worker), Instant.now());
    }

    @Transactional
    public LookupResult lookup(Worker worker, String phoneHash) {
        String url = requireAvailable(worker);
        DirectoryAccess access = accessOf(worker);
        Instant now = Instant.now();
        if (!now.isBefore(accessUntil(access))) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Rate a number to open the directory again.");
        }
        log.info("DIRECTORY lookup by worker {}", worker.getId());
        return client.lookup(url, phoneHash, access.getAuthorRef());
    }

    @Transactional
    public Status rate(Worker worker, DirectoryRequests.Rating request) {
        String url = requireAvailable(worker);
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

        Saved saved = client.rate(url, request.phoneHash(), access.getAuthorRef(), request.score(), categories, comment);
        access.setLastRatingAt(now);
        if (saved.created()) access.setLastPublicationAt(now);
        accessRepository.save(access);
        log.info("DIRECTORY rating {} by worker {}", saved.created() ? "added" : "changed", worker.getId());
        return statusOf(access, now);
    }

    @Transactional
    public void remove(Worker worker, String phoneHash) {
        String url = requireAvailable(worker);
        client.remove(url, phoneHash, accessOf(worker).getAuthorRef());
        log.info("DIRECTORY rating withdrawn by worker {}", worker.getId());
    }

    // ── Admins ───────────────────────────────────────────────────────────────

    /** What the admin filters on, for the directory: some authors (null: every one) and one number. */
    private record Filter(List<String> authorRefs, Long entryId) {}

    /** The most advertisers one search sends to the directory (the directory refuses more). */
    static final int SEARCH_AUTHORS_MAX = 100;
    private static final java.util.regex.Pattern NUMBER_QUERY = java.util.regex.Pattern.compile("#?\\s*(\\d{1,18})");

    /**
     * The admin's filters: one account (workerId), one number (entryId), and a search — "#12" or "12" is a number,
     * anything else finds the advertisers whose pseudo or e-mail contains it. Empty when nothing can match (an
     * account that never used the directory, no advertiser found, two different numbers): the directory is not asked.
     */
    private Optional<Filter> filter(UUID workerId, Long entryId, String query) {
        List<String> refs = null;
        if (workerId != null) {
            Optional<DirectoryAccess> access = accessRepository.findById(workerId);
            if (access.isEmpty()) return Optional.empty(); // never used the directory
            refs = List.of(access.get().getAuthorRef());
        }
        String q = query == null ? "" : query.strip();
        if (q.length() > InputLimits.SEARCH_MAX) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Search too long.");
        }
        if (!q.isEmpty()) {
            var number = NUMBER_QUERY.matcher(q);
            if (number.matches()) {
                long asked = Long.parseLong(number.group(1));
                if (entryId != null && entryId != asked) return Optional.empty();
                entryId = asked;
            } else {
                String pattern = "%" + q.toLowerCase(Locale.ROOT)
                        .replace("!", "!!").replace("%", "!%").replace("_", "!_") + "%";
                List<String> found = accessRepository.findAuthorRefsByNameOrEmail(pattern,
                        org.springframework.data.domain.PageRequest.of(0, SEARCH_AUTHORS_MAX));
                if (refs != null) found = found.stream().filter(refs::contains).toList();
                if (found.isEmpty()) return Optional.empty();
                refs = found;
            }
        }
        return Optional.of(new Filter(refs, entryId));
    }

    private static void checkPage(int page, int size) {
        if (page < 0 || size < 1 || size > InputLimits.DIRECTORY_PAGE_MAX) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid page.");
        }
    }

    /**
     * Ratings with their author's account. Filters: one author (account id), one number (entry id), hidden, and a
     * search (see filter).
     */
    @Transactional(readOnly = true)
    public Page<AdminRating> search(UUID workerId, Long entryId, Boolean hidden, String query, int page, int size) {
        checkPage(page, size);
        String url = requireUrl();
        Optional<Filter> filter = filter(workerId, entryId, query);
        if (filter.isEmpty()) return new Page<>(List.of(), 0, page, size, null);
        Page<ModerationRating> result = client.search(url, filter.get().authorRefs(), filter.get().entryId(), hidden, page, size);
        Map<String, Author> authors = authorsOf(result.items().stream().map(ModerationRating::authorRef).toList());
        return new Page<>(result.items().stream().map(r -> AdminRating.of(r, authors.get(r.authorRef()))).toList(),
                result.total(), result.page(), result.size(), result.average());
    }

    /** The ratings grouped by author (with their account) or by number, with the same search, sorted on one column. */
    @Transactional(readOnly = true)
    public Page<AdminRatingGroup> groups(GroupBy by, Boolean hidden, String query, GroupSort sort, boolean descending,
                                         int page, int size) {
        if (by == null) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid grouping.");
        checkPage(page, size);
        String url = requireUrl();
        Optional<Filter> filter = filter(null, null, query);
        if (filter.isEmpty()) return new Page<>(List.of(), 0, page, size, null);
        Page<RatingGroup> result = client.groups(url, by, filter.get().authorRefs(), filter.get().entryId(), hidden,
                sort == null ? GroupSort.LAST : sort, descending, page, size);
        Map<String, Author> authors = authorsOf(result.items().stream().map(RatingGroup::authorRef).filter(Objects::nonNull).toList());
        return new Page<>(result.items().stream()
                .map(g -> AdminRatingGroup.of(g, g.authorRef() == null ? null : authors.get(g.authorRef()))).toList(),
                result.total(), result.page(), result.size(), null);
    }

    @Transactional
    public AdminRating hide(Admin admin, long ratingId, String reason) {
        String cleanReason = reason == null || reason.isBlank() ? null : reason.trim();
        ModerationRating rating = client.hide(requireUrl(), ratingId, cleanReason);
        Author author = authorsOf(List.of(rating.authorRef())).get(rating.authorRef());
        logModeration(admin, "DIRECTORY_RATING_HIDDEN", ratingId, author,
                "Directory rating #" + ratingId + " hidden" + (cleanReason == null ? "" : ": " + cleanReason));
        return AdminRating.of(rating, author);
    }

    @Transactional
    public AdminRating unhide(Admin admin, long ratingId) {
        ModerationRating rating = client.unhide(requireUrl(), ratingId);
        Author author = authorsOf(List.of(rating.authorRef())).get(rating.authorRef());
        logModeration(admin, "DIRECTORY_RATING_SHOWN", ratingId, author, "Directory rating #" + ratingId + " shown again");
        return AdminRating.of(rating, author);
    }

    @Transactional
    public void delete(Admin admin, long ratingId) {
        client.delete(requireUrl(), ratingId);
        logModeration(admin, "DIRECTORY_RATING_DELETED", ratingId, null, "Directory rating #" + ratingId + " deleted");
    }

    @Transactional(readOnly = true)
    public Config config() {
        Optional<DirectoryConfig> stored = configRepository.findById(DirectoryConfig.SINGLE_ROW_ID);
        String url = stored.map(DirectoryConfig::getUrl).orElse(null);
        LocalDateTime pairedAt = keys.apiKeyFromEnvironment() ? null : stored.map(DirectoryConfig::getPairedAt).orElse(null);
        // Rows paired before keyChangedAt existed: pairedAt was moved forward by each renewal
        LocalDateTime keyChangedAt = pairedAt == null ? null : stored.map(DirectoryConfig::getKeyChangedAt).orElse(pairedAt);
        Boolean reachable = url == null ? null : client.isHealthy(url);
        Boolean keyAccepted = Boolean.TRUE.equals(reachable) ? client.keyAccepted(url) : null;
        return new Config(url, client.hasKey() && hasAuthorKey(), reachable, keyAccepted,
                keys.apiKeyFromEnvironment(), pairedAt, keyChangedAt, allowHttp);
    }

    /**
     * Admins. Pairs with the directory at this address: the code is the one written in its logs,
     * the key is drawn here and stored once the directory accepted it (never logged nor returned).
     */
    @Transactional
    public Config pair(Admin admin, String rawUrl, String code) {
        String url = normalizeUrl(rawUrl, allowHttp);
        if (url == null) throw invalidUrl();
        if (keys.apiKeyFromEnvironment()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "The key is set by DIRECTORY_API_KEY: no pairing.");
        }
        String key = DirectoryKeys.newKey();
        client.pair(url, code, key);

        DirectoryConfig config = configRepository.findById(DirectoryConfig.SINGLE_ROW_ID).orElseGet(DirectoryConfig::new);
        String previous = config.getUrl();
        config.setUrl(url);
        config.setApiKey(key);
        config.setPairedAt(LocalDateTime.now());
        config.setKeyChangedAt(config.getPairedAt());
        config.setUpdatedAt(config.getPairedAt());
        config.setUpdatedBy(admin.getId());
        ensureAuthorKey(config);
        configRepository.save(config);
        audit.log(admin, "DIRECTORY_PAIRED", Map.of("type", "DIRECTORY", "url", url),
                "Paired with the directory " + url + (Objects.equals(previous, url) ? "" : " (was " + previous + ")"), null);
        sse.broadcastAdminEvent(CONFIG_UPDATED_EVENT, "");
        return config();
    }

    /** Admins: a new key replaces the paired one (the current one authenticates the change). */
    @Transactional
    public Config renewKey(Admin admin) {
        DirectoryConfig config = configRepository.findById(DirectoryConfig.SINGLE_ROW_ID).orElse(null);
        if (keys.apiKeyFromEnvironment() || config == null || config.getUrl() == null || config.getApiKey() == null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "No paired directory.");
        }
        String key = DirectoryKeys.newKey();
        client.changeKey(config.getUrl(), key);
        config.setApiKey(key);
        config.setKeyChangedAt(LocalDateTime.now());
        config.setUpdatedAt(config.getKeyChangedAt());
        config.setUpdatedBy(admin.getId());
        configRepository.save(config);
        audit.log(admin, "DIRECTORY_KEY_RENEWED", Map.of("type", "DIRECTORY", "url", config.getUrl()),
                "Directory key renewed", null);
        sse.broadcastAdminEvent(CONFIG_UPDATED_EVENT, "");
        return config();
    }

    /**
     * Admins. Empty removes the address. A new address drops the paired key (it is never sent to another
     * server): that directory must be paired. With DIRECTORY_API_KEY set, that fixed key would follow the
     * address to any server: only super admins may change it then.
     */
    @Transactional
    public Config updateConfig(Admin admin, String rawUrl) {
        String url = normalizeUrl(rawUrl, allowHttp);
        DirectoryConfig config = configRepository.findById(DirectoryConfig.SINGLE_ROW_ID).orElseGet(DirectoryConfig::new);
        String previous = config.getUrl();
        if (!Objects.equals(previous, url)) {
            if (keys.apiKeyFromEnvironment() && !admin.isSuperAdmin()) {
                log.warn("SECURITY admin {} tried to change the directory address while DIRECTORY_API_KEY is set", admin.getId());
                throw new ResponseStatusException(HttpStatus.FORBIDDEN, "The address is fixed while DIRECTORY_API_KEY is set.");
            }
            config.setUrl(url);
            config.setApiKey(null);
            config.setPairedAt(null);
            config.setKeyChangedAt(null);
            if (url != null) ensureAuthorKey(config);
            config.setUpdatedAt(LocalDateTime.now());
            config.setUpdatedBy(admin.getId());
            configRepository.save(config);
            Map<String, Object> change = new LinkedHashMap<>();
            change.put("from", previous);
            change.put("to", url);
            audit.log(admin, "DIRECTORY_URL_UPDATED", Map.of("type", "DIRECTORY", "changes", Map.of("DIRECTORY_URL", change)),
                    "Directory address: " + previous + " -> " + url, null);
            sse.broadcastAdminEvent(CONFIG_UPDATED_EVENT, "");
        }
        return config();
    }

    // ── Rules ────────────────────────────────────────────────────────────────

    private Status statusOf(DirectoryAccess access, Instant now) {
        Instant until = accessUntil(access);
        Instant next = nextRatingAt(access);
        return new Status(true, now.isBefore(until), until, next != null && now.isBefore(next) ? next : null,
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
            return accessRepository.save(new DirectoryAccess(worker.getId(), authorRefOf(worker.getId()), Instant.now()));
        });
    }

    /** Pseudonym of an account in the directory: HMAC-SHA256 of its id with a key only Venus has. */
    String authorRefOf(UUID accountId) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(keys.authorKey().getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            byte[] digest = mac.doFinal(accountId.toString().getBytes(StandardCharsets.UTF_8));
            return Base64.getUrlEncoder().withoutPadding().encodeToString(digest);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("HmacSHA256 unavailable", e);
        }
    }

    private Map<String, Author> authorsOf(Collection<String> authorRefs) {
        Set<String> refs = authorRefs.stream().filter(Objects::nonNull).collect(Collectors.toSet());
        if (refs.isEmpty()) return Map.of();
        Map<UUID, String> refByAccount = accessRepository.findByAuthorRefIn(refs).stream()
                .collect(Collectors.toMap(DirectoryAccess::getWorkerId, DirectoryAccess::getAuthorRef));
        Map<String, Author> authors = new HashMap<>();
        userRepository.findAllById(refByAccount.keySet()).forEach(user -> authors.put(refByAccount.get(user.getId()),
                new Author(user.getId().toString(), user.getUsername(),
                        user.getEmail() != null ? user.getEmail().toString() : null, user.isBanned(), user.isLocked())));
        return authors;
    }

    private void logModeration(Admin admin, String action, long ratingId, Author author, String details) {
        // The author's account when it still exists, otherwise a snapshot naming the rating
        Optional<VenusUser> user = author == null ? Optional.empty() : userRepository.findById(UUID.fromString(author.id()));
        Object target = user.<Object>map(u -> u).orElse(Map.of("type", "DIRECTORY_RATING", "ratingId", ratingId));
        audit.log(admin, action, target, details, null);
    }

    // ── Configuration ────────────────────────────────────────────────────────

    public boolean isAvailable() {
        return currentUrl() != null && client.hasKey() && hasAuthorKey();
    }

    private boolean hasAuthorKey() {
        return keys.hasAuthorKey();
    }

    /** Without DIRECTORY_AUTHOR_KEY, the pseudonyms' key is drawn once and kept (changing it would orphan the ratings). */
    private void ensureAuthorKey(DirectoryConfig config) {
        if (config.getAuthorKey() == null) config.setAuthorKey(DirectoryKeys.newKey());
    }

    private String currentUrl() {
        return configRepository.findById(DirectoryConfig.SINGLE_ROW_ID).map(DirectoryConfig::getUrl).orElse(null);
    }

    private String requireUrl() {
        String url = currentUrl();
        if (url == null || !client.hasKey()) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "The directory is unavailable.");
        }
        return url;
    }

    private String requireAvailable(Worker worker) {
        if (worker.isLocked()) throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Account locked.");
        if (!hasAuthorKey()) throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "The directory is unavailable.");
        return requireUrl();
    }

    /**
     * Address of the directory: https only (http only if the server allows it, for a local test stack),
     * no user name, password, query or fragment, which could hide another destination. Null when empty.
     */
    static String normalizeUrl(String raw, boolean allowHttp) {
        if (raw == null || raw.isBlank()) return null;
        String trimmed = raw.trim();
        if (trimmed.length() > InputLimits.DIRECTORY_URL_MAX) throw invalidUrl();
        URI uri;
        try {
            uri = new URI(trimmed);
        } catch (URISyntaxException e) {
            throw invalidUrl();
        }
        String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
        boolean schemeOk = scheme.equals("https") || (allowHttp && scheme.equals("http"));
        if (!schemeOk || uri.getHost() == null || uri.getRawUserInfo() != null
                || uri.getRawQuery() != null || uri.getRawFragment() != null) {
            throw invalidUrl();
        }
        String path = uri.getRawPath() == null ? "" : uri.getRawPath().replaceAll("/+$", "");
        return scheme + "://" + uri.getHost().toLowerCase(Locale.ROOT) + (uri.getPort() == -1 ? "" : ":" + uri.getPort()) + path;
    }

    private static ResponseStatusException invalidUrl() {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, "The address must be an https URL without parameters.");
    }
}
