package com.directory;

import com.directory.service.PairingService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.util.AopTestUtils;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.ObjectMapper;

import java.time.Instant;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Without DIRECTORY_API_KEY: Venus pairs with the one-time code of the logs. Each test starts unpaired. */
@SpringBootTest(properties = {
        "directory.api-key=",
        "spring.datasource.url=jdbc:h2:mem:pairing;MODE=MySQL;DB_CLOSE_DELAY=-1"
})
@AutoConfigureMockMvc
@ActiveProfiles("test")
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
@ExtendWith(OutputCaptureExtension.class)
class PairingTest {

    private static final String KEY = "venus-generated-key-0123456789_abcdefghijklmnop";
    private static final String NEW_KEY = "venus-renewed-key-0123456789_abcdefghijklmnopq";
    private static final String LOOKUP = "{\"phoneHash\":\"" + "a".repeat(64) + "\",\"authorRef\":\"author_0123456789abcdef\"}";

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired JdbcTemplate jdbc;
    @Autowired PairingService pairing;

    /** The service behind its transactional proxy (its fields hold the state). */
    private Object target() {
        return AopTestUtils.getTargetObject(pairing);
    }

    /** The code as written in the logs (the test reads it from the service instead). */
    private String currentCode() {
        return (String) ReflectionTestUtils.getField(target(), "code");
    }

    private ResultActions pair(String code, String key) throws Exception {
        return mvc.perform(post("/api/v1/pair").contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("code", code, "key", key))));
    }

    private ResultActions lookupWith(String key) throws Exception {
        return mvc.perform(post("/api/v1/lookup").header("X-Directory-Key", key)
                .contentType(MediaType.APPLICATION_JSON).content(LOOKUP));
    }

    @Test
    @DisplayName("Unpaired: a code is ready, the API refuses every key; the code pairs once and only the key's hash is kept")
    void pairOnce() throws Exception {
        String code = currentCode();
        assertThat(code).matches("[A-HJKMNP-Z2-9]{12}");
        lookupWith(KEY).andExpect(status().isUnauthorized());

        // Typed by hand: lowercase and dashes are fine
        String typed = (code.substring(0, 4) + "-" + code.substring(4, 8) + "-" + code.substring(8)).toLowerCase();
        pair(typed, KEY).andExpect(status().isOk());

        lookupWith(KEY).andExpect(status().isOk());
        lookupWith(NEW_KEY).andExpect(status().isUnauthorized());
        String stored = jdbc.queryForObject("SELECT key_hash FROM partner", String.class);
        assertThat(stored).hasSize(64).doesNotContain(KEY);

        // The code is spent, and nobody else can pair
        pair(code, NEW_KEY).andExpect(status().isConflict());
        lookupWith(NEW_KEY).andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("Wrong code: 403, nothing paired")
    void wrongCode() throws Exception {
        pair("AAAA-BBBB-CCCC", KEY).andExpect(status().isForbidden());
        lookupWith(KEY).andExpect(status().isUnauthorized());
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM partner", Integer.class)).isZero();
    }

    @Test
    @DisplayName("Expired code: 410 and a new code in the logs, which pairs (no restart)")
    void expiredCode(CapturedOutput output) throws Exception {
        String old = currentCode();
        ReflectionTestUtils.setField(target(), "codeExpiresAt", Instant.now().minusSeconds(1));

        pair(old, KEY).andExpect(status().isGone());
        String fresh = currentCode();
        assertThat(fresh).isNotEqualTo(old);
        assertThat(output.getOut()).contains("PAIRING code " + fresh.substring(0, 4) + "-" + fresh.substring(4, 8));

        pair(old, KEY).andExpect(status().isForbidden());
        pair(fresh, KEY).andExpect(status().isOk());
    }

    @Test
    @DisplayName("Too many attempts: 429, even with the right code")
    void attemptsLimited() throws Exception {
        for (int i = 0; i < 10; i++) pair("WRONG-CODE-" + i, KEY).andExpect(status().isForbidden());
        pair(currentCode(), KEY).andExpect(status().isTooManyRequests());
    }

    @Test
    @DisplayName("Invalid pairing requests: 400")
    void invalidRequests() throws Exception {
        String code = currentCode();
        for (String key : new String[]{"short", "x".repeat(129), "has spaces in it 0123456789 0123456789 012345", "é".repeat(50)}) {
            pair(code, key).andExpect(status().isBadRequest());
        }
        pair("C".repeat(33), KEY).andExpect(status().isBadRequest());
        mvc.perform(post("/api/v1/pair").contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().isBadRequest());
        mvc.perform(post("/api/v1/pair").contentType(MediaType.APPLICATION_JSON).content("not json")).andExpect(status().isBadRequest());
        // Still pairable
        pair(code, KEY).andExpect(status().isOk());
    }

    @Test
    @DisplayName("Reset (command reset-pairing): the paired key is refused and a new pairing is possible")
    void reset(CapturedOutput output) throws Exception {
        String code = currentCode();
        pair(code, KEY).andExpect(status().isOk());

        assertThat(pairing.reset()).isTrue();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM partner", Integer.class)).isZero();
        lookupWith(KEY).andExpect(status().isUnauthorized());
        assertThat(output.getOut()).contains("SECURITY pairing reset");

        // The spent code gives a new one (as a restart would), which pairs the new key
        pair(code, NEW_KEY).andExpect(status().isGone());
        pair(currentCode(), NEW_KEY).andExpect(status().isOk());
        lookupWith(NEW_KEY).andExpect(status().isOk());
        lookupWith(KEY).andExpect(status().isUnauthorized());
        assertThat(pairing.reset()).isTrue();
        assertThat(pairing.reset()).isFalse();
    }

    @Test
    @DisplayName("Venus renews its key with the current one; the old key stops working")
    void changeKey() throws Exception {
        pair(currentCode(), KEY).andExpect(status().isOk());
        String body = json.writeValueAsString(Map.of("key", NEW_KEY));

        mvc.perform(put("/api/v1/partner/key").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isUnauthorized());
        mvc.perform(put("/api/v1/partner/key").header("X-Directory-Key", NEW_KEY)
                .contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isUnauthorized());
        mvc.perform(put("/api/v1/partner/key").header("X-Directory-Key", KEY)
                .contentType(MediaType.APPLICATION_JSON).content("{\"key\":\"short\"}")).andExpect(status().isBadRequest());
        mvc.perform(put("/api/v1/partner/key").header("X-Directory-Key", KEY)
                .contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isNoContent());

        lookupWith(KEY).andExpect(status().isUnauthorized());
        lookupWith(NEW_KEY).andExpect(status().isOk());
    }
}
