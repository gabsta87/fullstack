package com.serv.features;

import com.serv.database.entities.Admin;
import com.serv.database.entities.DirectoryConfig;
import com.serv.database.repositories.DirectoryConfigRepository;
import com.serv.services.directory.DirectoryKeys;
import com.serv.support.IntegrationTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.JsonNode;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Without DIRECTORY_API_KEY / DIRECTORY_AUTHOR_KEY: an admin pairs Venus with the directory's one-time code. */
@TestPropertySource(properties = {"app.directory.api-key=", "app.directory.author-key="})
class DirectoryPairingTest extends IntegrationTest {

    private static final String URL = "https://directory.example.org";
    private static final String CODE = "abcd-efgh-jkmn";

    @Autowired private DirectoryConfigRepository configRepository;
    @Autowired private DirectoryKeys keys;

    private Admin admin;

    @BeforeEach
    void setUp() {
        admin = createAdmin("admin@venus.test");
    }

    private ResultActions pair(String url, String code) throws Exception {
        return mvc.perform(post("/admin/directory/pair").header("Authorization", bearer(admin))
                .contentType(MediaType.APPLICATION_JSON).content(toJson(Map.of("url", url, "code", code))));
    }

    private DirectoryConfig stored() {
        return configRepository.findById(DirectoryConfig.SINGLE_ROW_ID).orElseThrow();
    }

    private String pairedKey() throws Exception {
        ArgumentCaptor<String> key = ArgumentCaptor.forClass(String.class);
        pair(URL, CODE).andExpect(status().isOk());
        verify(directoryClient, atLeastOnce()).pair(eq(URL), eq(CODE), key.capture());
        return key.getValue();
    }

