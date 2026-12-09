package com.serv.features;

import com.serv.common.DirectoryCategory;
import com.serv.common.SettingKey;
import com.serv.database.entities.*;
import com.serv.database.repositories.AppSettingRepository;
import com.serv.database.repositories.DirectoryAccessRepository;
import com.serv.database.repositories.DirectoryConfigRepository;
import com.serv.dto.DirectoryDTO.*;
import com.serv.services.UserCleanupService;
import com.serv.support.IntegrationTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.JsonNode;

import java.time.Duration;
import java.time.Instant;
import java.util.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Venus side of the phone directory: access rules, pseudonyms, input checks and moderation.
 * The directory service itself is replaced by a mock ({@code directoryClient}).
 */
class DirectoryTest extends IntegrationTest {

    private static final String URL = "https://directory.example.org";
    private static final String HASH = "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa";
    private static final String HASH_UPPER = "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA";

    @Autowired private DirectoryAccessRepository accessRepository;
    @Autowired private DirectoryConfigRepository configRepository;
    @Autowired private AppSettingRepository settingRepository;
    @Autowired private UserCleanupService userCleanupService;

    private Worker worker;

    @BeforeEach
    void setUp() {
        DirectoryConfig config = new DirectoryConfig();
        config.setUrl(URL);
        configRepository.save(config);
        when(directoryClient.hasKey()).thenReturn(true);
        worker = createWorker("worker@venus.test");
    }

    // ── Helpers ──────────────────────────────────────────────────────────────

    private void setting(SettingKey key, int value) {
        AppSetting setting = new AppSetting(key);
        setting.setValue(value);
        settingRepository.save(setting);
    }

    private ResultActions statusCall(Worker w) throws Exception {
        return mvc.perform(get("/account/worker/directory/status").header("Authorization", bearer(w)));
    }

