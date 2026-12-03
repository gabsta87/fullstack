package com.serv.features;

import com.serv.database.entities.Admin;
import com.serv.database.entities.LegalText;
import com.serv.database.entities.Worker;
import com.serv.database.repositories.LegalTextRepository;
import com.serv.support.IntegrationTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import java.time.LocalDateTime;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Blocking worker terms: a profile is public only once the current version (of its language) is accepted. */
class WorkerTermsTest extends IntegrationTest {

    @Autowired private LegalTextRepository legalTextRepository;

    private Admin legalAdmin;

    @BeforeEach
    void setUp() {
        addVersion("fr", 1);
        addVersion("en", 1);
        legalAdmin = createAdmin("legal@venus.test", com.serv.common.AdminRight.LEGAL);
    }

    private void addVersion(String language, int version) {
        legalTextRepository.save(new LegalText(0, LegalText.WORKER_TERMS, language, "Terms v" + version,
                LocalDateTime.now(), version, null));
    }

    /** A complete profile whose owner has not accepted the terms yet. */
    private Worker completeWithoutTerms(String email) {
        Worker w = createVisibleWorker(email);
        w.setTermsAccepted(false);
        w.setTermsLanguage(null);
        w.setTermsVersion(null);
        w.setTermsAcceptedAt(null);
        return workerRepository.save(w);
    }

    private ResultActions accept(Worker w, Object language, Object version) throws Exception {
        java.util.Map<String, Object> body = new java.util.HashMap<>();
        body.put("language", language);
        body.put("version", version);
        return mvc.perform(post("/account/worker/terms").header("Authorization", bearer(w))
                .contentType(MediaType.APPLICATION_JSON).content(toJson(body)));
    }

    private boolean inGallery(Worker w) throws Exception {
        String gallery = mvc.perform(get("/workers")).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return gallery.contains(w.getId().toString());
    }

    @Test
    @DisplayName("Without accepting the terms a complete profile stays hidden; accepting makes it public")
    void blocking() throws Exception {
        Worker w = completeWithoutTerms("terms@venus.test");
        assertThat(inGallery(w)).isFalse();
        mvc.perform(get("/workers/" + w.getId())).andExpect(status().isNotFound());

        accept(w, "fr", 1).andExpect(status().isOk())
                .andExpect(jsonPath("$.accepted").value(true))
                .andExpect(jsonPath("$.language").value("fr"))
                .andExpect(jsonPath("$.version").value(1));
        Worker saved = reload(w);
        assertThat(saved.isTermsAccepted()).isTrue();
        assertThat(saved.getTermsAcceptedAt()).isNotNull();
        assertThat(inGallery(w)).isTrue();
        mvc.perform(get("/workers/" + w.getId())).andExpect(status().isOk());
    }

    @Test
    @DisplayName("Login tells the front that an advertiser must accept the terms (null for other accounts)")
    void loginSaysTermsPending() throws Exception {
        Worker w = completeWithoutTerms("pending@venus.test");
        mvc.perform(post("/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(toJson(Map.of("email", "pending@venus.test", "password", PASSWORD))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.user.termsPending").value(true));
        accept(w, "fr", 1).andExpect(status().isOk());
        mvc.perform(post("/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(toJson(Map.of("email", "pending@venus.test", "password", PASSWORD))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.user.termsPending").value(false));
        createClient("client@venus.test");
        mvc.perform(post("/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(toJson(Map.of("email", "client@venus.test", "password", PASSWORD))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.user.termsPending").doesNotExist());
    }

