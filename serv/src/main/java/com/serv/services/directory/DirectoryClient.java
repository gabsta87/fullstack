package com.serv.services.directory;

import com.serv.common.DirectoryCategory;
import com.serv.dto.DirectoryDTO.*;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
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
    /** Same minimum as the directory service. */
    static final int KEY_MIN_LENGTH = 32;
    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(3);
    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(5);

    private final ObjectMapper json;
    private final String apiKey;
    private final HttpClient http;

    public DirectoryClient(ObjectMapper json, @Value("${app.directory.api-key:}") String apiKey) {
        this.json = json;
        this.apiKey = apiKey == null ? "" : apiKey.trim();
        this.http = HttpClient.newBuilder()
                .connectTimeout(CONNECT_TIMEOUT)
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
    }

    public boolean hasKey() {
        return apiKey.length() >= KEY_MIN_LENGTH;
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

    public Page<ModerationRating> search(String baseUrl, String authorRef, Long entryId, Boolean hidden, int page, int size) {
        StringBuilder url = new StringBuilder(baseUrl).append("/api/v1/moderation/ratings?page=").append(page)
                .append("&size=").append(size);
        if (authorRef != null) url.append("&authorRef=").append(URLEncoder.encode(authorRef, StandardCharsets.UTF_8));
        if (entryId != null) url.append("&entryId=").append(entryId);
        if (hidden != null) url.append("&hidden=").append(hidden);
        Reply reply = send("GET", url.toString(), null);
        return json.readValue(reply.body(), new TypeReference<Page<ModerationRating>>() {});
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

    // ── HTTP ─────────────────────────────────────────────────────────────────

    private record Reply(int status, String body) {}

    private Reply send(String method, String url, Object body) {
        if (!hasKey()) throw unavailable();
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create(url))
                .timeout(REQUEST_TIMEOUT)
                .header(KEY_HEADER, apiKey)
                .header("Accept", "application/json");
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

        int status = response.statusCode();
        if (status >= 200 && status < 300) return new Reply(status, response.body());
        switch (status) {
            case 400 -> throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid request.");
            case 404 -> throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Not found.");
            case 429 -> throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "Too many lookups today.");
            case 401, 403 -> log.error("SECURITY the directory refused the server key ({})", status);
            default -> log.warn("DIRECTORY answered {}", status);
        }
        throw unavailable();
    }

    private static ResponseStatusException unavailable() {
        return new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "The directory is unavailable.");
    }
}
