package com.serv.features;

import com.serv.common.AdminRight;
import com.serv.database.entities.Admin;
import com.serv.database.entities.Client;
import com.serv.database.entities.SuperAdmin;
import com.serv.database.entities.Worker;
import com.serv.database.repositories.AdminRepository;
import com.serv.support.IntegrationTest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.JsonNode;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Admin rights: moderation, staff, legal, site. Super admins hold them all. */
class AdminRightsTest extends IntegrationTest {

    @Autowired private AdminRepository adminRepository;

    private ResultActions putRights(Admin actor, Admin target, String body) throws Exception {
        return mvc.perform(put("/admin/admins/" + target.getId() + "/rights").header("Authorization", bearer(actor))
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private ResultActions setStatus(Admin actor, Object targetId, String body) throws Exception {
        return mvc.perform(post("/admin/profiles/" + targetId + "/status").header("Authorization", bearer(actor))
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private int statusOf(org.springframework.test.web.servlet.RequestBuilder request) throws Exception {
        return mvc.perform(request).andReturn().getResponse().getStatus();
    }

    @Test
    @DisplayName("Moderation only: reads the dashboard and moderates, but no settings, legal texts, zones or staff")
    void moderationOnly() throws Exception {
        Admin moderator = createAdmin("mod@venus.test", AdminRight.MODERATION);
        Worker worker = createWorker("w@venus.test");
        String auth = bearer(moderator);

        for (String path : List.of("/admin/logs", "/admin/settings", "/admin/admins", "/admin/regions-flat", "/admin/users")) {
            assertThat(statusOf(get(path).header("Authorization", auth))).as(path).isEqualTo(200);
        }
        setStatus(moderator, worker.getId(), "{\"locked\":true}").andExpect(status().isOk());

        assertThat(statusOf(put("/admin/settings").header("Authorization", auth)
                .contentType(MediaType.APPLICATION_JSON).content("{}"))).isEqualTo(403);
        assertThat(statusOf(post("/admin/legal").header("Authorization", auth)
                .contentType(MediaType.APPLICATION_JSON).content("{}"))).isEqualTo(403);
        assertThat(statusOf(post("/admin/region").header("Authorization", auth)
                .contentType(MediaType.APPLICATION_JSON).content("{}"))).isEqualTo(403);
        assertThat(statusOf(delete("/admin/services/1").header("Authorization", auth))).isEqualTo(403);
        assertThat(statusOf(post("/admin/invite").header("Authorization", auth)
                .contentType(MediaType.APPLICATION_JSON).content(toJson(Map.of("email", "x@venus.test"))))).isEqualTo(403);
        Admin other = createAdmin("other@venus.test", AdminRight.MODERATION);
        putRights(moderator, other, "{\"rights\":[\"SITE\"]}").andExpect(status().isForbidden());
        setStatus(moderator, other.getId(), "{\"banned\":true}").andExpect(status().isForbidden());
        assertThat(reload(other).isBanned()).isFalse();
    }

    @Test
    @DisplayName("Without any right: reading the dashboard only")
    void noRight() throws Exception {
        Admin reader = createAdmin("reader@venus.test");
        reader.setRights(java.util.EnumSet.noneOf(AdminRight.class));
        adminRepository.save(reader);
        String auth = bearer(reader);
        assertThat(statusOf(get("/admin/logs").header("Authorization", auth))).isEqualTo(200);
        assertThat(statusOf(get("/admin/users").header("Authorization", auth))).isEqualTo(403);
        assertThat(statusOf(get("/admin/certification-requests").header("Authorization", auth))).isEqualTo(403);
        assertThat(statusOf(get("/admin/support/tickets").header("Authorization", auth))).isEqualTo(403);
        assertThat(statusOf(get("/admin/directory/ratings").header("Authorization", auth))).isEqualTo(403);
        assertThat(statusOf(get("/admin/directory/ratings/groups").param("by", "AUTHOR").header("Authorization", auth))).isEqualTo(403);
    }

    @Test
    @DisplayName("An admin changes their own password and asks for an email change (current password required), like any account")
    void ownAccount() throws Exception {
        Admin admin = createAdmin("me@venus.test", AdminRight.MODERATION);
        String auth = bearer(admin);
        mvc.perform(patch("/account/data").header("Authorization", auth).contentType(MediaType.APPLICATION_JSON)
                        .content(toJson(Map.of("password", "Another-Horse-77"))))
                .andExpect(status().isBadRequest());
        mvc.perform(patch("/account/data").header("Authorization", auth).contentType(MediaType.APPLICATION_JSON)
                        .content(toJson(Map.of("oldPassword", "wrong", "password", "Another-Horse-77"))))
                .andExpect(status().isUnauthorized());
        mvc.perform(patch("/account/data").header("Authorization", auth).contentType(MediaType.APPLICATION_JSON)
                        .content(toJson(Map.of("oldPassword", PASSWORD, "password", "Another-Horse-77"))))
                .andExpect(status().isOk());
        // The email: a code to the new address, like any account (see EmailChangeTest)
        mvc.perform(post("/account/email/code").header("Authorization", bearer(reload(admin))).contentType(MediaType.APPLICATION_JSON)
                        .content(toJson(Map.of("oldPassword", "Another-Horse-77", "email", "Me2@Venus.test"))))
                .andExpect(status().isOk());
        Admin saved = reload(admin);
        assertThat(saved.checkPassword("Another-Horse-77")).isTrue();
        assertThat(saved.getPendingEmail()).isEqualTo("me2@venus.test");
        assertThat(saved.effectiveRights()).containsExactly(AdminRight.MODERATION); // nothing else changes
    }

    @Test
    @DisplayName("An invitation without any right is refused (400), nothing is created")
    void invitationNeedsARight() throws Exception {
        Admin staff = createAdmin("staff@venus.test", AdminRight.STAFF);
        mvc.perform(post("/admin/invite").header("Authorization", bearer(staff))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(toJson(Map.of("email", "empty@venus.test", "rights", List.of()))))
                .andExpect(status().isBadRequest());
        assertThat(userRepository.findByEmail("empty@venus.test")).isEmpty();
    }

    @Test
    @DisplayName("Only a super admin invites a super admin (every right, logged as SUPER_ADMIN)")
    void superAdminInvitation() throws Exception {
        Admin staff = createAdmin("staff@venus.test", AdminRight.STAFF);
        String body = toJson(Map.of("email", "boss2@venus.test", "superAdmin", true));
        assertThat(statusOf(post("/admin/invite").header("Authorization", bearer(staff))
                .contentType(MediaType.APPLICATION_JSON).content(body))).isEqualTo(403);
        assertThat(userRepository.findByEmail("boss2@venus.test")).isEmpty();

        Admin boss = createSuperAdmin("boss@venus.test");
        mvc.perform(post("/admin/invite").header("Authorization", bearer(boss))
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk());
        Admin created = adminRepository.findByEmail(new com.serv.database.entities.Email("boss2@venus.test")).orElseThrow();
        assertThat(created.getRole()).isEqualTo(com.serv.common.UserRole.SUPER_ADMIN);
        assertThat(created.isLocked()).isTrue();
        assertThat(created.effectiveRights()).containsExactlyInAnyOrder(AdminRight.values());
        assertThat(jdbc.queryForObject("SELECT target_snapshot FROM admin_audit_logs WHERE action_type = 'INVITE_ADMIN'",
                String.class)).contains("SUPER_ADMIN");

        // A super admin stays out of reach of the staff manager
        setStatus(staff, created.getId(), "{\"locked\":false}").andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("Staff manager: invites with rights, changes the rights of admins and acts on their accounts; not on workers")
    void staffManager() throws Exception {
        Admin staff = createAdmin("staff@venus.test", AdminRight.STAFF);
        Worker worker = createWorker("w@venus.test");

        JsonNode invited = json.readTree(mvc.perform(post("/admin/invite").header("Authorization", bearer(staff))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(toJson(Map.of("email", "New@Venus.test", "rights", List.of("LEGAL", "SITE")))))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        assertThat(invited.get("rights").toString()).isEqualTo("[\"LEGAL\",\"SITE\"]");
        Admin created = adminRepository.findByEmail(new com.serv.database.entities.Email("new@venus.test")).orElseThrow();
        assertThat(created.effectiveRights()).containsExactlyInAnyOrder(AdminRight.LEGAL, AdminRight.SITE);
        // The log names the invited account (its address is shown as the target)
        JsonNode logs = json.readTree(mvc.perform(get("/admin/logs").header("Authorization", bearer(createAdmin("mod@venus.test"))))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        JsonNode invite = null;
        for (JsonNode l : logs) if ("INVITE_ADMIN".equals(l.get("actionType").asString())) invite = l;
        assertThat(invite).isNotNull();
        assertThat(invite.get("targetId").asString()).isEqualTo(created.getId().toString());
        assertThat(invite.get("targetEmail").asString()).isEqualTo("new@venus.test");
        // The team table tells who is connected (nobody has the admin stream open here)
        JsonNode team = json.readTree(mvc.perform(get("/admin/admins").header("Authorization", bearer(staff)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        assertThat(team.get(0).has("online")).isTrue();
        assertThat(team.get(0).get("online").asBoolean()).isFalse();

        putRights(staff, created, "{\"rights\":[\"MODERATION\"]}").andExpect(status().isOk());
        assertThat(reload(created).effectiveRights()).containsExactly(AdminRight.MODERATION);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM admin_audit_logs WHERE action_type = 'ADMIN_RIGHTS_UPDATED'",
                Integer.class)).isEqualTo(1);
        // Same rights again: nothing logged
        putRights(staff, created, "{\"rights\":[\"MODERATION\"]}").andExpect(status().isOk());
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM admin_audit_logs WHERE action_type = 'ADMIN_RIGHTS_UPDATED'",
                Integer.class)).isEqualTo(1);

        setStatus(staff, created.getId(), "{\"locked\":true}").andExpect(status().isOk());
        setStatus(staff, worker.getId(), "{\"locked\":true}").andExpect(status().isForbidden());
        assertThat(reload(worker).isLocked()).isFalse();
    }

    @Test
    @DisplayName("Nobody changes a super admin's rights nor their own")
    void protectedRights() throws Exception {
        Admin staff = createAdmin("staff@venus.test", AdminRight.STAFF);
        SuperAdmin root = createSuperAdmin("root@venus.test");
        putRights(staff, root, "{\"rights\":[]}").andExpect(status().isForbidden());
        putRights(staff, staff, "{\"rights\":[\"STAFF\",\"SITE\",\"LEGAL\",\"MODERATION\"]}").andExpect(status().isForbidden());
        assertThat(reload(staff).effectiveRights()).containsExactly(AdminRight.STAFF);
        setStatus(staff, root.getId(), "{\"banned\":true}").andExpect(status().isForbidden());
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "{\"rights\":null}", "{\"rights\":[\"ROOT\"]}", "{\"rights\":\"SITE\"}",
            "{\"rights\":[\"SITE\",\"LEGAL\",\"STAFF\",\"MODERATION\",\"OTHER\"]}", "not json"})
    @DisplayName("Invalid rights: 400, nothing changes")
    void invalidRights(String body) throws Exception {
        Admin staff = createAdmin("staff@venus.test", AdminRight.STAFF);
        Admin target = createAdmin("target@venus.test", AdminRight.MODERATION);
        putRights(staff, target, body).andExpect(status().isBadRequest());
        assertThat(reload(target).effectiveRights()).containsExactly(AdminRight.MODERATION);
    }

    @Test
    @DisplayName("Unknown admin: 404; a client's or worker's id is not an admin")
    void unknownTarget() throws Exception {
        Admin staff = createAdmin("staff@venus.test", AdminRight.STAFF);
        Client client = createClient("c@venus.test");
        mvc.perform(put("/admin/admins/" + client.getId() + "/rights").header("Authorization", bearer(staff))
                .contentType(MediaType.APPLICATION_JSON).content("{\"rights\":[]}")).andExpect(status().isNotFound());
        mvc.perform(put("/admin/admins/not-a-uuid/rights").header("Authorization", bearer(staff))
                .contentType(MediaType.APPLICATION_JSON).content("{\"rights\":[]}")).andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("A removed right applies to the next request, with the same token")
    void immediate() throws Exception {
        Admin staff = createAdmin("staff@venus.test", AdminRight.STAFF);
        Admin site = createAdmin("site@venus.test", AdminRight.SITE);
        String token = bearer(site);
        String body = toJson(Map.of("settings", Map.of()));
        assertThat(statusOf(put("/admin/settings").header("Authorization", token)
                .contentType(MediaType.APPLICATION_JSON).content(body))).isNotEqualTo(403);
        putRights(staff, site, "{\"rights\":[]}").andExpect(status().isOk());
        assertThat(statusOf(put("/admin/settings").header("Authorization", token)
                .contentType(MediaType.APPLICATION_JSON).content(body))).isEqualTo(403);
    }

    @Test
    @DisplayName("Admins created before the rights (NULL): moderation only; the session tells the front its rights")
    void legacyAdmins() throws Exception {
        Admin legacy = createAdmin("legacy@venus.test");
        jdbc.update("UPDATE admin SET rights = NULL");
        legacy = reload(legacy);
        assertThat(legacy.effectiveRights()).containsExactly(AdminRight.MODERATION);
        JsonNode session = json.readTree(mvc.perform(get("/auth/session-check").header("Authorization", bearer(legacy)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        assertThat(session.get("rights").toString()).isEqualTo("[\"MODERATION\"]");

        JsonNode root = json.readTree(mvc.perform(get("/auth/session-check")
                        .header("Authorization", bearer(createSuperAdmin("root@venus.test"))))
                .andReturn().getResponse().getContentAsString());
        assertThat(root.get("rights")).hasSize(4);
        JsonNode client = json.readTree(mvc.perform(get("/auth/session-check")
                        .header("Authorization", bearer(createClient("c@venus.test"))))
                .andReturn().getResponse().getContentAsString());
        assertThat(client.get("rights").isNull()).isTrue();
    }

    @Test
    @DisplayName("The team list: every admin, super admins first, with their rights")
    void teamList() throws Exception {
        Admin moderator = createAdmin("mod@venus.test", AdminRight.MODERATION);
        createSuperAdmin("root@venus.test");
        JsonNode team = json.readTree(mvc.perform(get("/admin/admins").header("Authorization", bearer(moderator)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        assertThat(team).hasSize(2);
        assertThat(team.get(0).get("role").asString()).isEqualTo("SUPER_ADMIN");
        assertThat(team.get(0).get("rights")).hasSize(4);
        assertThat(team.get(1).get("rights").toString()).isEqualTo("[\"MODERATION\"]");
        assertThat(team.toString()).doesNotContain("password");
    }
}
