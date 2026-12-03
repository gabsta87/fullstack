package com.serv.features;

import com.serv.common.AdminRight;
import com.serv.database.entities.Admin;
import com.serv.database.entities.Email;
import com.serv.database.entities.PasswordResetToken;
import com.serv.database.repositories.PasswordResetTokenRepository;
import com.serv.support.IntegrationTest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Admin accounts: the lock is temporary (an invitation not activated yet, or a lock put by a staff manager), the ban
 * is for an admin who left. Both stop the login and every request; only the activation of an invitation lifts a lock
 * by itself, a ban is only lifted by a staff manager or a super admin.
 */
@DisplayName("Admin lock and ban")
class AdminLockTest extends IntegrationTest {

    @Autowired PasswordResetTokenRepository resetTokens;

    private ResultActions login(String email, String password) throws Exception {
        return mvc.perform(post("/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content(toJson(Map.of("email", email, "password", password))));
    }

    private ResultActions setStatus(Admin actor, Admin target, String body) throws Exception {
        return mvc.perform(post("/admin/profiles/" + target.getId() + "/status").header("Authorization", bearer(actor))
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private ResultActions resetPassword(Admin admin, String newPassword) throws Exception {
        // The invitation already holds a token (one per account): replaced by ours
        tx.executeWithoutResult(st -> resetTokens.deleteAllByUserId(admin.getId()));
        UUID token = UUID.randomUUID();
        resetTokens.save(new PasswordResetToken(token, reload(admin)));
        return mvc.perform(post("/auth/reset-password/confirm")
                .param("resetToken", token.toString()).param("newPassword", newPassword));
    }

    private ResultActions sessionCheck(String auth) throws Exception {
        return mvc.perform(get("/auth/session-check").header("Authorization", auth));
    }

    @Test
    @DisplayName("An invited admin is locked until the first password, which lifts the lock by itself")
    void invitation() throws Exception {
        Admin staff = createAdmin("staff@venus.test", AdminRight.STAFF);
        mvc.perform(post("/admin/invite").header("Authorization", bearer(staff)).contentType(MediaType.APPLICATION_JSON)
                        .content(toJson(Map.of("email", "new@venus.test", "rights", List.of("MODERATION")))))
                .andExpect(status().isOk());
        Admin invited = adminRepository.findByEmail(new Email("new@venus.test")).orElseThrow();
        assertThat(invited.isLocked()).isTrue();
        assertThat(invited.isPendingActivation()).isTrue();

        resetPassword(invited, "First-Pass-123").andExpect(status().isOk());
        Admin activated = reload(invited);
        assertThat(activated.isLocked()).isFalse();
        assertThat(activated.isPendingActivation()).isFalse();
        login("new@venus.test", "First-Pass-123").andExpect(status().isOk());
    }

    @Test
    @DisplayName("A locked admin cannot log in nor use a token; a new password does not lift the lock, a staff manager does")
    void lockedByStaff() throws Exception {
        Admin staff = createAdmin("staff@venus.test", AdminRight.STAFF);
        Admin mod = createAdmin("mod@venus.test");
        String modToken = bearer(mod);

        setStatus(staff, mod, "{\"locked\":true}").andExpect(status().isOk());
        sessionCheck(modToken).andExpect(status().isUnauthorized());
        login("mod@venus.test", PASSWORD).andExpect(status().isForbidden()).andExpect(jsonPath("$.reason").value("LOCKED"));

        // « Mot de passe oublié » does not unlock an admin locked by staff
        resetPassword(mod, "Other-Pass-123").andExpect(status().isOk());
        assertThat(reload(mod).isLocked()).isTrue();
        login("mod@venus.test", "Other-Pass-123").andExpect(status().isForbidden());

        setStatus(staff, mod, "{\"locked\":false}").andExpect(status().isOk());
        login("mod@venus.test", "Other-Pass-123").andExpect(status().isOk());
    }

    @Test
    @DisplayName("A banned admin cannot log in; only an explicit unban (staff manager or super admin) lifts it")
    void bannedByStaff() throws Exception {
        Admin staff = createAdmin("staff@venus.test", AdminRight.STAFF);
        Admin boss = createSuperAdmin("boss@venus.test");
        Admin mod = createAdmin("mod@venus.test");
        String modToken = bearer(mod);

        setStatus(staff, mod, "{\"banned\":true}").andExpect(status().isOk());
        sessionCheck(modToken).andExpect(status().isUnauthorized());
        login("mod@venus.test", PASSWORD).andExpect(status().isForbidden()).andExpect(jsonPath("$.reason").value("BANNED"));

        resetPassword(mod, "Other-Pass-123").andExpect(status().isOk());
        assertThat(reload(mod).isBanned()).isTrue();

        setStatus(boss, mod, "{\"banned\":false}").andExpect(status().isOk());
        login("mod@venus.test", "Other-Pass-123").andExpect(status().isOk());
    }

    @Test
    @DisplayName("Without the STAFF right, an admin neither locks nor bans another admin; nobody touches a super admin")
    void onlyStaff() throws Exception {
        Admin mod = createAdmin("mod@venus.test", AdminRight.MODERATION);
        Admin other = createAdmin("other@venus.test");
        Admin staff = createAdmin("staff@venus.test", AdminRight.STAFF);
        Admin boss = createSuperAdmin("boss@venus.test");

        setStatus(mod, other, "{\"banned\":true}").andExpect(status().isForbidden());
        setStatus(mod, other, "{\"locked\":true}").andExpect(status().isForbidden());
        setStatus(staff, boss, "{\"banned\":true}").andExpect(status().isForbidden());
        assertThat(reload(other).isBanned()).isFalse();
        assertThat(reload(other).isLocked()).isFalse();
        assertThat(reload(boss).isBanned()).isFalse();
    }

    @Test
    @DisplayName("The log names the kind of account: UPDATE_ADMIN_STATUS, UPDATE_WORKER_STATUS, UPDATE_VISITOR_STATUS")
    void logActionPerKind() throws Exception {
        Admin boss = createSuperAdmin("boss@venus.test");
        Admin mod = createAdmin("mod@venus.test");
        var worker = createWorker("w@venus.test");
        var client = createClient("c@venus.test");
        for (var target : List.of(mod.getId(), worker.getId(), client.getId())) {
            mvc.perform(post("/admin/profiles/" + target + "/status").header("Authorization", bearer(boss))
                    .contentType(MediaType.APPLICATION_JSON).content("{\"locked\":true}")).andExpect(status().isOk());
        }
        assertThat(jdbc.queryForList("SELECT action_type FROM admin_audit_logs ORDER BY id", String.class))
                .containsExactly("UPDATE_ADMIN_STATUS", "UPDATE_WORKER_STATUS", "UPDATE_VISITOR_STATUS");
    }

    @Test
    @DisplayName("A locked client still logs in (the lock of a client means: email not verified yet)")
    void lockedClient() throws Exception {
        var client = createClient("alice@venus.test");
        client.setLocked(true);
        clientRepository.save(client);
        login("alice@venus.test", PASSWORD).andExpect(status().isOk());
    }
}