    @Test
    @DisplayName("A new version in a language hides the profiles that accepted it there, not the others")
    void newVersionAsksAgain() throws Exception {
        Worker french = completeWithoutTerms("fr@venus.test");
        Worker english = completeWithoutTerms("en@venus.test");
        accept(french, "fr", 1).andExpect(status().isOk());
        accept(english, "en", 1).andExpect(status().isOk());

        mvc.perform(post("/admin/legal").header("Authorization", bearer(legalAdmin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(toJson(Map.of("key", LegalText.WORKER_TERMS, "language", "fr", "content", "Terms v2"))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.version").value(2));

        assertThat(reload(french).isTermsAccepted()).isFalse();
        assertThat(reload(english).isTermsAccepted()).isTrue();
        assertThat(inGallery(french)).isFalse();
        assertThat(inGallery(english)).isTrue();
        assertThat(jdbc.queryForObject("SELECT details FROM admin_audit_logs WHERE action_type = 'UPDATE_LEGAL_TEXT'",
                String.class)).contains("1 advertiser(s) must accept it again");

        // The old version can no longer be accepted; the new one can
        accept(french, "fr", 1).andExpect(status().isConflict());
        assertThat(reload(french).isTermsAccepted()).isFalse();
        accept(french, "fr", 2).andExpect(status().isOk());
        assertThat(inGallery(french)).isTrue();
        assertThat(reload(french).getTermsVersion()).isEqualTo(2);
    }

    @Test
    @DisplayName("Another legal text does not touch the acceptances")
    void otherLegalText() throws Exception {
        Worker w = completeWithoutTerms("other@venus.test");
        accept(w, "fr", 1).andExpect(status().isOk());
        mvc.perform(post("/admin/legal").header("Authorization", bearer(legalAdmin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(toJson(Map.of("key", LegalText.ADULT_NOTICE, "language", "fr", "content", "18+"))))
                .andExpect(status().isOk());
        assertThat(reload(w).isTermsAccepted()).isTrue();
    }

    @Test
    @DisplayName("No terms in that language (or a version that does not exist yet): nothing is accepted")
    void unknownTerms() throws Exception {
        Worker w = completeWithoutTerms("unknown@venus.test");
        accept(w, "de", 1).andExpect(status().isNotFound());
        accept(w, "fr", 2).andExpect(status().isConflict());
        assertThat(reload(w).isTermsAccepted()).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "FR", "xx", "fr-FR", "fr;DROP", "ffffff"})
    @DisplayName("Invalid languages: 400")
    void invalidLanguages(String language) throws Exception {
        Worker w = completeWithoutTerms("lang@venus.test");
        accept(w, language, 1).andExpect(status().isBadRequest());
        assertThat(reload(w).isTermsAccepted()).isFalse();
    }

    @Test
    @DisplayName("Invalid versions or missing fields: 400, never 500")
    void invalidVersions() throws Exception {
        Worker w = completeWithoutTerms("version@venus.test");
        accept(w, "fr", 0).andExpect(status().isBadRequest());
        accept(w, "fr", -1).andExpect(status().isBadRequest());
        accept(w, "fr", 10_000_000).andExpect(status().isBadRequest());
        accept(w, "fr", "one").andExpect(status().isBadRequest());
        accept(w, null, 1).andExpect(status().isBadRequest());
        accept(w, "fr", null).andExpect(status().isBadRequest());
        mvc.perform(post("/account/worker/terms").header("Authorization", bearer(w))
                .contentType(MediaType.APPLICATION_JSON).content("{")).andExpect(status().isBadRequest());
        assertThat(reload(w).isTermsAccepted()).isFalse();
    }

    @Test
    @DisplayName("Only an advertiser accepts worker terms: clients, admins and visitors are refused")
    void onlyWorkers() throws Exception {
        String body = toJson(Map.of("language", "fr", "version", 1));
        mvc.perform(post("/account/worker/terms").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/account/worker/terms").header("Authorization", bearer(createClient("c@venus.test")))
                .contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isForbidden());
        mvc.perform(post("/account/worker/terms").header("Authorization", bearer(legalAdmin))
                .contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("Admins see the missing acceptance among the reasons a profile is not public")
    void adminsSeeTheReason() {
        Worker w = completeWithoutTerms("reason@venus.test");
        java.util.List<String> issues = tx.execute(s -> reload(w).profileIssues());
        assertThat(issues).containsExactly("TERMS");
    }
}
