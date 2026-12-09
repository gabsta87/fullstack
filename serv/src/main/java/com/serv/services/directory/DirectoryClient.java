package com.serv.services.directory;

import com.serv.common.DirectoryCategory;
import com.serv.dto.DirectoryDTO.*;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * HTTP calls to the phone directory service, authenticated with the server-to-server key.
 * Redirects are never followed (the key would go along). Errors of the directory come back as
 * {@link ResponseStatusException}: its 400, 404 and 429 are passed on, anything else is "unavailable".
 * Logs never contain phone hashes, pseudonyms, comments or the key.
 */
@Slf4j
@Component
public class DirectoryClient {

    static final String KEY_HEADER = "X-Directory-Key";
    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(3);
    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(5);

    private final ObjectMapper json;
    private final DirectoryKeys keys;
    private final HttpClient http;

    @Autowired
    public DirectoryClient(ObjectMapper json, DirectoryKeys keys) {
        this.json = json;
        this.keys = keys;
        this.http = HttpClient.newBuilder()
                .connectTimeout(CONNECT_TIMEOUT)
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
    }

    /** With a fixed key (tests of the HTTP side). */
    DirectoryClient(ObjectMapper json, String apiKey) {
        this(json, DirectoryKeys.fixed(apiKey));
    }

    public boolean hasKey() {
        return keys.hasApiKey();
    }

    // ── Pairing ──────────────────────────────────────────────────────────────

