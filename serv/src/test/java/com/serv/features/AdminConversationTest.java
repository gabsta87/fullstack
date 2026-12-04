package com.serv.features;

import com.serv.common.AdminRight;
import com.serv.common.InputLimits;
import com.serv.database.entities.Admin;
import com.serv.support.IntegrationTest;
import tools.jackson.databind.JsonNode;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Private conversations between two admins: only they read and answer them, never the support inbox. */
@DisplayName("Conversations between admins")
class AdminConversationTest extends IntegrationTest {

    private static final String BASE = "/account/admin/conversations";

    private ResultActions start(Admin from, Object recipientId, String subject, String message) throws Exception {
        return mvc.perform(post(BASE).header("Authorization", bearer(from)).contentType(MediaType.APPLICATION_JSON)
                .content(toJson(Map.of("recipientId", recipientId, "subject", subject, "message", message))));
    }

    private long startOk(Admin from, Admin to) throws Exception {
        String body = start(from, to.getId(), "Planning", "Hello").andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        JsonNode node = json.readTree(body);
        return node.get("id").asLong();
    }

    private ResultActions reply(Admin from, long id, String content) throws Exception {
        return mvc.perform(post(BASE + "/" + id + "/messages").header("Authorization", bearer(from))
                .contentType(MediaType.APPLICATION_JSON).content(toJson(Map.of("content", content))));
    }

