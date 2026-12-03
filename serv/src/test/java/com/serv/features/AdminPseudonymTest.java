package com.serv.features;

import com.serv.common.AdminRight;
import com.serv.database.entities.Admin;
import com.serv.database.entities.Email;
import com.serv.support.IntegrationTest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Admins write to users under a pseudonym: without one, only their own account is open to them. */
class AdminPseudonymTest extends IntegrationTest {

    /** An invited admin starts with their address as name. */
    private Admin adminWithoutPseudonym(String email) {
        Admin admin = new Admin(email, new Email(email), PASSWORD);
        admin.setRights(java.util.EnumSet.allOf(AdminRight.class));
        return adminRepository.save(admin);
    }

    private ResultActions rename(Admin admin, String username) throws Exception {
        return mvc.perform(patch("/account/data").header("Authorization", bearer(admin))
                .contentType(MediaType.APPLICATION_JSON).content(toJson(Map.of("username", username))));
    }

    @Test
    @DisplayName("Without a pseudonym: admin area closed (403), own account open, the session says why")
    void lockedUntilPseudonym() throws Exception {
        Admin admin = adminWithoutPseudonym("newcomer@venus.test");

        for (String path : new String[]{"/admin/logs", "/admin/users", "/admin/settings", "/admin/admins",
                "/account/admin/conversations", "/account/admin/conversations/unread-count"}) {
            mvc.perform(get(path).header("Authorization", bearer(admin)))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.error").value("Pseudonym required."));
        }
        mvc.perform(post("/admin/invite").header("Authorization", bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON).content(toJson(Map.of("email", "other@venus.test"))))
                .andExpect(status().isForbidden());

        mvc.perform(get("/auth/session-check").header("Authorization", bearer(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.pseudonymMissing").value(true));
        mvc.perform(get("/account/admin/me").header("Authorization", bearer(admin))).andExpect(status().isOk());

        rename(admin, "Newcomer").andExpect(status().isOk());

        mvc.perform(get("/admin/logs").header("Authorization", bearer(admin))).andExpect(status().isOk());
        mvc.perform(get("/auth/session-check").header("Authorization", bearer(admin)))
                .andExpect(jsonPath("$.pseudonymMissing").value(false));
    }

    @ParameterizedTest
    @ValueSource(strings = {"me@venus.test", "a@b", "   ", ""})
    @DisplayName("An admin's pseudonym is never an address, never empty")
    void invalidPseudonym(String username) throws Exception {
        Admin admin = createAdmin("moderator@venus.test");
        rename(admin, username).andExpect(status().isBadRequest());
        assertThat(reload(admin).getUsername()).isEqualTo("moderator");
    }

    @Test
    @DisplayName("An admin cannot take another account's name")
    void pseudonymTaken() throws Exception {
        createClient("luna@venus.test");
        Admin admin = adminWithoutPseudonym("newcomer@venus.test");

        rename(admin, "LUNA").andExpect(status().isConflict());
        assertThat(reload(admin).hasPseudonym()).isFalse();
    }

    @Test
    @DisplayName("Other accounts are not concerned")
    void othersNotConcerned() throws Exception {
        var client = createClient("visitor@venus.test");
        mvc.perform(get("/auth/session-check").header("Authorization", bearer(client)))
                .andExpect(jsonPath("$.pseudonymMissing").value(org.hamcrest.Matchers.nullValue()));
        mvc.perform(get("/admin/logs").header("Authorization", bearer(client))).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error").value("Access denied."));
    }
}