    /**
     * Gives the directory the one-time code of its logs and the key Venus will use (no key sent yet).
     * Errors: 422 wrong code, 410 code expired (a new one is in the directory's logs), 409 the directory is
     * already paired, 429 too many attempts, 400 invalid, 503 anything else.
     */
    public void pair(String baseUrl, String code, String newKey) {
        Reply reply = exchange("POST", baseUrl + "/api/v1/pair", Map.of("code", code, "key", newKey), null);
        switch (reply.status()) {
            case 200 -> { return; }
            case 400 -> throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid request.");
            case 403 -> {
                log.warn("SECURITY the directory refused the pairing code");
                throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT, "Wrong pairing code.");
            }
            case 409 -> throw new ResponseStatusException(HttpStatus.CONFLICT, "The directory is already paired.");
            case 410 -> throw new ResponseStatusException(HttpStatus.GONE, "Code expired: a new one is in the directory's logs.");
            case 429 -> throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "Too many attempts.");
            default -> log.warn("DIRECTORY answered {} to the pairing", reply.status());
        }
        throw unavailable();
    }

    /** Replaces the current key (sent to authenticate the request) by a new one. */
    public void changeKey(String baseUrl, String newKey) {
        send("PUT", baseUrl + "/api/v1/partner/key", Map.of("key", newKey));
    }

    // ── Advertisers ──────────────────────────────────────────────────────────

    public Saved rate(String baseUrl, String phoneHash, String authorRef, int score,
                      Set<DirectoryCategory> categories, String comment) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("phoneHash", phoneHash);
        body.put("authorRef", authorRef);
        body.put("score", score);
        body.put("categories", categories);
        body.put("comment", comment);
        Reply reply = send("PUT", baseUrl + "/api/v1/ratings", body);
        return new Saved(json.readValue(reply.body(), MyRating.class), reply.status() == 201);
    }

    public void remove(String baseUrl, String phoneHash, String authorRef) {
        send("POST", baseUrl + "/api/v1/ratings/remove", Map.of("phoneHash", phoneHash, "authorRef", authorRef));
    }

    public LookupResult lookup(String baseUrl, String phoneHash, String authorRef) {
        Reply reply = send("POST", baseUrl + "/api/v1/lookup", Map.of("phoneHash", phoneHash, "authorRef", authorRef));
        return json.readValue(reply.body(), LookupResult.class);
    }

    // ── Moderation ───────────────────────────────────────────────────────────

    /** authorRefs: null for every author. */
    public Page<ModerationRating> search(String baseUrl, List<String> authorRefs, Long entryId, Boolean hidden, int page, int size) {
        StringBuilder url = new StringBuilder(baseUrl).append("/api/v1/moderation/ratings?page=").append(page)
                .append("&size=").append(size);
        appendFilters(url, authorRefs, entryId, hidden);
        Reply reply = send("GET", url.toString(), null);
        return json.readValue(reply.body(), new TypeReference<Page<ModerationRating>>() {});
    }

    public Page<RatingGroup> groups(String baseUrl, GroupBy by, List<String> authorRefs, Long entryId, Boolean hidden,
                                    GroupSort sort, boolean descending, int page, int size) {
        StringBuilder url = new StringBuilder(baseUrl).append("/api/v1/moderation/ratings/groups?by=").append(by.name())
                .append("&sort=").append(sort.name()).append("&desc=").append(descending)
                .append("&page=").append(page).append("&size=").append(size);
        appendFilters(url, authorRefs, entryId, hidden);
        Reply reply = send("GET", url.toString(), null);
        return json.readValue(reply.body(), new TypeReference<Page<RatingGroup>>() {});
    }

    private static void appendFilters(StringBuilder url, List<String> authorRefs, Long entryId, Boolean hidden) {
        if (authorRefs != null) {
            authorRefs.forEach(ref -> url.append("&authorRef=").append(URLEncoder.encode(ref, StandardCharsets.UTF_8)));
        }
        if (entryId != null) url.append("&entryId=").append(entryId);
        if (hidden != null) url.append("&hidden=").append(hidden);
    }

    public ModerationRating hide(String baseUrl, long ratingId, String reason) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("reason", reason);
        Reply reply = send("POST", baseUrl + "/api/v1/moderation/ratings/" + ratingId + "/hide", body);
        return json.readValue(reply.body(), ModerationRating.class);
    }

    public ModerationRating unhide(String baseUrl, long ratingId) {
        Reply reply = send("POST", baseUrl + "/api/v1/moderation/ratings/" + ratingId + "/unhide", null);
        return json.readValue(reply.body(), ModerationRating.class);
    }

    public void delete(String baseUrl, long ratingId) {
        send("DELETE", baseUrl + "/api/v1/moderation/ratings/" + ratingId, null);
    }

    /** True when the directory answers its health check (no key needed). Never throws. */
    public boolean isHealthy(String baseUrl) {
        try {
            HttpRequest request = HttpRequest.newBuilder(URI.create(baseUrl + "/health"))
                    .timeout(REQUEST_TIMEOUT).GET().build();
            return http.send(request, HttpResponse.BodyHandlers.discarding()).statusCode() == 200;
        } catch (IOException | IllegalArgumentException e) {
            return false;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    /**
     * Does the directory accept our key? A one-line moderation read: true (accepted), false (refused: the
     * directory was reset or paired with another server), null (no key, or no answer). Never throws.
     */
    public Boolean keyAccepted(String baseUrl) {
        String apiKey = keys.apiKey();
        if (apiKey.length() < DirectoryKeys.KEY_MIN_LENGTH) return null;
        try {
            int status = exchange("GET", baseUrl + "/api/v1/moderation/ratings?page=0&size=1", null, apiKey).status();
            if (status >= 200 && status < 300) return true;
            if (status == 401 || status == 403) return false;
            return null;
        } catch (RuntimeException e) {
            return null;
        }
    }

    // ── HTTP ─────────────────────────────────────────────────────────────────

    private record Reply(int status, String body) {}

    private Reply send(String method, String url, Object body) {
        String apiKey = keys.apiKey();
        if (apiKey.length() < DirectoryKeys.KEY_MIN_LENGTH) throw unavailable();
        Reply reply = exchange(method, url, body, apiKey);
        int status = reply.status();
        if (status >= 200 && status < 300) return reply;
        switch (status) {
            case 400 -> throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid request.");
            case 404 -> throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Not found.");
            case 429 -> throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "Too many lookups today.");
            case 401, 403 -> log.error("SECURITY the directory refused the server key ({})", status);
            default -> log.warn("DIRECTORY answered {}", status);
        }
        throw unavailable();
    }

    /** One HTTP exchange; the key header only when a key is given. Unreachable: 503. */
    private Reply exchange(String method, String url, Object body, String apiKey) {
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create(url))
                .timeout(REQUEST_TIMEOUT)
                .header("Accept", "application/json");
        if (apiKey != null) request.header(KEY_HEADER, apiKey);
        if (body != null) {
            request.header("Content-Type", "application/json")
                    .method(method, HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body)));
        } else {
            request.method(method, HttpRequest.BodyPublishers.noBody());
        }

        HttpResponse<String> response;
        try {
            response = http.send(request.build(), HttpResponse.BodyHandlers.ofString());
        } catch (IOException e) {
            log.warn("DIRECTORY unreachable ({})", e.getClass().getSimpleName());
            throw unavailable();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw unavailable();
        }

        return new Reply(response.statusCode(), response.body());
    }

    private static ResponseStatusException unavailable() {
        return new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "The directory is unavailable.");
    }
}
