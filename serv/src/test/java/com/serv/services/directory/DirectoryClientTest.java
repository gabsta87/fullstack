package com.serv.services.directory;

import com.serv.common.DirectoryCategory;
import com.serv.dto.DirectoryDTO.*;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** The HTTP side of the directory client, against a small local server playing the directory. */
class DirectoryClientTest {

    private static final String KEY = "k".repeat(40);
    private static final String HASH = "b".repeat(64);
    private static final String AUTHOR = "author-ref-0123456789";

    private final ObjectMapper json = JsonMapper.builder().build();
    private HttpServer server;
    private String baseUrl;
    private final List<String> calls = new CopyOnWriteArrayList<>();
    private final List<String> keys = new CopyOnWriteArrayList<>();
    private final List<String> bodies = new CopyOnWriteArrayList<>();
    private volatile int status = 200;
    private volatile String responseBody = "{}";

    @BeforeEach
    void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/", exchange -> {
            calls.add(exchange.getRequestMethod() + " " + exchange.getRequestURI());
            keys.add(String.valueOf(exchange.getRequestHeaders().getFirst(DirectoryClient.KEY_HEADER)));
            bodies.add(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            if (exchange.getRequestURI().getPath().equals("/elsewhere")) {
                exchange.sendResponseHeaders(200, -1);
                return;
            }
            if (status == 302) exchange.getResponseHeaders().add("Location", baseUrl + "/elsewhere");
            byte[] bytes = responseBody.getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(status, bytes.length == 0 ? -1 : bytes.length);
            if (bytes.length > 0) try (OutputStream out = exchange.getResponseBody()) { out.write(bytes); }
            exchange.close();
        });
        server.start();
        baseUrl = "http://127.0.0.1:" + server.getAddress().getPort();
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    private DirectoryClient client() {
        return new DirectoryClient(json, KEY);
    }

    private void answer(int code, String body) {
        status = code;
        responseBody = body;
    }

    private static final String MY_RATING = "{\"score\":2,\"categories\":[\"THEFT\"],\"comment\":\"c\",\"date\":\"2026-12-01T10:00:00Z\",\"hidden\":false}";

    @Test
    @DisplayName("A rating is sent with the server key; 201 means a new rating, 200 a change")
    void rate() {
        answer(201, MY_RATING);
        Saved saved = client().rate(baseUrl, HASH, AUTHOR, 2, Set.of(DirectoryCategory.THEFT), "c");
        assertThat(saved.created()).isTrue();
        assertThat(saved.rating().categories()).containsExactly(DirectoryCategory.THEFT);
        assertThat(calls).containsExactly("PUT /api/v1/ratings");
        assertThat(keys).containsExactly(KEY);
        Map<?, ?> sent = json.readValue(bodies.getFirst(), Map.class);
        assertThat(sent.get("phoneHash")).isEqualTo(HASH);
        assertThat(sent.get("authorRef")).isEqualTo(AUTHOR);
        assertThat(sent.get("score")).isEqualTo(2);

        answer(200, MY_RATING);
        assertThat(client().rate(baseUrl, HASH, AUTHOR, 2, Set.of(DirectoryCategory.THEFT), "c").created()).isFalse();
    }

    @Test
    @DisplayName("Lookups and moderation pages are read back; the phone hash travels in the body, never the URL")
    void lookupAndSearch() {
        answer(200, "{\"known\":true,\"ratings\":1,\"positive\":1,\"neutral\":0,\"negative\":0,\"averageScore\":5.0,"
                + "\"categories\":{},\"reviews\":[{\"score\":5,\"categories\":[],\"comment\":null,\"date\":\"2026-12-01T10:00:00Z\"}],\"mine\":null}");
        LookupResult result = client().lookup(baseUrl, HASH, AUTHOR);
        assertThat(result.known()).isTrue();
        assertThat(result.reviews()).hasSize(1);
        assertThat(calls.getFirst()).isEqualTo("POST /api/v1/lookup").doesNotContain(HASH);

        answer(200, "{\"items\":[{\"id\":3,\"entryId\":9,\"authorRef\":\"" + AUTHOR + "\",\"score\":1,\"categories\":[\"VIOLENCE\"],"
                + "\"comment\":null,\"createdAt\":\"2026-12-01T10:00:00Z\",\"updatedAt\":\"2026-12-01T10:00:00Z\","
                + "\"hidden\":false,\"hiddenReason\":null,\"hiddenAt\":null}],\"total\":1,\"page\":0,\"size\":20}");
        Page<ModerationRating> page = client().search(baseUrl, java.util.List.of(AUTHOR), 9L, false, 0, 20);
        assertThat(page.items().getFirst().authorRef()).isEqualTo(AUTHOR);
        assertThat(calls.getLast()).isEqualTo("GET /api/v1/moderation/ratings?page=0&size=20&authorRef=" + AUTHOR + "&entryId=9&hidden=false");

        // Several authors: the parameter is repeated; the grouped list carries its order
        answer(200, "{\"items\":[],\"total\":0,\"page\":0,\"size\":50}");
        client().groups(baseUrl, GroupBy.NUMBER, java.util.List.of(AUTHOR, AUTHOR + "b"), null, null, GroupSort.HIDDEN, false, 0, 50);
        assertThat(calls.getLast()).isEqualTo("GET /api/v1/moderation/ratings/groups?by=NUMBER&sort=HIDDEN&desc=false&page=0&size=50"
                + "&authorRef=" + AUTHOR + "&authorRef=" + AUTHOR + "b");
    }

    @ParameterizedTest(name = "directory {0} -> Venus {1}")
    @CsvSource({"400, 400", "404, 404", "429, 429", "401, 503", "403, 503", "500, 503", "502, 503", "302, 503"})
    @DisplayName("Directory errors: 400, 404 and 429 are passed on, anything else is 'unavailable'")
    void errors(int directoryStatus, int venusStatus) {
        answer(directoryStatus, directoryStatus == 302 ? "" : "{\"error\":\"internal detail\"}");
        assertThatThrownBy(() -> client().lookup(baseUrl, HASH, AUTHOR))
                .isInstanceOfSatisfying(ResponseStatusException.class, e -> {
                    assertThat(e.getStatusCode().value()).isEqualTo(venusStatus);
                    assertThat(e.getReason()).doesNotContain("internal detail");
                });
    }

    @Test
    @DisplayName("Redirects are never followed (the server key would go along)")
    void noRedirect() {
        answer(302, "");
        assertThatThrownBy(() -> client().lookup(baseUrl, HASH, AUTHOR)).isInstanceOf(ResponseStatusException.class);
        assertThat(calls).containsExactly("POST /api/v1/lookup");
    }

    @Test
    @DisplayName("Without a server key, nothing is sent")
    void noKey() {
        DirectoryClient noKey = new DirectoryClient(json, "too-short");
        assertThat(noKey.hasKey()).isFalse();
        assertThatThrownBy(() -> noKey.lookup(baseUrl, HASH, AUTHOR))
                .isInstanceOfSatisfying(ResponseStatusException.class, e -> assertThat(e.getStatusCode().value()).isEqualTo(503));
        assertThat(calls).isEmpty();
    }

    @Test
    @DisplayName("An unreachable directory gives 503, and a failed health check")
    void unreachable() throws IOException {
        int freePort;
        try (ServerSocket socket = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
            freePort = socket.getLocalPort();
        }
        String nowhere = "http://127.0.0.1:" + freePort;
        assertThatThrownBy(() -> client().lookup(nowhere, HASH, AUTHOR))
                .isInstanceOfSatisfying(ResponseStatusException.class, e -> assertThat(e.getStatusCode().value()).isEqualTo(503));
        assertThat(client().isHealthy(nowhere)).isFalse();

        answer(200, "{\"status\":\"UP\"}");
        assertThat(client().isHealthy(baseUrl)).isTrue();
    }

    @Test
    @DisplayName("Moderation calls reach the right routes")
    void moderationRoutes() {
        String rating = "{\"id\":3,\"entryId\":9,\"authorRef\":\"" + AUTHOR + "\",\"score\":1,\"categories\":[],"
                + "\"comment\":null,\"createdAt\":\"2026-12-01T10:00:00Z\",\"updatedAt\":\"2026-12-01T10:00:00Z\","
                + "\"hidden\":true,\"hiddenReason\":\"r\",\"hiddenAt\":\"2026-12-01T11:00:00Z\"}";
        answer(200, rating);
        assertThat(client().hide(baseUrl, 3, "r").hidden()).isTrue();
        client().unhide(baseUrl, 3);
        answer(204, "");
        client().delete(baseUrl, 3);
        client().remove(baseUrl, HASH, AUTHOR);
        assertThat(calls).containsExactly("POST /api/v1/moderation/ratings/3/hide", "POST /api/v1/moderation/ratings/3/unhide",
                "DELETE /api/v1/moderation/ratings/3", "POST /api/v1/ratings/remove");
    }

    // ── Pairing ──────────────────────────────────────────────────────────────

    @Test
    @DisplayName("Pairing sends the code and the new key, without any key header; renewing authenticates with the current key")
    void pairingRoutes() {
        String newKey = "n".repeat(43);
        DirectoryClient unpaired = new DirectoryClient(json, "");
        answer(200, "{\"pairedAt\":\"2026-12-02T10:00:00Z\"}");
        unpaired.pair(baseUrl, "ABCD-EFGH-JKLM", newKey);
        answer(204, "");
        client().changeKey(baseUrl, newKey);

        assertThat(calls).containsExactly("POST /api/v1/pair", "PUT /api/v1/partner/key");
        assertThat(keys).containsExactly("null", KEY);
        assertThat(bodies.get(0)).contains("\"code\":\"ABCD-EFGH-JKLM\"").contains("\"key\":\"" + newKey + "\"");
        assertThat(bodies.get(1)).isEqualTo("{\"key\":\"" + newKey + "\"}");
    }

    @ParameterizedTest
    @CsvSource({"403, 422", "410, 410", "409, 409", "429, 429", "400, 400", "401, 503", "500, 503", "302, 503"})
    @DisplayName("Pairing errors: wrong code 422, expired code 410, already paired 409, others passed on or 'unavailable'")
    void pairingErrors(int directoryStatus, int venusStatus) {
        answer(directoryStatus, directoryStatus == 302 ? "" : "{\"error\":\"internal detail\"}");
        assertThatThrownBy(() -> new DirectoryClient(json, "").pair(baseUrl, "ABCDEFGHJKLM", "n".repeat(43)))
                .isInstanceOfSatisfying(ResponseStatusException.class, e -> {
                    assertThat(e.getStatusCode().value()).isEqualTo(venusStatus);
                    assertThat(e.getReason()).doesNotContain("internal detail");
                });
    }
}
