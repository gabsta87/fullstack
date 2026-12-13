package com.serv.features;

import com.serv.common.SettingKey;
import com.serv.database.entities.*;
import com.serv.database.repositories.AppSettingRepository;
import com.serv.database.repositories.DirectoryAccessRepository;
import com.serv.database.repositories.DirectoryPhoneEntryRepository;
import com.serv.database.repositories.DirectoryRatingRepository;
import com.serv.services.AbuseProtectionService;
import com.serv.services.UserCleanupService;
import com.serv.support.IntegrationTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.JsonNode;

import java.time.Duration;
import java.time.Instant;
import java.util.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The phone directory: access rules, numbers (any country, stored in E.164 form), the rating rules (one per author,
 * negatives only from two, reasons), the lookup limit, moderation and account deletion.
 */
class DirectoryTest extends IntegrationTest {

    /** The same Swiss mobile number, typed in several ways. */
    private static final String PHONE = "+41791234567";
    private static final String PHONE_LOCAL = "079 123 45 67";
    private static final String OTHER_PHONE = "+41 78 765 43 21";
    private static final String FRENCH_PHONE = "+33 6 12 34 56 78";
    /** No prefix and not a Swiss number: kept as typed, digits only. */
    private static final String UNKNOWN_COUNTRY = "0151 234 567 89";

    @Autowired private DirectoryAccessRepository accessRepository;
    @Autowired private DirectoryPhoneEntryRepository entryRepository;
    @Autowired private DirectoryRatingRepository ratingRepository;
    @Autowired private AppSettingRepository settingRepository;
    @Autowired private UserCleanupService userCleanupService;

    private Worker worker;

    @BeforeEach
    void setUp() {
        worker = createWorker("worker@venus.test");
    }

    // ── Helpers ──────────────────────────────────────────────────────────────

    private void setting(SettingKey key, int value) {
        AppSetting setting = new AppSetting(key);
        setting.setValue(value);
        settingRepository.save(setting);
    }

    /** Several ratings in a row by the same advertiser. */
    private void noWaitBetweenRatings() {
        setting(SettingKey.DIRECTORY_RATING_INTERVAL_MINUTES, 0);
    }

    private JsonNode statusJson(Worker w) throws Exception {
        return read(mvc.perform(get("/account/worker/directory/status").header("Authorization", bearer(w)))
                .andExpect(status().isOk()));
    }

    private ResultActions lookup(Worker w, String phone) throws Exception {
        return mvc.perform(post("/account/worker/directory/lookup").header("Authorization", bearer(w))
                .contentType(MediaType.APPLICATION_JSON).content(toJson(Map.of("phone", phone))));
    }

    private JsonNode lookupJson(Worker w, String phone) throws Exception {
        return read(lookup(w, phone).andExpect(status().isOk()));
    }