    private JsonNode statusJson(Worker w) throws Exception {
        return json.readTree(statusCall(w).andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
    }

    private ResultActions lookup(Worker w, String hash) throws Exception {
        return mvc.perform(post("/account/worker/directory/lookup").header("Authorization", bearer(w))
                .contentType(MediaType.APPLICATION_JSON).content(toJson(Map.of("phoneHash", hash))));
    }

    private ResultActions rate(Worker w, String body) throws Exception {
        return mvc.perform(put("/account/worker/directory/rating").header("Authorization", bearer(w))
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private ResultActions rate(Worker w, int score) throws Exception {
        return rate(w, toJson(Map.of("phoneHash", HASH, "score", score)));
    }

    private void directoryRates(boolean created) {
        when(directoryClient.rate(any(), any(), any(), anyInt(), any(), any()))
                .thenReturn(new Saved(new MyRating(5, Set.of(), null, Instant.now(), false), created));
    }

    private static LookupResult emptyLookup() {
        return new LookupResult(false, 0, 0, 0, 0, null, Map.of(), List.of(), null);
    }

    private void movePreviousRatingBack(Worker w, Duration by) {
        DirectoryAccess access = accessRepository.findById(w.getId()).orElseThrow();
        access.setLastRatingAt(access.getLastRatingAt().minus(by));
        accessRepository.save(access);
    }

    private static Instant instant(JsonNode node) {
        return Instant.parse(node.asString());
    }

    // ── Availability and pseudonyms ──────────────────────────────────────────

    @Test
    @DisplayName("Without an address the directory is unavailable: status says so, lookups get 503")
    void unavailableWithoutAddress() throws Exception {
        configRepository.deleteAll();
        assertThat(statusJson(worker).get("available").asBoolean()).isFalse();
        lookup(worker, HASH).andExpect(status().isServiceUnavailable());
        rate(worker, 5).andExpect(status().isServiceUnavailable());
        verify(directoryClient, never()).lookup(any(), any(), any());
    }

    @Test
    @DisplayName("The first visit opens the initial access; the directory only gets a pseudonym, different per account")
    void firstVisitAndPseudonyms() throws Exception {
        JsonNode s = statusJson(worker);
        assertThat(s.get("available").asBoolean()).isTrue();
        assertThat(s.get("hasAccess").asBoolean()).isTrue();
        assertThat(instant(s.get("accessUntil"))).isCloseTo(Instant.now().plus(Duration.ofDays(7)), within(Duration.ofMinutes(1)));
        assertThat(s.get("nextRatingAt").isNull()).isTrue();

        Worker other = createWorker("other@venus.test");
        statusJson(other);
        String mine = accessRepository.findById(worker.getId()).orElseThrow().getAuthorRef();
        String theirs = accessRepository.findById(other.getId()).orElseThrow().getAuthorRef();
        assertThat(mine).matches("[A-Za-z0-9_-]{43}").isNotEqualTo(theirs).doesNotContain(worker.getId().toString());

        when(directoryClient.lookup(any(), any(), any())).thenReturn(emptyLookup());
        lookup(worker, HASH).andExpect(status().isOk());
        verify(directoryClient).lookup(URL, HASH, mine);
    }

    @Test
    @DisplayName("Without initial access, lookups are refused (403) until a new rating, which opens 5 days")
    void ratingOpensAccess() throws Exception {
        setting(SettingKey.DIRECTORY_INITIAL_ACCESS_DAYS, 0);
        assertThat(statusJson(worker).get("hasAccess").asBoolean()).isFalse();
        lookup(worker, HASH).andExpect(status().isForbidden());
        verify(directoryClient, never()).lookup(any(), any(), any());

        directoryRates(true);
        JsonNode after = json.readTree(rate(worker, 5).andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        assertThat(after.get("hasAccess").asBoolean()).isTrue();
        assertThat(instant(after.get("accessUntil"))).isCloseTo(Instant.now().plus(Duration.ofDays(5)), within(Duration.ofMinutes(1)));
        when(directoryClient.lookup(any(), any(), any())).thenReturn(emptyLookup());
        lookup(worker, HASH).andExpect(status().isOk());
    }

    @Test
    @DisplayName("Access is not added up: a second new rating counts 5 days from itself")
    void accessNotCumulative() throws Exception {
        setting(SettingKey.DIRECTORY_INITIAL_ACCESS_DAYS, 0);
        directoryRates(true);
        rate(worker, 5).andExpect(status().isOk());
        movePreviousRatingBack(worker, Duration.ofHours(1));
        JsonNode after = json.readTree(rate(worker, 4).andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        assertThat(instant(after.get("accessUntil"))).isCloseTo(Instant.now().plus(Duration.ofDays(5)), within(Duration.ofMinutes(1)));
    }

    @Test
    @DisplayName("Changing an existing rating does not open access")
    void changeDoesNotOpenAccess() throws Exception {
        setting(SettingKey.DIRECTORY_INITIAL_ACCESS_DAYS, 0);
        directoryRates(false);
        JsonNode after = json.readTree(rate(worker, 5).andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        assertThat(after.get("hasAccess").asBoolean()).isFalse();
        lookup(worker, HASH).andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("One rating every 45 minutes (new or changed): the next one is refused (429) until then")
    void waitBetweenRatings() throws Exception {
        directoryRates(true);
        rate(worker, 5).andExpect(status().isOk());
        rate(worker, 4).andExpect(status().isTooManyRequests());
        verify(directoryClient, times(1)).rate(any(), any(), any(), anyInt(), any(), any());
        assertThat(instant(statusJson(worker).get("nextRatingAt")))
                .isCloseTo(Instant.now().plus(Duration.ofMinutes(45)), within(Duration.ofMinutes(1)));

        movePreviousRatingBack(worker, Duration.ofMinutes(46));
        rate(worker, 4).andExpect(status().isOk());
    }

    @Test
    @DisplayName("Withdrawing one's rating needs no access")
    void removeWithoutAccess() throws Exception {
        setting(SettingKey.DIRECTORY_INITIAL_ACCESS_DAYS, 0);
        mvc.perform(post("/account/worker/directory/rating/remove").header("Authorization", bearer(worker))
                        .contentType(MediaType.APPLICATION_JSON).content(toJson(Map.of("phoneHash", HASH))))
                .andExpect(status().isNoContent());
        verify(directoryClient).remove(eq(URL), eq(HASH), any());
    }

    @Test
    @DisplayName("A locked account cannot use the directory")
    void lockedWorker() throws Exception {
        worker.setLocked(true);
        workerRepository.save(worker);
        lookup(worker, HASH).andExpect(status().isForbidden());
        rate(worker, 5).andExpect(status().isForbidden());
        verify(directoryClient, never()).lookup(any(), any(), any());
        verify(directoryClient, never()).rate(any(), any(), any(), anyInt(), any(), any());
    }

    @Test
    @DisplayName("Errors of the directory are passed on (429), never as a 500")
    void directoryErrors() throws Exception {
        when(directoryClient.lookup(any(), any(), any()))
                .thenThrow(new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "Too many lookups today."));
        lookup(worker, HASH).andExpect(status().isTooManyRequests());
        doThrow(new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "The directory is unavailable."))
                .when(directoryClient).lookup(any(), any(), any());
        lookup(worker, HASH).andExpect(status().isServiceUnavailable());
    }

    // ── Input checks ─────────────────────────────────────────────────────────

    @ParameterizedTest
    @ValueSource(strings = {
            "{}",
            "{\"phoneHash\":\"+41790000000\",\"score\":5}",
            "{\"phoneHash\":\"AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA\",\"score\":5}",
            "{\"phoneHash\":\"aaaa\",\"score\":5}",
            "{\"phoneHash\":\"" + HASH + "\"}",
            "{\"phoneHash\":\"" + HASH + "\",\"score\":0}",
            "{\"phoneHash\":\"" + HASH + "\",\"score\":6}",
            "{\"phoneHash\":\"" + HASH + "\",\"score\":4,\"categories\":[\"HYGIENE\"]}",
            "{\"phoneHash\":\"" + HASH + "\",\"score\":2,\"categories\":[\"OTHER\"]}",
            "{\"phoneHash\":\"" + HASH + "\",\"score\":2,\"categories\":[\"OTHER\"],\"comment\":\"   \"}",
            "{\"phoneHash\":\"" + HASH + "\",\"score\":2,\"categories\":[\"NOT_A_REASON\"]}",
            "{\"phoneHash\":\"" + HASH + "\",\"score\":2,\"categories\":[null]}",
            "not json"
    })
    @DisplayName("Invalid ratings are refused (400) before reaching the directory")
    void invalidRatings(String body) throws Exception {
        rate(worker, body).andExpect(status().isBadRequest());
        verify(directoryClient, never()).rate(any(), any(), any(), anyInt(), any(), any());
    }

    @Test
    @DisplayName("A comment longer than 1000 characters is refused")
    void commentTooLong() throws Exception {
        Map<String, Object> body = new HashMap<>();
        body.put("phoneHash", HASH);
        body.put("score", 2);
        body.put("categories", List.of("OTHER"));
        body.put("comment", "x".repeat(1001));
        rate(worker, toJson(body)).andExpect(status().isBadRequest());
        body.put("comment", "x".repeat(1000));
        directoryRates(true);
        rate(worker, toJson(body)).andExpect(status().isOk());
        verify(directoryClient).rate(eq(URL), eq(HASH), any(), eq(2), eq(Set.of(DirectoryCategory.OTHER)), eq("x".repeat(1000)));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "abc", "+41790000000", HASH_UPPER})
    @DisplayName("Lookups need a lower-case SHA-256 hash, never a number")
    void invalidLookups(String hash) throws Exception {
        lookup(worker, hash).andExpect(status().isBadRequest());
        verify(directoryClient, never()).lookup(any(), any(), any());
    }

    // ── Admins ───────────────────────────────────────────────────────────────

    @Test
    @DisplayName("Admins see who wrote each rating, and can list all the ratings of one advertiser")
    void adminSeesAuthors() throws Exception {
        Admin admin = createAdmin("admin@venus.test");
        Worker other = createWorker("other@venus.test");
        statusJson(worker);
        statusJson(other);
        String mine = accessRepository.findById(worker.getId()).orElseThrow().getAuthorRef();
        String theirs = accessRepository.findById(other.getId()).orElseThrow().getAuthorRef();
        Instant now = Instant.now();
        when(directoryClient.search(eq(URL), any(), any(), any(), anyInt(), anyInt())).thenReturn(new Page<>(List.of(
                new ModerationRating(1L, 10L, mine, 1, Set.of(DirectoryCategory.THEFT), "Stole", now, now, false, null, null),
                new ModerationRating(2L, 10L, theirs, 2, Set.of(), null, now, now, false, null, null),
                new ModerationRating(3L, 11L, "deleted-account-ref-0000", 5, Set.of(), null, now, now, false, null, null)),
                3, 0, 50, 2.67));

        JsonNode page = json.readTree(mvc.perform(get("/admin/directory/ratings").header("Authorization", bearer(admin)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        assertThat(page.get("items").get(0).get("author").get("id").asString()).isEqualTo(worker.getId().toString());
        assertThat(page.get("items").get(0).get("author").get("email").asString()).isEqualTo("worker@venus.test");
        assertThat(page.get("items").get(1).get("author").get("id").asString()).isEqualTo(other.getId().toString());
        assertThat(page.get("items").get(2).get("author").isNull()).isTrue();
        assertThat(page.toString()).doesNotContain(mine).doesNotContain("authorRef");
        assertThat(page.get("average").asDouble()).isEqualTo(2.67);

        mvc.perform(get("/admin/directory/ratings").param("workerId", worker.getId().toString())
                .header("Authorization", bearer(admin))).andExpect(status().isOk());
        verify(directoryClient).search(URL, List.of(mine), null, null, 0, 50);

        Worker never = createWorker("never@venus.test");
        mvc.perform(get("/admin/directory/ratings").param("workerId", never.getId().toString())
                .header("Authorization", bearer(admin))).andExpect(status().isOk());
        verify(directoryClient, times(2)).search(any(), any(), any(), any(), anyInt(), anyInt());
    }

    @Test
    @DisplayName("Ratings grouped by author: each pseudonym becomes its account (null when deleted), never sent to the dashboard")
    void moderationGroups() throws Exception {
        Admin admin = createAdmin("admin@venus.test");
        statusJson(worker);
        String mine = accessRepository.findById(worker.getId()).orElseThrow().getAuthorRef();
        Instant now = Instant.now();
        when(directoryClient.groups(eq(URL), eq(GroupBy.AUTHOR), any(), any(), any(), any(), anyBoolean(), anyInt(), anyInt())).thenReturn(new Page<>(List.of(
                new RatingGroup(mine, null, 3, 1, 2.5, now),
                new RatingGroup("deleted-account-ref-0000", null, 1, 0, 5.0, now)), 2, 0, 50, null));
        when(directoryClient.groups(eq(URL), eq(GroupBy.NUMBER), any(), any(), any(), any(), anyBoolean(), anyInt(), anyInt())).thenReturn(new Page<>(List.of(
                new RatingGroup(null, 10L, 2, 0, 1.5, now)), 1, 0, 50, null));

        JsonNode page = json.readTree(mvc.perform(get("/admin/directory/ratings/groups").param("by", "AUTHOR")
                        .param("hidden", "true").header("Authorization", bearer(admin)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        assertThat(page.get("total").asLong()).isEqualTo(2);
        assertThat(page.get("items").get(0).get("author").get("id").asString()).isEqualTo(worker.getId().toString());
        assertThat(page.get("items").get(0).get("ratings").asLong()).isEqualTo(3);
        assertThat(page.get("items").get(0).get("hidden").asLong()).isEqualTo(1);
        assertThat(page.get("items").get(1).get("author").isNull()).isTrue();
        assertThat(page.toString()).doesNotContain(mine).doesNotContain("authorRef");
        verify(directoryClient).groups(URL, GroupBy.AUTHOR, null, null, true, GroupSort.LAST, true, 0, 50);

        mvc.perform(get("/admin/directory/ratings/groups").param("by", "NUMBER").header("Authorization", bearer(admin)))
                .andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.items[0].entryId").value(10))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.items[0].author").isEmpty());
    }

    @Test
    @DisplayName("Search: \"#12\" or \"12\" is a number, other text finds advertisers by pseudo or e-mail (wildcards taken literally); no match: the directory is not asked")
    void moderationSearch() throws Exception {
        Admin admin = createAdmin("admin@venus.test");
        Worker luna = createWorker("luna@venus.test");
        luna.setUsername("Luna_Star");
        workerRepository.save(luna);
        statusJson(worker);
        statusJson(luna);
        String workerRef = accessRepository.findById(worker.getId()).orElseThrow().getAuthorRef();
        String lunaRef = accessRepository.findById(luna.getId()).orElseThrow().getAuthorRef();
        Worker never = createWorker("lunatic@venus.test"); // matches "luna" but never used the directory
        Page<RatingGroup> none = new Page<>(List.of(), 0, 0, 50, null);
        when(directoryClient.groups(any(), any(), any(), any(), any(), any(), anyBoolean(), anyInt(), anyInt())).thenReturn(none);
        when(directoryClient.search(any(), any(), any(), any(), anyInt(), anyInt())).thenReturn(new Page<>(List.of(), 0, 0, 50, null));
        String token = bearer(admin);

        // A number, with or without "#"
        mvc.perform(get("/admin/directory/ratings/groups").param("by", "AUTHOR").param("q", " #12 ")
                .header("Authorization", token)).andExpect(status().isOk());
        verify(directoryClient).groups(URL, GroupBy.AUTHOR, null, 12L, null, GroupSort.LAST, true, 0, 50);
        mvc.perform(get("/admin/directory/ratings").param("q", "12").header("Authorization", token)).andExpect(status().isOk());
        verify(directoryClient).search(URL, null, 12L, null, 0, 50);

        // Pseudo (any case) or e-mail; the order is passed on
        mvc.perform(get("/admin/directory/ratings/groups").param("by", "NUMBER").param("q", "LUNA").param("sort", "AVERAGE")
                .param("desc", "false").header("Authorization", token)).andExpect(status().isOk());
        verify(directoryClient).groups(URL, GroupBy.NUMBER, List.of(lunaRef), null, null, GroupSort.AVERAGE, false, 0, 50);
        mvc.perform(get("/admin/directory/ratings").param("q", "worker@venus").header("Authorization", token))
                .andExpect(status().isOk());
        verify(directoryClient).search(URL, List.of(workerRef), null, null, 0, 50);
        // "_" is taken literally: "a_s" finds "Luna_Star", "a_x" finds nobody (below)
        mvc.perform(get("/admin/directory/ratings").param("q", "a_s").header("Authorization", token)).andExpect(status().isOk());
        verify(directoryClient).search(URL, List.of(lunaRef), null, null, 0, 50);

        // Nothing matches: an empty page, the directory is not asked
        clearInvocations(directoryClient);
        for (String q : new String[]{"%", "nobody", "lunax", "a_x", "w%r"}) {
            mvc.perform(get("/admin/directory/ratings/groups").param("by", "AUTHOR").param("q", q)
                            .header("Authorization", token))
                    .andExpect(status().isOk())
                    .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.total").value(0));
        }
        // An account plus a number that is not the asked one
        mvc.perform(get("/admin/directory/ratings").param("entryId", "3").param("q", "#4").header("Authorization", token))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.total").value(0));
        verify(directoryClient, never()).groups(any(), any(), any(), any(), any(), any(), anyBoolean(), anyInt(), anyInt());
        verify(directoryClient, never()).search(any(), any(), any(), any(), anyInt(), anyInt());
        assertThat(never.getId()).isNotNull();

        // Too long: 400
        mvc.perform(get("/admin/directory/ratings").param("q", "x".repeat(101)).header("Authorization", token))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/admin/directory/ratings/groups").param("by", "AUTHOR").param("q", "x".repeat(101))
                .header("Authorization", token)).andExpect(status().isBadRequest());
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "by=PHONE", "by=author&size=1", "by=AUTHOR&page=-1", "by=AUTHOR&size=101", "by=NUMBER&hidden=maybe",
            "by=AUTHOR&sort=PHONE", "by=AUTHOR&desc=maybe"})
    @DisplayName("Invalid grouping or page gives 400, the directory is not called")
    void invalidModerationGroups(String query) throws Exception {
        Admin admin = createAdmin("admin@venus.test");
        mvc.perform(get("/admin/directory/ratings/groups?" + query).header("Authorization", bearer(admin)))
                .andExpect(status().isBadRequest());
        verify(directoryClient, never()).groups(any(), any(), any(), any(), any(), any(), anyBoolean(), anyInt(), anyInt());
    }

    @ParameterizedTest
    @ValueSource(strings = {"page=-1", "size=0", "size=101", "workerId=not-a-uuid", "entryId=abc", "hidden=maybe"})
    @DisplayName("Invalid moderation filters give 400")
    void invalidModerationFilters(String query) throws Exception {
        Admin admin = createAdmin("admin@venus.test");
        mvc.perform(get("/admin/directory/ratings?" + query).header("Authorization", bearer(admin)))
                .andExpect(status().isBadRequest());
        verify(directoryClient, never()).search(any(), any(), any(), any(), anyInt(), anyInt());
    }

    @Test
    @DisplayName("Hiding, showing again and deleting a rating are written in the admin log")
    void moderationIsLogged() throws Exception {
        Admin admin = createAdmin("admin@venus.test");
        statusJson(worker);
        String mine = accessRepository.findById(worker.getId()).orElseThrow().getAuthorRef();
        Instant now = Instant.now();
        when(directoryClient.hide(URL, 7L, "False accusation")).thenReturn(
                new ModerationRating(7L, 1L, mine, 1, Set.of(), null, now, now, true, "False accusation", now));
        when(directoryClient.unhide(URL, 7L)).thenReturn(
                new ModerationRating(7L, 1L, mine, 1, Set.of(), null, now, now, false, null, null));

        mvc.perform(post("/admin/directory/ratings/7/hide").header("Authorization", bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"  False accusation \"}"))
                .andExpect(status().isOk());
        mvc.perform(post("/admin/directory/ratings/7/unhide").header("Authorization", bearer(admin)))
                .andExpect(status().isOk());
        mvc.perform(delete("/admin/directory/ratings/7").header("Authorization", bearer(admin)))
                .andExpect(status().isNoContent());

        assertThat(jdbc.queryForList("SELECT action_type FROM admin_audit_logs ORDER BY id", String.class))
                .containsExactly("DIRECTORY_RATING_HIDDEN", "DIRECTORY_RATING_SHOWN", "DIRECTORY_RATING_DELETED");
        mvc.perform(post("/admin/directory/ratings/7/hide").header("Authorization", bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON).content(toJson(Map.of("reason", "x".repeat(501)))))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("With DIRECTORY_API_KEY set, only a super admin can change the directory's address; it is logged")
    void addressFixedForAdminsWithEnvironmentKey() throws Exception {
        Admin admin = createAdmin("admin@venus.test");
        SuperAdmin superAdmin = createSuperAdmin("super@venus.test");
        String body = toJson(Map.of("url", "https://Other.Example.org:8443/dir/"));

        mvc.perform(put("/admin/directory/config").header("Authorization", bearer(admin))
                .contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isForbidden());
        JsonNode config = json.readTree(mvc.perform(put("/admin/directory/config").header("Authorization", bearer(superAdmin))
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        assertThat(config.get("url").asString()).isEqualTo("https://other.example.org:8443/dir");
        assertThat(config.get("keysConfigured").asBoolean()).isTrue();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM admin_audit_logs WHERE action_type = 'DIRECTORY_URL_UPDATED'",
                Integer.class)).isEqualTo(1);

        mvc.perform(get("/admin/directory/config").header("Authorization", bearer(admin))).andExpect(status().isOk());

        mvc.perform(put("/admin/directory/config").header("Authorization", bearer(superAdmin))
                .contentType(MediaType.APPLICATION_JSON).content("{\"url\":\"\"}")).andExpect(status().isOk());
        assertThat(statusJson(worker).get("available").asBoolean()).isFalse();
    }

    @Test
    @DisplayName("With DIRECTORY_API_KEY set: no pairing nor renewal from the dashboard")
    void noPairingWithEnvironmentKey() throws Exception {
        SuperAdmin superAdmin = createSuperAdmin("super@venus.test");
        mvc.perform(post("/admin/directory/pair").header("Authorization", bearer(superAdmin))
                        .contentType(MediaType.APPLICATION_JSON).content(toJson(Map.of("url", URL, "code", "ABCD-EFGH-JKMN"))))
                .andExpect(status().isConflict());
        mvc.perform(post("/admin/directory/renew-key").header("Authorization", bearer(superAdmin))).andExpect(status().isConflict());
        verify(directoryClient, never()).pair(any(), any(), any());
        verify(directoryClient, never()).changeKey(any(), any());
        JsonNode config = json.readTree(mvc.perform(get("/admin/directory/config").header("Authorization", bearer(superAdmin)))
                .andReturn().getResponse().getContentAsString());
        assertThat(config.get("keyFromEnvironment").asBoolean()).isTrue();
        assertThat(config.get("pairedAt").isNull()).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "http://directory.example.org",
            "ftp://directory.example.org",
            "https://user:secret@directory.example.org",
            "https://directory.example.org/?next=http://evil.example",
            "https://directory.example.org/#x",
            "https:///no-host",
            "not a url",
            "javascript:alert(1)"
    })
    @DisplayName("The address must be https, without credentials, parameters or fragment")
    void invalidAddresses(String url) throws Exception {
        SuperAdmin superAdmin = createSuperAdmin("super@venus.test");
        mvc.perform(put("/admin/directory/config").header("Authorization", bearer(superAdmin))
                .contentType(MediaType.APPLICATION_JSON).content(toJson(Map.of("url", url)))).andExpect(status().isBadRequest());
        assertThat(configRepository.findById(DirectoryConfig.SINGLE_ROW_ID).orElseThrow().getUrl()).isEqualTo(URL);
    }

    @Test
    @DisplayName("An address longer than 255 characters is refused")
    void addressTooLong() throws Exception {
        SuperAdmin superAdmin = createSuperAdmin("super@venus.test");
        mvc.perform(put("/admin/directory/config").header("Authorization", bearer(superAdmin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(toJson(Map.of("url", "https://example.org/" + "a".repeat(250)))))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("Deleting an account removes the link between it and its pseudonym")
    void accountDeletion() throws Exception {
        statusJson(worker);
        assertThat(accessRepository.existsById(worker.getId())).isTrue();
        tx.executeWithoutResult(t -> userCleanupService.deleteUserCompletely(reload(worker)));
        assertThat(accessRepository.existsById(worker.getId())).isFalse();
    }
}