    @Test
    @DisplayName("Any admin writes to another admin; the recipient sees it unread, answers, and the sender sees the reply")
    void conversation() throws Exception {
        // No right needed: a plain admin without any right may write
        Admin a = createAdmin("a@venus.test");
        a.setRights(java.util.EnumSet.noneOf(AdminRight.class));
        a = adminRepository.save(a);
        Admin b = createAdmin("b@venus.test", AdminRight.STAFF);
        long id = startOk(a, b);

        mvc.perform(get(BASE + "/unread-count").header("Authorization", bearer(b)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.count").value(1));
        mvc.perform(get(BASE + "/unread-count").header("Authorization", bearer(a)))
                .andExpect(jsonPath("$.count").value(0));
        mvc.perform(get(BASE).header("Authorization", bearer(b)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].otherId").value(a.getId().toString()))
                .andExpect(jsonPath("$[0].unread").value(true))
                .andExpect(jsonPath("$[0].messages").doesNotExist());

        mvc.perform(post(BASE + "/" + id + "/read").header("Authorization", bearer(b))).andExpect(status().isNoContent());
        reply(b, id, "Hi back").andExpect(status().isOk())
                .andExpect(jsonPath("$.messages.length()").value(2))
                .andExpect(jsonPath("$.messages[1].mine").value(true));
        mvc.perform(get(BASE + "/" + id).header("Authorization", bearer(a)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.unread").value(true))
                .andExpect(jsonPath("$.messages[0].mine").value(true))
                .andExpect(jsonPath("$.messages[1].mine").value(false))
                .andExpect(jsonPath("$.messages[1].content").value("Hi back"));

        // Never in the shared support inbox
        Admin mod = createAdmin("mod@venus.test", AdminRight.MODERATION);
        mvc.perform(get("/admin/support/tickets").param("status", "ALL").header("Authorization", bearer(mod)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
        // The log says a conversation started, never its content
        mvc.perform(get("/admin/logs").header("Authorization", bearer(mod)))
                .andExpect(jsonPath("$[0].actionType").value("ADMIN_CONVERSATION_START"))
                .andExpect(jsonPath("$[0].details").value(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("Planning"))));
    }

    @Test
    @DisplayName("A third admin, even a super admin, can neither read nor answer: 404")
    void privateToTheTwo() throws Exception {
        Admin a = createAdmin("a@venus.test");
        Admin b = createAdmin("b@venus.test");
        long id = startOk(a, b);
        for (Admin other : new Admin[]{createAdmin("c@venus.test", AdminRight.STAFF), createSuperAdmin("root@venus.test")}) {
            mvc.perform(get(BASE + "/" + id).header("Authorization", bearer(other))).andExpect(status().isNotFound());
            reply(other, id, "intrusion").andExpect(status().isNotFound());
            mvc.perform(post(BASE + "/" + id + "/read").header("Authorization", bearer(other))).andExpect(status().isNotFound());
            mvc.perform(get(BASE).header("Authorization", bearer(other))).andExpect(jsonPath("$.length()").value(0));
        }
        // Visitors and advertisers have no access at all
        mvc.perform(get(BASE).header("Authorization", bearer(createClient("v@venus.test")))).andExpect(status().isForbidden());
        mvc.perform(get(BASE).header("Authorization", bearer(createWorker("w@venus.test")))).andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("Invalid starts: empty or too long texts, oneself, a visitor, an unknown or banned account give 4xx")
    void invalid() throws Exception {
        Admin a = createAdmin("a@venus.test");
        Admin b = createAdmin("b@venus.test");
        start(a, b.getId(), "Subject", " ").andExpect(status().isBadRequest());
        start(a, b.getId(), "x".repeat(InputLimits.SUPPORT_SUBJECT_MAX + 1), "Hello").andExpect(status().isBadRequest());
        start(a, b.getId(), "Subject", "x".repeat(InputLimits.SUPPORT_MESSAGE_MAX + 1)).andExpect(status().isBadRequest());
        start(a, "not-an-id", "Subject", "Hello").andExpect(status().isBadRequest());
        start(a, a.getId(), "Subject", "Hello").andExpect(status().isBadRequest());
        start(a, createClient("v@venus.test").getId(), "Subject", "Hello").andExpect(status().isNotFound());
        start(a, UUID.randomUUID(), "Subject", "Hello").andExpect(status().isNotFound());
        b.setBanned(true);
        adminRepository.save(b);
        start(a, b.getId(), "Subject", "Hello").andExpect(status().isBadRequest());
        long id = startOk(a, createAdmin("c@venus.test"));
        reply(a, id, "").andExpect(status().isBadRequest());
        reply(a, id, "x".repeat(InputLimits.SUPPORT_MESSAGE_MAX + 1)).andExpect(status().isBadRequest());
        mvc.perform(get(BASE + "/abc").header("Authorization", bearer(a))).andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("Like a chat: two admins share one thread, whoever writes first, the subject is optional")
    void oneThreadPerAdmin() throws Exception {
        Admin a = createAdmin("a@venus.test");
        Admin b = createAdmin("b@venus.test");
        Admin c = createAdmin("c@venus.test");

        long first = startOk(a, b);
        String noSubject = mvc.perform(post(BASE).header("Authorization", bearer(b)).contentType(MediaType.APPLICATION_JSON)
                        .content(toJson(Map.of("recipientId", a.getId(), "message", "Answer"))))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        JsonNode thread = json.readTree(noSubject);
        assertThat(thread.get("id").asLong()).isEqualTo(first);
        assertThat(thread.get("messages")).hasSize(2);
        assertThat(thread.get("messages").get(1).get("mine").asBoolean()).isTrue();
        // Unread for a, read for b (who just wrote)
        assertThat(json.readTree(mvc.perform(get(BASE + "/unread-count").header("Authorization", bearer(a)))
                .andReturn().getResponse().getContentAsString()).get("count").asLong()).isEqualTo(1);
        assertThat(json.readTree(mvc.perform(get(BASE + "/unread-count").header("Authorization", bearer(b)))
                .andReturn().getResponse().getContentAsString()).get("count").asLong()).isZero();

        startOk(a, c);
        startOk(a, b);
        JsonNode list = json.readTree(mvc.perform(get(BASE).header("Authorization", bearer(a)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        assertThat(list).hasSize(2);
        assertThat(list.get(0).get("otherId").asString()).isEqualTo(b.getId().toString()); // latest message first
        assertThat(list.get(1).get("otherId").asString()).isEqualTo(c.getId().toString());
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM admin_conversations", Long.class)).isEqualTo(2);
    }

    @Test
    @DisplayName("Names follow the pseudonym an admin has now, with their address apart; a deleted admin keeps the last one")
    void namesAreCurrent() throws Exception {
        Admin a = createAdmin("a@venus.test");
        Admin b = createAdmin("b@venus.test");
        Admin staff = createAdmin("staff@venus.test", AdminRight.STAFF);
        long id = startOk(a, b);
        mvc.perform(patch("/account/data").header("Authorization", bearer(a)).contentType(MediaType.APPLICATION_JSON)
                .content(toJson(Map.of("username", "Aurore")))).andExpect(status().isOk());

        mvc.perform(get(BASE).header("Authorization", bearer(b)))
                .andExpect(jsonPath("$[0].otherName").value("Aurore"))
                .andExpect(jsonPath("$[0].otherEmail").value("a@venus.test"));
        mvc.perform(get(BASE + "/" + id).header("Authorization", bearer(b)))
                .andExpect(jsonPath("$.messages[0].authorName").value("Aurore"));

        mvc.perform(delete("/admin/users/" + a.getId()).header("Authorization", bearer(staff))).andExpect(status().isOk());
        mvc.perform(get(BASE + "/" + id).header("Authorization", bearer(b)))
                .andExpect(jsonPath("$.otherName").value("Aurore"))
                .andExpect(jsonPath("$.otherEmail").doesNotExist())
                .andExpect(jsonPath("$.messages[0].authorName").value("Aurore"));
    }

    @Test
    @DisplayName("When an admin is deleted, the other keeps the history read-only; nothing reaches an address registered again")
    void deletedParticipant() throws Exception {
        Admin staff = createAdmin("staff@venus.test", AdminRight.STAFF);
        Admin a = createAdmin("a@venus.test");
        Admin b = createAdmin("b@venus.test");
        long id = startOk(a, b);
        mvc.perform(delete("/admin/users/" + a.getId()).header("Authorization", bearer(staff))).andExpect(status().isOk());

        mvc.perform(get(BASE + "/" + id).header("Authorization", bearer(b)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.otherDeleted").value(true))
                .andExpect(jsonPath("$.otherName").value(org.hamcrest.Matchers.notNullValue()))
                .andExpect(jsonPath("$.messages[0].content").value("Hello"));
        reply(b, id, "Still there?").andExpect(status().isConflict());

        // Both deleted: the conversation goes
        mvc.perform(delete("/admin/users/" + b.getId()).header("Authorization", bearer(staff))).andExpect(status().isOk());
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM admin_conversations", Long.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM admin_conversation_messages", Long.class)).isZero();
    }
}