    private ResultActions rate(Worker w, String body) throws Exception {
        return mvc.perform(put("/account/worker/directory/rating").header("Authorization", bearer(w))
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private ResultActions rate(Worker w, String phone, int score) throws Exception {
        return rate(w, toJson(Map.of("phone", phone, "score", score)));
    }

    private ResultActions rate(Worker w, String phone, int score, List<String> categories, String comment) throws Exception {
        Map<String, Object> body = new HashMap<>(Map.of("phone", phone, "score", score, "categories", categories));
        if (comment != null) body.put("comment", comment);
        return rate(w, toJson(body));
    }

    private ResultActions remove(Worker w, String phone) throws Exception {
        return mvc.perform(post("/account/worker/directory/rating/remove").header("Authorization", bearer(w))
                .contentType(MediaType.APPLICATION_JSON).content(toJson(Map.of("phone", phone))));
    }

    private JsonNode read(ResultActions result) throws Exception {
        return json.readTree(result.andReturn().getResponse().getContentAsString());
    }

    private void movePreviousRatingBack(Worker w, Duration by) {
        DirectoryAccess access = accessRepository.findById(w.getId()).orElseThrow();
        access.setLastRatingAt(access.getLastRatingAt().minus(by));
        accessRepository.save(access);
    }

    private long entryId(String e164) {
        return entryRepository.findByPhone(e164).orElseThrow().getId();
    }

    private static Instant instant(JsonNode node) {
        return Instant.parse(node.asString());
    }

    // ── Access ───────────────────────────────────────────────────────────────

    @Test
    @DisplayName("The first visit opens the initial access (7 days by default)")
    void firstVisit() throws Exception {
        JsonNode s = statusJson(worker);
        assertThat(s.get("hasAccess").asBoolean()).isTrue();
        assertThat(instant(s.get("accessUntil"))).isCloseTo(Instant.now().plus(Duration.ofDays(7)), within(Duration.ofMinutes(1)));
        assertThat(s.get("nextRatingAt").isNull()).isTrue();
        assertThat(accessRepository.existsById(worker.getId())).isTrue();
    }

    @Test
    @DisplayName("Without initial access, lookups are refused (403) until a new rating, which opens 5 days")
    void ratingOpensAccess() throws Exception {
        setting(SettingKey.DIRECTORY_INITIAL_ACCESS_DAYS, 0);
        assertThat(statusJson(worker).get("hasAccess").asBoolean()).isFalse();
        lookup(worker, PHONE).andExpect(status().isForbidden());

        JsonNode after = read(rate(worker, PHONE, 5).andExpect(status().isOk()));
        assertThat(after.get("hasAccess").asBoolean()).isTrue();
        assertThat(instant(after.get("accessUntil"))).isCloseTo(Instant.now().plus(Duration.ofDays(5)), within(Duration.ofMinutes(1)));
        lookup(worker, PHONE).andExpect(status().isOk());
    }

    @Test
    @DisplayName("Access is not added up: a second new rating counts 5 days from itself")
    void accessNotCumulative() throws Exception {
        setting(SettingKey.DIRECTORY_INITIAL_ACCESS_DAYS, 0);
        rate(worker, PHONE, 5).andExpect(status().isOk());
        movePreviousRatingBack(worker, Duration.ofHours(1));
        JsonNode after = read(rate(worker, OTHER_PHONE, 4).andExpect(status().isOk()));
        assertThat(instant(after.get("accessUntil"))).isCloseTo(Instant.now().plus(Duration.ofDays(5)), within(Duration.ofMinutes(1)));
    }

    @Test
    @DisplayName("Changing an existing rating does not open access")
    void changeDoesNotOpenAccess() throws Exception {
        noWaitBetweenRatings();
        rate(worker, PHONE, 5).andExpect(status().isOk());
        // The first rating opened access: take it back, then change the rating
        DirectoryAccess access = accessRepository.findById(worker.getId()).orElseThrow();
        access.setFirstUseAt(Instant.now().minus(Duration.ofDays(30)));
        access.setLastPublicationAt(Instant.now().minus(Duration.ofDays(30)));
        accessRepository.save(access);

        JsonNode after = read(rate(worker, PHONE, 4).andExpect(status().isOk()));
        assertThat(after.get("hasAccess").asBoolean()).isFalse();
        lookup(worker, PHONE).andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("One rating every 45 minutes (new or changed): the next one is refused (429) until then")
    void waitBetweenRatings() throws Exception {
        rate(worker, PHONE, 5).andExpect(status().isOk());
        rate(worker, OTHER_PHONE, 4).andExpect(status().isTooManyRequests());
        assertThat(ratingRepository.count()).isEqualTo(1);
        assertThat(instant(statusJson(worker).get("nextRatingAt")))
                .isCloseTo(Instant.now().plus(Duration.ofMinutes(45)), within(Duration.ofMinutes(1)));

        movePreviousRatingBack(worker, Duration.ofMinutes(46));
        rate(worker, OTHER_PHONE, 4).andExpect(status().isOk());
    }

    @Test
    @DisplayName("Withdrawing one's rating needs no access")
    void removeWithoutAccess() throws Exception {
        rate(worker, PHONE, 5).andExpect(status().isOk());
        DirectoryAccess access = accessRepository.findById(worker.getId()).orElseThrow();
        access.setFirstUseAt(Instant.now().minus(Duration.ofDays(30)));
        access.setLastPublicationAt(Instant.now().minus(Duration.ofDays(30)));
        accessRepository.save(access);

        remove(worker, PHONE).andExpect(status().isNoContent());
        assertThat(ratingRepository.count()).isZero();
    }

    @Test
    @DisplayName("A locked account cannot use the directory")
    void lockedWorker() throws Exception {
        worker.setLocked(true);
        workerRepository.save(worker);
        lookup(worker, PHONE).andExpect(status().isForbidden());
        rate(worker, PHONE, 5).andExpect(status().isForbidden());
        remove(worker, PHONE).andExpect(status().isForbidden());
        assertThat(ratingRepository.count()).isZero();
    }

    // ── Numbers ──────────────────────────────────────────────────────────────

    @Test
    @DisplayName("Numbers are stored in E.164 form: every way of typing one number gives one entry; any country")
    void numbersNormalized() throws Exception {
        noWaitBetweenRatings();
        Worker other = createWorker("other@venus.test");
        rate(worker, PHONE_LOCAL, 5).andExpect(status().isOk());
        rate(other, "+41 (0)79 123 45 67", 4).andExpect(status().isOk());
        rate(worker, FRENCH_PHONE, 4).andExpect(status().isOk());

        assertThat(jdbc.queryForList("SELECT phone FROM directory_phone_entries ORDER BY phone", String.class))
                .containsExactly("+33612345678", PHONE);
        assertThat(lookupJson(worker, "0041791234567").get("ratings").asInt()).isEqualTo(2);
    }

    @Test
    @DisplayName("Without a prefix: a Swiss number when it is one, otherwise kept as typed (digits only)")
    void numbersWithoutPrefix() throws Exception {
        noWaitBetweenRatings();
        Worker other = createWorker("other@venus.test");
        rate(worker, UNKNOWN_COUNTRY, 5).andExpect(status().isOk());
        rate(other, "0151.234.567.89", 4).andExpect(status().isOk());
        rate(other, PHONE_LOCAL, 5).andExpect(status().isOk());

        assertThat(jdbc.queryForList("SELECT phone FROM directory_phone_entries ORDER BY phone", String.class))
                .containsExactly(PHONE, "015123456789");
        assertThat(lookupJson(worker, "0151-23456789").path("ratings").asInt()).isEqualTo(2);
        // The same number with its prefix is another entry: the country of the other one is unknown
        assertThat(lookupJson(worker, "+49 151 23456789").path("known").asBoolean()).isFalse();
        // Same length as a Swiss number and valid in Switzerland (Basel): read as Swiss, even if it was French
        rate(other, "06 12 34 56 78", 3).andExpect(status().isOk());
        assertThat(entryRepository.findByPhone("+41612345678")).isPresent();
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "   ", "123", "abc", "+41 12", "+999 1234567", "12345", "0612345678901234", "06 12 34 56 7a", "+33 06", "0033 1", "079 123 45 67 89 01 23 45 67 89 01 23 45 6"})
    @DisplayName("Invalid or too long numbers are refused (400), nothing is stored")
    void invalidNumbers(String phone) throws Exception {
        lookup(worker, phone).andExpect(status().isBadRequest());
        rate(worker, phone, 5).andExpect(status().isBadRequest());
        remove(worker, phone).andExpect(status().isBadRequest());
        assertThat(entryRepository.count()).isZero();
    }

    @Test
    @DisplayName("A missing number, or another type, gives 400")
    void missingNumber() throws Exception {
        rate(worker, "{\"score\":5}").andExpect(status().isBadRequest());
        rate(worker, "{\"phone\":[\"+41791234567\"],\"score\":5}").andExpect(status().isBadRequest());
        mvc.perform(post("/account/worker/directory/lookup").header("Authorization", bearer(worker))
                .contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().isBadRequest());
    }

    // ── Rating rules ─────────────────────────────────────────────────────────

    @Test
    @DisplayName("Unknown number: nothing known, no rating")
    void unknownNumber() throws Exception {
        JsonNode result = lookupJson(worker, PHONE);
        assertThat(result.get("known").asBoolean()).isFalse();
        assertThat(result.get("ratings").asInt()).isZero();
        assertThat(result.get("mine").isNull()).isTrue();
        assertThat(entryRepository.count()).as("a lookup stores nothing").isZero();
    }

    @Test
    @DisplayName("One rating per author and number: rating again replaces it")
    void oneRatingPerAuthor() throws Exception {
        noWaitBetweenRatings();
        rate(worker, PHONE, 2).andExpect(status().isOk());
        rate(worker, PHONE_LOCAL, 5).andExpect(status().isOk());
        assertThat(ratingRepository.count()).isEqualTo(1);
        JsonNode result = lookupJson(worker, PHONE);
        assertThat(result.get("ratings").asInt()).isEqualTo(1);
        assertThat(result.get("mine").get("score").asInt()).isEqualTo(5);
    }

    @Test
    @DisplayName("A single negative rating is not shown (nor counted); from two different authors, negatives appear")
    void negativesFromTwo() throws Exception {
        Worker second = createWorker("second@venus.test");
        Worker third = createWorker("third@venus.test");
        rate(worker, PHONE, 5).andExpect(status().isOk());
        rate(second, PHONE, 1).andExpect(status().isOk());

        JsonNode one = lookupJson(third, PHONE);
        assertThat(one.get("ratings").asInt()).isEqualTo(1);
        assertThat(one.get("negative").asInt()).isZero();
        assertThat(one.get("averageScore").asDouble()).isEqualTo(5.0);

        rate(third, PHONE, 2, List.of("HYGIENE"), null).andExpect(status().isOk());
        JsonNode two = lookupJson(worker, PHONE);
        assertThat(two.get("ratings").asInt()).isEqualTo(3);
        assertThat(two.get("positive").asInt()).isEqualTo(1);
        assertThat(two.get("negative").asInt()).isEqualTo(2);
        assertThat(two.get("averageScore").asDouble()).isEqualTo(2.7);
        assertThat(two.get("categories").get("HYGIENE").asInt()).isEqualTo(1);
    }

    @Test
    @DisplayName("The author always sees their own rating, even when it is not shown to others yet")
    void mineAlwaysVisible() throws Exception {
        rate(worker, PHONE, 1).andExpect(status().isOk());
        JsonNode result = lookupJson(worker, PHONE);
        assertThat(result.get("known").asBoolean()).isFalse();
        assertThat(result.get("mine").get("score").asInt()).isEqualTo(1);
    }

    @Test
    @DisplayName("Reviews never say who wrote them nor carry the number")
    void reviewsAnonymous() throws Exception {
        rate(worker, PHONE, 4, List.of(), "Punctual").andExpect(status().isOk());
        String body = lookup(createWorker("reader@venus.test"), PHONE).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertThat(body).contains("Punctual")
                .doesNotContain(worker.getId().toString(), "worker@venus.test", "author", PHONE, "791234567");
    }

    @Test
    @DisplayName("The author can withdraw their rating; a number without ratings is forgotten")
    void removeRating() throws Exception {
        Worker other = createWorker("other@venus.test");
        rate(worker, PHONE, 5).andExpect(status().isOk());
        rate(other, PHONE, 4).andExpect(status().isOk());

        remove(worker, PHONE_LOCAL).andExpect(status().isNoContent());
        remove(worker, PHONE).andExpect(status().isNotFound());
        assertThat(entryRepository.count()).isEqualTo(1);
        remove(other, PHONE).andExpect(status().isNoContent());
        assertThat(entryRepository.count()).isZero();
        remove(other, OTHER_PHONE).andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("Reasons only on ratings of 3 or less; \"other\" needs a comment")
    void reasonsRules() throws Exception {
        noWaitBetweenRatings();
        rate(worker, PHONE, 4, List.of("HYGIENE"), null).andExpect(status().isBadRequest());
        rate(worker, PHONE, 3, List.of("OTHER"), null).andExpect(status().isBadRequest());
        rate(worker, PHONE, 3, List.of("OTHER"), "   ").andExpect(status().isBadRequest());
        assertThat(ratingRepository.count()).isZero();
        rate(worker, PHONE, 3, List.of("OTHER", "NEGOTIATION"), "  Late payment ").andExpect(status().isOk());
        DirectoryRating saved = ratingRepository.findAll().getFirst();
        assertThat(saved.getComment()).isEqualTo("Late payment");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{\"phone\":\"+41791234567\"}",
            "{\"phone\":\"+41791234567\",\"score\":0}",
            "{\"phone\":\"+41791234567\",\"score\":6}",
            "{\"phone\":\"+41791234567\",\"score\":\"five\"}",
            "{\"phone\":\"+41791234567\",\"score\":2,\"categories\":[\"STEALING\"]}",
            "{\"phone\":\"+41791234567\",\"score\":2,\"categories\":[null]}",
            "not json"})
    @DisplayName("Invalid ratings are refused (400), nothing stored")
    void invalidRatings(String body) throws Exception {
        rate(worker, body).andExpect(status().isBadRequest());
        assertThat(ratingRepository.count()).isZero();
    }

    @Test
    @DisplayName("A comment longer than 1000 characters is refused")
    void commentTooLong() throws Exception {
        rate(worker, PHONE, 2, List.of("OTHER"), "x".repeat(1001)).andExpect(status().isBadRequest());
        rate(worker, PHONE, 2, List.of("OTHER"), "x".repeat(1000)).andExpect(status().isOk());
    }

    @Test
    @DisplayName("Lookups are limited per advertiser per day: then 429, other advertisers unaffected")
    void lookupLimit() throws Exception {
        for (int i = 0; i < AbuseProtectionService.DIRECTORY_LOOKUPS_PER_DAY; i++) {
            lookup(worker, PHONE).andExpect(status().isOk());
        }
        lookup(worker, PHONE).andExpect(status().isTooManyRequests());
        lookup(createWorker("other@venus.test"), PHONE).andExpect(status().isOk());
    }

    // ── Moderation ───────────────────────────────────────────────────────────

    @Test
    @DisplayName("Admins see each rating with its number and its author's account, and filter on one advertiser")
    void adminSeesAuthorsAndNumbers() throws Exception {
        Admin admin = createAdmin("admin@venus.test");
        Worker other = createWorker("other@venus.test");
        rate(worker, PHONE, 5).andExpect(status().isOk());
        rate(other, OTHER_PHONE, 2, List.of("DANGEROUS"), null).andExpect(status().isOk());

        JsonNode all = read(mvc.perform(get("/admin/directory/ratings").header("Authorization", bearer(admin)))
                .andExpect(status().isOk()));
        assertThat(all.get("total").asInt()).isEqualTo(2);
        assertThat(all.get("average").asDouble()).isEqualTo(3.5);
        JsonNode newest = all.get("items").get(0);
        assertThat(newest.get("phone").asString()).isEqualTo("+41787654321");
        assertThat(newest.get("author").get("email").asString()).isEqualTo("other@venus.test");

        JsonNode mine = read(mvc.perform(get("/admin/directory/ratings").param("workerId", worker.getId().toString())
                .header("Authorization", bearer(admin))).andExpect(status().isOk()));
        assertThat(mine.get("total").asInt()).isEqualTo(1);
        assertThat(mine.get("items").get(0).get("phone").asString()).isEqualTo(PHONE);
    }

    @Test
    @DisplayName("Grouped by author or by number: counts, hidden counts, mean score; sorted on any column; hidden filter")
    void moderationGroups() throws Exception {
        Admin admin = createAdmin("admin@venus.test");
        noWaitBetweenRatings();
        Worker other = createWorker("other@venus.test");
        rate(worker, PHONE, 5).andExpect(status().isOk());
        rate(worker, OTHER_PHONE, 3).andExpect(status().isOk());
        rate(other, PHONE, 1).andExpect(status().isOk());
        long hiddenId = ratingRepository.findAll().stream().filter(r -> r.getScore() == 1).findFirst().orElseThrow().getId();
        mvc.perform(post("/admin/directory/ratings/" + hiddenId + "/hide").header("Authorization", bearer(admin)))
                .andExpect(status().isOk());

        JsonNode byAuthor = read(mvc.perform(get("/admin/directory/ratings/groups").param("by", "AUTHOR")
                .param("sort", "RATINGS").header("Authorization", bearer(admin))).andExpect(status().isOk()));
        assertThat(byAuthor.get("total").asInt()).isEqualTo(2);
        JsonNode first = byAuthor.get("items").get(0);
        assertThat(first.get("author").get("email").asString()).isEqualTo("worker@venus.test");
        assertThat(first.get("ratings").asInt()).isEqualTo(2);
        assertThat(first.get("average").asDouble()).isEqualTo(4.0);
        assertThat(byAuthor.get("items").get(1).get("hidden").asInt()).isEqualTo(1);

        JsonNode byNumber = read(mvc.perform(get("/admin/directory/ratings/groups").param("by", "NUMBER")
                .param("sort", "AVERAGE").param("desc", "false").header("Authorization", bearer(admin)))
                .andExpect(status().isOk()));
        assertThat(byNumber.get("items").get(0).get("phone").asString()).isEqualTo(PHONE);
        assertThat(byNumber.get("items").get(0).get("average").asDouble()).isEqualTo(3.0);
        assertThat(byNumber.get("items").get(1).get("phone").asString()).isEqualTo("+41787654321");

        JsonNode hiddenOnly = read(mvc.perform(get("/admin/directory/ratings/groups").param("by", "NUMBER")
                .param("hidden", "true").header("Authorization", bearer(admin))).andExpect(status().isOk()));
        assertThat(hiddenOnly.get("total").asInt()).isEqualTo(1);
        assertThat(hiddenOnly.get("items").get(0).get("entryId").asLong()).isEqualTo(entryId(PHONE));
    }

    @Test
    @DisplayName("Search: a phone number, \"#12\" or \"12\" (an entry), other text finds advertisers by pseudo or e-mail (wildcards literal)")
    void moderationSearch() throws Exception {
        Admin admin = createAdmin("admin@venus.test");
        Worker luna = createWorker("luna@venus.test");
        luna.setUsername("Luna_Star");
        workerRepository.save(luna);
        createWorker("lunatic@venus.test"); // matches "luna" but never rated
        rate(worker, PHONE, 5).andExpect(status().isOk());
        rate(luna, OTHER_PHONE, 4).andExpect(status().isOk());
        String token = bearer(admin);
        long otherEntry = entryId("+41787654321");

        for (String q : new String[]{"078 765 43 21", "+41787654321", "#" + otherEntry, " " + otherEntry + " ", "LUNA", "a_s"}) {
            mvc.perform(get("/admin/directory/ratings").param("q", q).header("Authorization", token))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.total").value(1))
                    .andExpect(jsonPath("$.items[0].author.email").value("luna@venus.test"));
        }
        mvc.perform(get("/admin/directory/ratings").param("q", "worker@venus").header("Authorization", token))
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].phone").value(PHONE));
        mvc.perform(get("/admin/directory/ratings/groups").param("by", "NUMBER").param("q", "luna")
                        .header("Authorization", token))
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].phone").value("+41787654321"));

        // Nothing matches: an empty page
        for (String q : new String[]{"%", "nobody", "lunax", "a_x", "w%r", "+41 79 999 99 99", "#999"}) {
            mvc.perform(get("/admin/directory/ratings/groups").param("by", "AUTHOR").param("q", q)
                            .header("Authorization", token))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.total").value(0));
        }
        // An entry plus a search naming another one
        mvc.perform(get("/admin/directory/ratings").param("entryId", String.valueOf(otherEntry)).param("q", "#" + entryId(PHONE))
                .header("Authorization", token)).andExpect(jsonPath("$.total").value(0));

        mvc.perform(get("/admin/directory/ratings").param("q", "x".repeat(101)).header("Authorization", token))
                .andExpect(status().isBadRequest());
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "by=PHONE", "by=author&size=1", "by=AUTHOR&page=-1", "by=AUTHOR&size=101",
            "by=NUMBER&hidden=maybe", "by=AUTHOR&sort=PHONE", "by=AUTHOR&desc=maybe"})
    @DisplayName("Invalid grouping or page gives 400")
    void badGroups(String query) throws Exception {
        mvc.perform(get("/admin/directory/ratings/groups?" + query).header("Authorization", bearer(createAdmin("admin@venus.test"))))
                .andExpect(status().isBadRequest());
    }