    @Test
    @DisplayName("Pairing: Venus draws the key, stores it once accepted, never returns it; the authors' key is drawn once")
    void pairs() throws Exception {
        assertThat(keys.hasApiKey()).isFalse();
        assertThat(keys.hasAuthorKey()).isFalse();

        ArgumentCaptor<String> key = ArgumentCaptor.forClass(String.class);
        String response = pair(URL + "/", CODE).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        verify(directoryClient).pair(eq(URL), eq(CODE), key.capture());

        assertThat(key.getValue()).matches("[A-Za-z0-9_-]{43}");
        assertThat(keys.apiKey()).isEqualTo(key.getValue());
        assertThat(keys.hasAuthorKey()).isTrue();
        assertThat(response).doesNotContain(key.getValue()).doesNotContain(keys.authorKey());
        JsonNode config = json.readTree(response);
        assertThat(config.get("url").asString()).isEqualTo(URL);
        assertThat(config.get("keyFromEnvironment").asBoolean()).isFalse();
        assertThat(config.get("pairedAt").isNull()).isFalse();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM admin_audit_logs WHERE action_type = 'DIRECTORY_PAIRED'",
                Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT details FROM admin_audit_logs WHERE action_type = 'DIRECTORY_PAIRED'",
                String.class)).doesNotContain(key.getValue());
    }

    @Test
    @DisplayName("The configuration tells whether the directory accepts the key (asked only when it answers)")
    void keyAcceptedInConfig() throws Exception {
        pairedKey();
        when(directoryClient.isHealthy(URL)).thenReturn(true);
        when(directoryClient.keyAccepted(URL)).thenReturn(true);
        mvc.perform(get("/admin/directory/config").header("Authorization", bearer(admin)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.keyAccepted").value(true));
        when(directoryClient.keyAccepted(URL)).thenReturn(false);
        mvc.perform(get("/admin/directory/config").header("Authorization", bearer(admin)))
                .andExpect(jsonPath("$.keyAccepted").value(false));
        when(directoryClient.isHealthy(URL)).thenReturn(false);
        mvc.perform(get("/admin/directory/config").header("Authorization", bearer(admin)))
                .andExpect(jsonPath("$.reachable").value(false)).andExpect(jsonPath("$.keyAccepted").isEmpty());
    }

    @Test
    @DisplayName("A refused pairing (wrong or expired code, already paired…) is passed on and stores nothing")
    void refusedPairing() throws Exception {
        doThrow(new ResponseStatusException(HttpStatus.GONE, "expired")).when(directoryClient).pair(any(), any(), any());
        pair(URL, CODE).andExpect(status().isGone());
        doThrow(new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT, "wrong")).when(directoryClient).pair(any(), any(), any());
        pair(URL, CODE).andExpect(status().isUnprocessableContent());
        assertThat(configRepository.findById(DirectoryConfig.SINGLE_ROW_ID)).isEmpty();
        assertThat(keys.hasApiKey()).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "ABCD-EFGH-JKM", "ABCD-EFGH-JKMNP", "ABCD_EFGH_JKMN", "ABCD-EFGH-JKM!", "ÀBCD-EFGH-JKMN",
            "ABCD-EFGH-JKMN-----------------------------------------"})
    @DisplayName("Invalid codes: 400, the directory is not called")
    void invalidCodes(String code) throws Exception {
        pair(URL, code).andExpect(status().isBadRequest());
        verify(directoryClient, never()).pair(any(), any(), any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "   ", "http://directory.example.org", "https://user:pw@directory.example.org", "not a url"})
    @DisplayName("Invalid addresses: 400, the directory is not called")
    void invalidAddresses(String url) throws Exception {
        pair(url, CODE).andExpect(status().isBadRequest());
        verify(directoryClient, never()).pair(any(), any(), any());
    }

    @Test
    @DisplayName("A new address drops the key (never sent elsewhere); the authors' key is kept")
    void newAddressDropsKey() throws Exception {
        pairedKey();
        String authorKey = keys.authorKey();
        mvc.perform(put("/admin/directory/config").header("Authorization", bearer(admin))
                .contentType(MediaType.APPLICATION_JSON).content(toJson(Map.of("url", "https://other.example.org"))))
                .andExpect(status().isOk());
        assertThat(keys.hasApiKey()).isFalse();
        assertThat(stored().getPairedAt()).isNull();
        assertThat(stored().getKeyChangedAt()).isNull();
        assertThat(keys.authorKey()).isEqualTo(authorKey);

        // Pairing again keeps the same pseudonyms
        pair("https://other.example.org", CODE).andExpect(status().isOk());
        assertThat(keys.authorKey()).isEqualTo(authorKey);
    }

    @Test
    @DisplayName("Renewing the key: the directory gets the new one, Venus keeps it; without pairing: 409")
    void renewKey() throws Exception {
        mvc.perform(post("/admin/directory/renew-key").header("Authorization", bearer(admin))).andExpect(status().isConflict());
        verify(directoryClient, never()).changeKey(any(), any());

        String first = pairedKey();
        java.time.LocalDateTime pairedAt = stored().getPairedAt();
        assertThat(stored().getKeyChangedAt()).isEqualTo(pairedAt);
        ArgumentCaptor<String> renewed = ArgumentCaptor.forClass(String.class);
        String response = mvc.perform(post("/admin/directory/renew-key").header("Authorization", bearer(admin)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        verify(directoryClient).changeKey(eq(URL), renewed.capture());
        assertThat(renewed.getValue()).isNotEqualTo(first).matches("[A-Za-z0-9_-]{43}");
        assertThat(keys.apiKey()).isEqualTo(renewed.getValue());
        // The pairing keeps its date; the key's date moves (shown to the admins)
        assertThat(stored().getPairedAt()).isEqualTo(pairedAt);
        assertThat(stored().getKeyChangedAt()).isAfter(pairedAt);
        JsonNode config = json.readTree(response);
        assertThat(config.get("keyChangedAt").isNull()).isFalse();
        assertThat(response).doesNotContain(renewed.getValue());

        // Refused by the directory: the current key stays
        doThrow(new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "down")).when(directoryClient).changeKey(any(), any());
        mvc.perform(post("/admin/directory/renew-key").header("Authorization", bearer(admin)))
                .andExpect(status().isServiceUnavailable());
        assertThat(keys.apiKey()).isEqualTo(renewed.getValue());
    }
}
