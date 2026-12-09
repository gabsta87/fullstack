package com.directory;

import com.directory.repository.PhoneEntryRepository;
import com.directory.repository.RatingRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class DirectoryApiTest {

    private static final String KEY = "test-api-key-0123456789-0123456789-abcdef";

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired JdbcTemplate jdbc;
    @Autowired RatingRepository ratingRepository;
    @Autowired PhoneEntryRepository entryRepository;

    @BeforeEach
    void wipe() {
        ratingRepository.deleteAll();
        entryRepository.deleteAll();
    }

    // ── Helpers ──────────────────────────────────────────────────────────────

    /** What the browser sends: SHA-256 of the normalized number. */
    static String phone(String number) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(number.getBytes(StandardCharsets.UTF_8)));
    }

    /** A fresh author pseudonym (each test gets its own, so the lookup limit never leaks between tests). */
    static String author() {
        return "a_" + UUID.randomUUID().toString().replace("-", "");
    }

    private MockHttpServletRequestBuilder withKey(MockHttpServletRequestBuilder req) {
        return req.header("X-Directory-Key", KEY).contentType(MediaType.APPLICATION_JSON);
    }

    private ResultActions rate(String phoneHash, String author, int score, List<String> categories, String comment) throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("phoneHash", phoneHash);
        body.put("authorRef", author);
        body.put("score", score);
        body.put("categories", categories);
        body.put("comment", comment);
        return mvc.perform(withKey(put("/api/v1/ratings")).content(json.writeValueAsString(body)));
    }

    private JsonNode lookup(String phoneHash, String author) throws Exception {
        String body = mvc.perform(withKey(post("/api/v1/lookup"))
                        .content(json.writeValueAsString(Map.of("phoneHash", phoneHash, "authorRef", author))))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return json.readTree(body);
    }

    // ── Security ─────────────────────────────────────────────────────────────

    @Test
    @DisplayName("Without the server key, or with a wrong one: 401 everywhere; the health check stays open")
    void keyRequired() throws Exception {
        String body = json.writeValueAsString(Map.of("phoneHash", phone("+41791234567"), "authorRef", author()));
        mvc.perform(post("/api/v1/lookup").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/api/v1/lookup").header("X-Directory-Key", KEY + "x")
                .contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/moderation/ratings")).andExpect(status().isUnauthorized());
        mvc.perform(delete("/api/v1/moderation/ratings/1").header("X-Directory-Key", "")).andExpect(status().isUnauthorized());
        mvc.perform(get("/health")).andExpect(status().isOk());
        mvc.perform(withKey(get("/does-not-exist"))).andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("With DIRECTORY_API_KEY set: no pairing, and the key cannot be changed through the API")
    void noPairingWithEnvironmentKey() throws Exception {
        String key = "venus-generated-key-0123456789_abcdefghijklmnop";
        mvc.perform(post("/api/v1/pair").contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("code", "AAAABBBBCCCC", "key", key)))).andExpect(status().isConflict());
        mvc.perform(withKey(put("/api/v1/partner/key")).content(json.writeValueAsString(Map.of("key", key))))
                .andExpect(status().isConflict());
        mvc.perform(post("/api/v1/lookup").header("X-Directory-Key", key).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("phoneHash", phone("+41791234567"), "authorRef", author()))))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("Neither the number nor the browser's hash is stored: only a keyed HMAC of it")
    void nothingReadableStored() throws Exception {
        String hash = phone("+41791234567");
        rate(hash, author(), 4, List.of(), "Polite").andExpect(status().isCreated());

        String stored = jdbc.queryForObject("select phone_key from phone_entries", String.class);
        assertThat(stored).hasSize(64).isNotEqualTo(hash).doesNotContain("41791234567");
        // Same number, same key: lookups find it
        assertThat(lookup(hash, author()).get("known").asBoolean()).isTrue();
    }

    // ── Ratings and lookups ──────────────────────────────────────────────────

    @Test
    @DisplayName("Unknown number: nothing known, no rating")
    void unknownNumber() throws Exception {
        JsonNode result = lookup(phone("+33600000000"), author());
        assertThat(result.get("known").asBoolean()).isFalse();
        assertThat(result.get("ratings").asInt()).isZero();
        assertThat(result.get("reviews")).isEmpty();
    }

    @Test
    @DisplayName("One rating per author and number: rating again replaces it")
    void oneRatingPerAuthor() throws Exception {
        String hash = phone("+41790000001");
        String me = author();
        rate(hash, me, 5, List.of(), "Very kind").andExpect(status().isCreated());
        rate(hash, me, 3, List.of("NEGOTIATION"), "Haggled a lot").andExpect(status().isOk());

        JsonNode result = lookup(hash, author());
        assertThat(result.get("ratings").asInt()).isEqualTo(1);
        assertThat(result.get("neutral").asInt()).isEqualTo(1);
        assertThat(result.get("reviews").get(0).get("comment").asString()).isEqualTo("Haggled a lot");
        assertThat(ratingRepository.count()).isEqualTo(1);
    }

    @Test
    @DisplayName("A single negative rating is not shown (nor counted); from two different authors, negatives appear")
    void negativesFromTwo() throws Exception {
        String hash = phone("+41790000002");
        rate(hash, author(), 5, List.of(), "Fine").andExpect(status().isCreated());
        rate(hash, author(), 1, List.of("VIOLENCE"), "Hit me").andExpect(status().isCreated());

        JsonNode one = lookup(hash, author());
        assertThat(one.get("ratings").asInt()).isEqualTo(1);
        assertThat(one.get("negative").asInt()).isZero();
        assertThat(one.get("categories").has("VIOLENCE")).isFalse();
        assertThat(one.toString()).doesNotContain("Hit me");

        rate(hash, author(), 2, List.of("VIOLENCE", "THEFT"), null).andExpect(status().isCreated());
        JsonNode two = lookup(hash, author());
        assertThat(two.get("ratings").asInt()).isEqualTo(3);
        assertThat(two.get("positive").asInt()).isEqualTo(1);
        assertThat(two.get("negative").asInt()).isEqualTo(2);
        assertThat(two.get("categories").get("VIOLENCE").asInt()).isEqualTo(2);
        assertThat(two.get("averageScore").asDouble()).isEqualTo(2.7);
        assertThat(two.toString()).contains("Hit me");
    }

    @Test
    @DisplayName("The author always sees their own rating, even when it is not shown to others yet")
    void mineAlwaysVisible() throws Exception {
        String hash = phone("+41790000003");
        String me = author();
        rate(hash, me, 1, List.of("HARASSMENT"), null).andExpect(status().isCreated());

        JsonNode result = lookup(hash, me);
        assertThat(result.get("known").asBoolean()).isFalse(); // a single negative: nothing public
        assertThat(result.get("mine").get("score").asInt()).isEqualTo(1);
        assertThat(lookup(hash, author()).get("mine").isNull()).isTrue();
    }

    @Test
    @DisplayName("Reviews never say who wrote them")
    void reviewsAnonymous() throws Exception {
        String hash = phone("+41790000004");
        String writer = author();
        rate(hash, writer, 4, List.of(), "OK").andExpect(status().isCreated());
        assertThat(lookup(hash, author()).toString()).doesNotContain(writer);
    }

    @Test
    @DisplayName("The author can withdraw their rating; a number without ratings is forgotten")
    void removeRating() throws Exception {
        String hash = phone("+41790000005");
        String me = author();
        rate(hash, me, 4, List.of(), null).andExpect(status().isCreated());
        String body = json.writeValueAsString(Map.of("phoneHash", hash, "authorRef", me));
        mvc.perform(withKey(post("/api/v1/ratings/remove")).content(body)).andExpect(status().isNoContent());
        assertThat(entryRepository.count()).isZero();
        mvc.perform(withKey(post("/api/v1/ratings/remove")).content(body)).andExpect(status().isNotFound());
    }

    // ── Validation ───────────────────────────────────────────────────────────

    @Test
    @DisplayName("Reasons only on ratings of 3 or less; \"other\" needs a comment")
    void reasonsRules() throws Exception {
        String hash = phone("+41790000006");
        rate(hash, author(), 5, List.of("HYGIENE"), null).andExpect(status().isBadRequest());
        rate(hash, author(), 2, List.of("OTHER"), null).andExpect(status().isBadRequest());
        rate(hash, author(), 2, List.of("OTHER"), "   ").andExpect(status().isBadRequest());
        rate(hash, author(), 2, List.of("OTHER"), "Something else").andExpect(status().isCreated());
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {
            "{}",
            "{\"phoneHash\":\"+41791234567\",\"authorRef\":\"a_0123456789abcdef\",\"score\":3}",
            "{\"phoneHash\":\"ABCDEF\",\"authorRef\":\"a_0123456789abcdef\",\"score\":3}",
            "{\"phoneHash\":\"%s\",\"authorRef\":\"short\",\"score\":3}",
            "{\"phoneHash\":\"%s\",\"authorRef\":\"a_0123456789abcdef\",\"score\":0}",
            "{\"phoneHash\":\"%s\",\"authorRef\":\"a_0123456789abcdef\",\"score\":6}",
            "{\"phoneHash\":\"%s\",\"authorRef\":\"a_0123456789abcdef\"}",
            "{\"phoneHash\":\"%s\",\"authorRef\":\"a_0123456789abcdef\",\"score\":2,\"categories\":[\"NOT_A_REASON\"]}",
            "{\"phoneHash\":\"%s\",\"authorRef\":\"a_0123456789abcdef\",\"score\":\"two\"}",
            "{\"phoneHash\":\"%s\",\"authorRef\":\"a_0123456789abcdef\",\"score\":3,\"comment\":\"%c\"}",
            "not json"
    })
    @DisplayName("Invalid ratings: 400, nothing stored")
    void invalidRatings(String template) throws Exception {
        String body = template.replace("%s", phone("+41790000007")).replace("%c", "x".repeat(1001));
        mvc.perform(withKey(put("/api/v1/ratings")).content(body)).andExpect(status().isBadRequest());
        assertThat(ratingRepository.count()).isZero();
    }

    @Test
    @DisplayName("Lookups are limited per author per day (5 in tests): then 429, other authors unaffected")
    void lookupLimit() throws Exception {
        String hash = phone("+41790000008");
        String me = author();
        for (int i = 0; i < 5; i++) lookup(hash, me);
        mvc.perform(withKey(post("/api/v1/lookup"))
                        .content(json.writeValueAsString(Map.of("phoneHash", hash, "authorRef", me))))
                .andExpect(status().isTooManyRequests());
        lookup(hash, author());
    }

    // ── Moderation ───────────────────────────────────────────────────────────

    @Test
    @DisplayName("Moderation: all ratings of an author (with their pseudonym), hide, show again, delete")
    void moderation() throws Exception {
        String writer = author();
        String a = phone("+41790000010");
        String b = phone("+41790000011");
        rate(a, writer, 1, List.of("THEFT"), "Stole my phone").andExpect(status().isCreated());
        rate(b, writer, 5, List.of(), "Lovely").andExpect(status().isCreated());
        rate(a, author(), 2, List.of("THEFT"), null).andExpect(status().isCreated());

        JsonNode page = json.readTree(mvc.perform(withKey(get("/api/v1/moderation/ratings").param("authorRef", writer)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        assertThat(page.get("total").asLong()).isEqualTo(2);
        assertThat(page.get("items").get(0).get("authorRef").asString()).isEqualTo(writer);
        assertThat(page.get("average").asDouble()).isEqualTo(3.0); // (1 + 5) / 2, over every page
        long entryA = page.get("items").get(1).get("entryId").asLong();
        mvc.perform(withKey(get("/api/v1/moderation/ratings").param("entryId", String.valueOf(entryA))))
                .andExpect(jsonPath("$.total").value(2)).andExpect(jsonPath("$.average").value(1.5));
        long theft = page.get("items").get(1).get("id").asLong();

        mvc.perform(withKey(post("/api/v1/moderation/ratings/" + theft + "/hide"))
                        .content("{\"reason\":\"Unverifiable accusation\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.hidden").value(true));
        // Hidden: not counted, so only one negative is left on that number -> nothing negative shown
        JsonNode afterHide = lookup(a, author());
        assertThat(afterHide.get("negative").asInt()).isZero();
        assertThat(afterHide.toString()).doesNotContain("Stole my phone");
        // The author still sees it, marked as hidden
        assertThat(lookup(a, writer).get("mine").get("hidden").asBoolean()).isTrue();

        mvc.perform(withKey(post("/api/v1/moderation/ratings/" + theft + "/unhide"))).andExpect(status().isOk());
        assertThat(lookup(a, author()).get("negative").asInt()).isEqualTo(2);

        mvc.perform(withKey(delete("/api/v1/moderation/ratings/" + theft))).andExpect(status().isNoContent());
        mvc.perform(withKey(delete("/api/v1/moderation/ratings/" + theft))).andExpect(status().isNotFound());
        mvc.perform(withKey(get("/api/v1/moderation/ratings").param("hidden", "true")))
                .andExpect(jsonPath("$.total").value(0)).andExpect(jsonPath("$.average").doesNotExist());
    }

    @Test
    @DisplayName("Moderation grouped by author or by number: counts, hidden counts, mean score; the hidden filter applies")
    void moderationGroups() throws Exception {
        String writer = author();
        String other = author();
        String a = phone("+41790000020");
        String b = phone("+41790000021");
        rate(a, writer, 1, List.of("THEFT"), "Stole my phone").andExpect(status().isCreated());
        rate(b, writer, 5, List.of(), "Lovely").andExpect(status().isCreated());
        rate(a, other, 2, List.of("THEFT"), null).andExpect(status().isCreated());

        JsonNode byAuthor = json.readTree(mvc.perform(withKey(get("/api/v1/moderation/ratings/groups").param("by", "AUTHOR")))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        assertThat(byAuthor.get("total").asLong()).isEqualTo(2);
        JsonNode mine = null;
        for (JsonNode g : byAuthor.get("items")) if (writer.equals(g.get("authorRef").asString())) mine = g;
        assertThat(mine).isNotNull();
        assertThat(mine.get("ratings").asLong()).isEqualTo(2);
        assertThat(mine.get("average").asDouble()).isEqualTo(3.0);
        assertThat(mine.get("hidden").asLong()).isZero();
        assertThat(mine.get("entryId").isNull()).isTrue();

        JsonNode byNumber = json.readTree(mvc.perform(withKey(get("/api/v1/moderation/ratings/groups").param("by", "NUMBER")))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        assertThat(byNumber.get("total").asLong()).isEqualTo(2);
        JsonNode numberA = null;
        for (JsonNode g : byNumber.get("items")) if (g.get("ratings").asLong() == 2) numberA = g;
        assertThat(numberA).isNotNull();
        assertThat(numberA.get("average").asDouble()).isEqualTo(1.5);
        assertThat(numberA.get("authorRef").isNull()).isTrue();

        // Hide one rating of number A: counted as hidden, and only that group with hidden=true
        long entryA = numberA.get("entryId").asLong();
        long theft = json.readTree(mvc.perform(withKey(get("/api/v1/moderation/ratings").param("authorRef", writer)
                        .param("entryId", String.valueOf(entryA)))).andReturn().getResponse().getContentAsString())
                .get("items").get(0).get("id").asLong();
        mvc.perform(withKey(post("/api/v1/moderation/ratings/" + theft + "/hide"))).andExpect(status().isOk());
        mvc.perform(withKey(get("/api/v1/moderation/ratings/groups").param("by", "NUMBER").param("hidden", "true")))
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].entryId").value(entryA))
                .andExpect(jsonPath("$.items[0].ratings").value(1))
                .andExpect(jsonPath("$.items[0].hidden").value(1));
        mvc.perform(withKey(get("/api/v1/moderation/ratings/groups").param("by", "AUTHOR").param("hidden", "false")))
                .andExpect(jsonPath("$.total").value(2));
    }

    @Test
    @DisplayName("Grouped list sorted on any column (both ways, ties by key); filtered on some authors or one number")
    void moderationGroupsSortAndFilter() throws Exception {
        String one = author();
        String two = author();
        String three = author();
        String a = phone("+41790000030");
        String b = phone("+41790000031");
        String c = phone("+41790000032");
        rate(a, one, 1, List.of("THEFT"), null).andExpect(status().isCreated());
        rate(b, one, 2, List.of("THEFT"), null).andExpect(status().isCreated());
        rate(c, one, 3, List.of(), null).andExpect(status().isCreated());
        rate(a, two, 5, List.of(), null).andExpect(status().isCreated());
        rate(a, three, 4, List.of(), null).andExpect(status().isCreated());
        rate(b, three, 4, List.of(), null).andExpect(status().isCreated());

        mvc.perform(withKey(get("/api/v1/moderation/ratings/groups").param("by", "AUTHOR").param("sort", "RATINGS")))
                .andExpect(jsonPath("$.items[0].authorRef").value(one))
                .andExpect(jsonPath("$.items[1].authorRef").value(three))
                .andExpect(jsonPath("$.items[2].authorRef").value(two));
        mvc.perform(withKey(get("/api/v1/moderation/ratings/groups").param("by", "AUTHOR").param("sort", "AVERAGE")
                        .param("desc", "false")))
                .andExpect(jsonPath("$.items[0].authorRef").value(one))
                .andExpect(jsonPath("$.items[2].authorRef").value(two));
        // Numbers: a (1, 5, 4) has the best mean; b and c (3 each) follow, by entry id
        JsonNode numbers = json.readTree(mvc.perform(withKey(get("/api/v1/moderation/ratings/groups").param("by", "NUMBER")
                .param("sort", "AVERAGE"))).andReturn().getResponse().getContentAsString()).get("items");
        assertThat(numbers.get(0).get("ratings").asLong()).isEqualTo(3);
        assertThat(numbers.get(1).get("entryId").asLong()).isLessThan(numbers.get(2).get("entryId").asLong());
        long hiddenId = json.readTree(mvc.perform(withKey(get("/api/v1/moderation/ratings").param("authorRef", two)))
                .andReturn().getResponse().getContentAsString()).get("items").get(0).get("id").asLong();
        mvc.perform(withKey(post("/api/v1/moderation/ratings/" + hiddenId + "/hide"))).andExpect(status().isOk());
        mvc.perform(withKey(get("/api/v1/moderation/ratings/groups").param("by", "AUTHOR").param("sort", "HIDDEN")))
                .andExpect(jsonPath("$.items[0].authorRef").value(two));

        // Some authors only (Venus found them by name or e-mail), in both groupings and in the flat list
        mvc.perform(withKey(get("/api/v1/moderation/ratings/groups").param("by", "AUTHOR")
                        .param("authorRef", one).param("authorRef", two)))
                .andExpect(jsonPath("$.total").value(2));
        mvc.perform(withKey(get("/api/v1/moderation/ratings/groups").param("by", "NUMBER").param("authorRef", two)))
                .andExpect(jsonPath("$.total").value(1));
        mvc.perform(withKey(get("/api/v1/moderation/ratings").param("authorRef", one).param("authorRef", three)))
                .andExpect(jsonPath("$.total").value(5));
        // One number: its authors
        long entryA = json.readTree(mvc.perform(withKey(get("/api/v1/moderation/ratings").param("authorRef", two)))
                .andReturn().getResponse().getContentAsString()).get("items").get(0).get("entryId").asLong();
        mvc.perform(withKey(get("/api/v1/moderation/ratings/groups").param("by", "AUTHOR").param("entryId", String.valueOf(entryA))))
                .andExpect(jsonPath("$.total").value(3));

        // Hostile input
        mvc.perform(withKey(get("/api/v1/moderation/ratings/groups").param("by", "AUTHOR").param("sort", "PHONE")))
                .andExpect(status().isBadRequest());
        mvc.perform(withKey(get("/api/v1/moderation/ratings/groups").param("by", "AUTHOR").param("authorRef", "bad ref")))
                .andExpect(status().isBadRequest());
        var tooMany = get("/api/v1/moderation/ratings/groups").param("by", "AUTHOR");
        for (int i = 0; i <= 100; i++) tooMany.param("authorRef", "author-ref-" + String.format("%06d", i));
        mvc.perform(withKey(tooMany)).andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("Grouped moderation list: missing or unknown grouping, bad pages give 400; no key gives 401")
    void moderationGroupsBadInput() throws Exception {
        mvc.perform(get("/api/v1/moderation/ratings/groups").param("by", "AUTHOR")).andExpect(status().isUnauthorized());
        mvc.perform(withKey(get("/api/v1/moderation/ratings/groups"))).andExpect(status().isBadRequest());
        mvc.perform(withKey(get("/api/v1/moderation/ratings/groups").param("by", "PHONE"))).andExpect(status().isBadRequest());
        mvc.perform(withKey(get("/api/v1/moderation/ratings/groups").param("by", "AUTHOR").param("size", "1000")))
                .andExpect(status().isBadRequest());
        mvc.perform(withKey(get("/api/v1/moderation/ratings/groups").param("by", "NUMBER").param("page", "-1")))
                .andExpect(status().isBadRequest());
        mvc.perform(withKey(get("/api/v1/moderation/ratings/groups").param("by", "NUMBER").param("hidden", "maybe")))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("Moderation: bad pages, bad pseudonyms and bad ids give 400, never 500")
    void moderationBadInput() throws Exception {
        mvc.perform(withKey(get("/api/v1/moderation/ratings").param("size", "1000"))).andExpect(status().isBadRequest());
        mvc.perform(withKey(get("/api/v1/moderation/ratings").param("page", "-1"))).andExpect(status().isBadRequest());
        mvc.perform(withKey(get("/api/v1/moderation/ratings").param("authorRef", "' or 1=1 --")))
                .andExpect(status().isBadRequest());
        mvc.perform(withKey(post("/api/v1/moderation/ratings/abc/hide"))).andExpect(status().isBadRequest());
        mvc.perform(withKey(post("/api/v1/moderation/ratings/1/hide")).content("{\"reason\":\"" + "x".repeat(501) + "\"}"))
                .andExpect(status().isBadRequest());
    }
}
