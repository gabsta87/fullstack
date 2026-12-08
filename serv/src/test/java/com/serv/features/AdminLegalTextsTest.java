package com.serv.features;

import com.serv.common.AdminRight;
import com.serv.configuration.LegalTextSeeder;
import com.serv.database.entities.Admin;
import com.serv.database.entities.LegalText;
import com.serv.database.repositories.LegalTextRepository;
import com.serv.support.IntegrationTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import java.util.HashMap;
import java.util.Map;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Legal texts tab: every admin reads the texts and their history, only the LEGAL right publishes. */
@DisplayName("Legal texts, admin tab")
class AdminLegalTextsTest extends IntegrationTest {

    @Autowired private LegalTextSeeder seeder;
    @Autowired private LegalTextRepository legalTextRepository;

    private Admin legal;
    private Admin moderator;

    @BeforeEach
    void setUp() throws Exception {
        seeder.run(null);
        legal = createAdmin("legal@venus.test", AdminRight.LEGAL);
        moderator = createAdmin("mod@venus.test", AdminRight.MODERATION);
    }

    private ResultActions publish(Admin admin, String content, Boolean minor) throws Exception {
        Map<String, Object> body = new HashMap<>(Map.of("key", LegalText.ADULT_NOTICE, "language", "fr", "content", content));
        if (minor != null) body.put("minorChange", minor);
        return mvc.perform(post("/admin/legal").header("Authorization", bearer(admin))
                .contentType(MediaType.APPLICATION_JSON).content(toJson(body)));
    }

    @Test
    @DisplayName("Any admin reads the current texts (2 texts x 9 languages) and a history, but cannot publish without the right")
    void readOnlyForEveryAdmin() throws Exception {
        mvc.perform(get("/admin/legal").header("Authorization", bearer(moderator)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(18))
                .andExpect(jsonPath("$[0].version").value(1))
                .andExpect(jsonPath("$[0].content").isNotEmpty())
                .andExpect(jsonPath("$[0].authorName").doesNotExist());
        mvc.perform(get("/admin/legal/ADULT_NOTICE/fr").header("Authorization", bearer(moderator)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1));
        publish(moderator, "Nouveau texte", null).andExpect(status().isForbidden());
        // Super admins hold every right
        publish(createSuperAdmin("root@venus.test"), "Texte du super admin", null).andExpect(status().isOk());
    }

    @Test
    @DisplayName("History: newest first, with the publisher's pseudonym and the corrections marked")
    void history() throws Exception {
        publish(legal, "Version 2", false).andExpect(status().isOk());
        publish(legal, "Version 2, corrigée", true).andExpect(status().isOk());

        mvc.perform(get("/admin/legal/ADULT_NOTICE/fr").header("Authorization", bearer(moderator)))
                .andExpect(jsonPath("$.length()").value(3))
                .andExpect(jsonPath("$[0].version").value(3))
                .andExpect(jsonPath("$[0].minorChange").value(true))
                .andExpect(jsonPath("$[0].authorName").value(pseudonymOf("legal@venus.test")))
                .andExpect(jsonPath("$[0].content").value("Version 2, corrigée"))
                .andExpect(jsonPath("$[1].version").value(2))
                .andExpect(jsonPath("$[1].minorChange").value(false))
                .andExpect(jsonPath("$[2].version").value(1));
        mvc.perform(get("/admin/legal").header("Authorization", bearer(moderator)))
                .andExpect(jsonPath("$[?(@.key == 'ADULT_NOTICE' && @.language == 'fr')].version").value(3));

        // Visitors who accepted version 2 are not asked again for a correction
        mvc.perform(get("/common/legal/ADULT_NOTICE").param("lang", "fr"))
                .andExpect(jsonPath("$.version").value(3))
                .andExpect(jsonPath("$.acceptVersion").value(2));
    }

    @Test
    @DisplayName("The same text as the current version is refused; a correction of a first version is a new version")
    void sameTextAndFirstVersion() throws Exception {
        String current = legalTextRepository.findFirstByNameAndLanguageOrderByVersionDesc(LegalText.ADULT_NOTICE, "fr")
                .orElseThrow().getContent();
        publish(legal, current, false).andExpect(status().isBadRequest());

        mvc.perform(post("/admin/legal").header("Authorization", bearer(legal)).contentType(MediaType.APPLICATION_JSON)
                        .content(toJson(Map.of("key", "PRIVACY", "language", "fr", "content", "Vie privée", "minorChange", true))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.version").value(1));
        mvc.perform(get("/admin/legal/PRIVACY/fr").header("Authorization", bearer(moderator)))
                .andExpect(jsonPath("$[0].minorChange").value(false));
        // A language without a translation yet: an empty history
        mvc.perform(get("/admin/legal/PRIVACY/de").header("Authorization", bearer(moderator)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
    }

    @ParameterizedTest
    @CsvSource({"adult_notice,fr,400", "ADULT_NOTICE,FR,400", "ADULT_NOTICE,xx,400", "ADULT_NOTICE,fr-CH,400",
            "UNKNOWN,fr,404"})
    @DisplayName("Invalid or unknown texts and languages: 4xx")
    void invalid(String key, String language, int expected) throws Exception {
        mvc.perform(get("/admin/legal/" + key + "/" + language).header("Authorization", bearer(moderator)))
                .andExpect(status().is(expected));
    }

    @Test
    @DisplayName("Visitors and advertisers cannot read the admin view")
    void notForUsers() throws Exception {
        mvc.perform(get("/admin/legal").header("Authorization", bearer(createClient("c@venus.test"))))
                .andExpect(status().isForbidden());
        mvc.perform(get("/admin/legal/ADULT_NOTICE/fr").header("Authorization", bearer(createWorker("w@venus.test"))))
                .andExpect(status().isForbidden());
        mvc.perform(get("/admin/legal")).andExpect(status().isUnauthorized());
    }
}