    @ParameterizedTest
    @ValueSource(strings = {"page=-1", "size=0", "size=101", "workerId=not-a-uuid", "entryId=x", "hidden=maybe"})
    @DisplayName("Invalid moderation filters give 400")
    void badFilters(String query) throws Exception {
        mvc.perform(get("/admin/directory/ratings?" + query).header("Authorization", bearer(createAdmin("admin@venus.test"))))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("Hide (not counted any more, still seen by its author), show again, delete: all in the admin log")
    void moderationActions() throws Exception {
        Admin admin = createAdmin("admin@venus.test");
        Worker reader = createWorker("reader@venus.test");
        rate(worker, PHONE, 5).andExpect(status().isOk());
        long id = ratingRepository.findAll().getFirst().getId();

        mvc.perform(post("/admin/directory/ratings/" + id + "/hide").header("Authorization", bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"  False accusation \"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.hidden").value(true))
                .andExpect(jsonPath("$.hiddenReason").value("False accusation"));
        assertThat(lookupJson(reader, PHONE).get("ratings").asInt()).isZero();
        assertThat(lookupJson(worker, PHONE).get("mine").get("hidden").asBoolean()).isTrue();

        mvc.perform(post("/admin/directory/ratings/" + id + "/unhide").header("Authorization", bearer(admin)))
                .andExpect(status().isOk());
        assertThat(lookupJson(reader, PHONE).get("ratings").asInt()).isEqualTo(1);

        mvc.perform(post("/admin/directory/ratings/" + id + "/hide").header("Authorization", bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON).content(toJson(Map.of("reason", "x".repeat(501)))))
                .andExpect(status().isBadRequest());
        mvc.perform(delete("/admin/directory/ratings/" + id).header("Authorization", bearer(admin)))
                .andExpect(status().isNoContent());
        assertThat(entryRepository.count()).isZero();
        mvc.perform(delete("/admin/directory/ratings/" + id).header("Authorization", bearer(admin)))
                .andExpect(status().isNotFound());
        mvc.perform(post("/admin/directory/ratings/999/hide").header("Authorization", bearer(admin)))
                .andExpect(status().isNotFound());

        assertThat(jdbc.queryForList("SELECT action_type FROM admin_audit_logs ORDER BY id", String.class))
                .containsExactly("DIRECTORY_RATING_HIDDEN", "DIRECTORY_RATING_SHOWN", "DIRECTORY_RATING_DELETED");
        assertThat(jdbc.queryForList("SELECT details FROM admin_audit_logs", String.class))
                .as("the number never goes in the log").noneMatch(d -> d.contains("791234567"));
    }

    // ── Accounts ─────────────────────────────────────────────────────────────

    @Test
    @DisplayName("Deleting an account keeps its ratings, without an author, and removes its access")
    void accountDeletion() throws Exception {
        Admin admin = createAdmin("admin@venus.test");
        rate(worker, PHONE, 5).andExpect(status().isOk());
        tx.executeWithoutResult(t -> userCleanupService.deleteUserCompletely(workerRepository.findById(worker.getId()).orElseThrow()));

        assertThat(accessRepository.existsById(worker.getId())).isFalse();
        assertThat(lookupJson(createWorker("reader@venus.test"), PHONE).get("ratings").asInt()).isEqualTo(1);
        mvc.perform(get("/admin/directory/ratings").header("Authorization", bearer(admin)))
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].author").isEmpty());
        mvc.perform(get("/admin/directory/ratings/groups").param("by", "AUTHOR").header("Authorization", bearer(admin)))
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].author").isEmpty());
    }
}
