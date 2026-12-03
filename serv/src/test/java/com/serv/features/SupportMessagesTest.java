package com.serv.features;

import com.serv.common.InputLimits;
import com.serv.database.entities.Admin;
import com.serv.database.entities.Client;
import com.serv.database.entities.Report;
import com.serv.database.entities.VenusUser;
import com.serv.database.entities.Worker;
import com.serv.database.repositories.ReportRepository;
import com.serv.database.repositories.SupportMessageRepository;
import com.serv.database.repositories.SupportTicketRepository;
import com.serv.support.IntegrationTest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.JsonNode;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Support messages between users and admins: who can see what, state changes, limits, hostile input. */
class SupportMessagesTest extends IntegrationTest {

    @Autowired private SupportTicketRepository ticketRepository;
    @Autowired private ReportRepository reportRepository;
    @Autowired private SupportMessageRepository messageRepository;

    // ── Helpers ──────────────────────────────────────────────────────────────

    private ResultActions open(VenusUser user, String subject, String message) throws Exception {
        return mvc.perform(post("/account/support/tickets").header("Authorization", bearer(user))
                .contentType(MediaType.APPLICATION_JSON)
                .content(toJson(Map.of("subject", subject, "message", message))));
    }

    private long openTicket(VenusUser user, String subject) throws Exception {
        String body = open(user, subject, "Hello, I need help.").andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return json.readTree(body).get("id").asLong();
    }

    private ResultActions userWrites(VenusUser user, long ticketId, String content) throws Exception {
        return mvc.perform(post("/account/support/tickets/" + ticketId + "/messages").header("Authorization", bearer(user))
                .contentType(MediaType.APPLICATION_JSON).content(toJson(Map.of("content", content))));
    }

    private ResultActions adminReplies(Admin admin, long ticketId, String content) throws Exception {
        return mvc.perform(post("/admin/support/tickets/" + ticketId + "/messages").header("Authorization", bearer(admin))
                .contentType(MediaType.APPLICATION_JSON).content(toJson(Map.of("content", content))));
    }

    private JsonNode inbox(Admin admin, String query) throws Exception {
        return json.readTree(mvc.perform(get("/admin/support/tickets" + query).header("Authorization", bearer(admin)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
    }

    private JsonNode getJson(VenusUser user, String path) throws Exception {
        return json.readTree(mvc.perform(get(path).header("Authorization", bearer(user)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
    }

    private static List<Long> ids(JsonNode array) {
        List<Long> ids = new ArrayList<>();
        array.forEach(n -> ids.add(n.get("id").asLong()));
        return ids;
    }

    // ── Normal flow ──────────────────────────────────────────────────────────

    @Test
    @DisplayName("A visitor and an advertiser can both open a ticket; it waits in the admin inbox and in the counter")
    void openTicket_bothRoles_reachInbox() throws Exception {
        Admin admin = createAdmin("admin@venus.test");
        Client client = createClient("client@venus.test");
        Worker worker = createWorker("worker@venus.test");

        long fromClient = openTicket(client, "Question about my account");
        long fromWorker = openTicket(worker, "Certification");

        JsonNode pending = inbox(admin, "");
        assertThat(ids(pending)).containsExactly(fromClient, fromWorker); // oldest first
        assertThat(pending.get(0).get("status").asString()).isEqualTo("OPEN");
        assertThat(pending.get(0).get("user").get("email").asString()).isEqualTo("client@venus.test");
        assertThat(pending.get(1).get("user").get("role").asString()).isEqualTo("WORKER");
        assertThat(pending.get(0).get("messageCount").asLong()).isEqualTo(1);

        mvc.perform(get("/admin/pending-counts").header("Authorization", bearer(admin)))
                .andExpect(jsonPath("$.messages").value(2))
                .andExpect(jsonPath("$.total").value(2));
    }

    @Test
    @DisplayName("Admin reply: handled, signed by the admin for admins, by the support team (no identity) for the user")
    void adminReply_handledAndAnonymousForUser() throws Exception {
        Admin admin = createAdmin("moderator@venus.test");
        Client client = createClient("client@venus.test");
        long ticketId = openTicket(client, "Help");

        JsonNode detail = json.readTree(adminReplies(admin, ticketId, "Here is the answer.")
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        assertThat(detail.get("ticket").get("status").asString()).isEqualTo("ANSWERED");
        assertThat(detail.get("ticket").get("handledBy").get("id").asString()).isEqualTo(admin.getId().toString());
        JsonNode reply = detail.get("messages").get(1);
        assertThat(reply.get("fromAdmin").asBoolean()).isTrue();
        assertThat(reply.get("admin").get("id").asString()).isEqualTo(admin.getId().toString());

        // Out of the "to handle" list, in the "handled" one
        assertThat(inbox(admin, "")).isEmpty();
        assertThat(ids(inbox(admin, "?status=HANDLED"))).containsExactly(ticketId);
        mvc.perform(get("/admin/pending-counts").header("Authorization", bearer(admin)))
                .andExpect(jsonPath("$.messages").value(0));

        // The user sees an unread reply signed "support" and the admin's pseudonym, never their address or id
        assertThat(getJson(client, "/account/support/unread-count").get("count").asLong()).isEqualTo(1);
        String userView = mvc.perform(get("/account/support/tickets/" + ticketId).header("Authorization", bearer(client)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.messages[1].fromSupport").value(true))
                .andExpect(jsonPath("$.messages[1].content").value("Here is the answer."))
                .andExpect(jsonPath("$.messages[1].supportName").value(admin.getUsername()))
                .andExpect(jsonPath("$.messages[0].supportName").value(org.hamcrest.Matchers.nullValue()))
                .andReturn().getResponse().getContentAsString();
        assertThat(userView).doesNotContain("moderator@venus.test").doesNotContain(admin.getId().toString());

        mvc.perform(post("/account/support/tickets/" + ticketId + "/read").header("Authorization", bearer(client)))
                .andExpect(status().isNoContent());
        assertThat(getJson(client, "/account/support/unread-count").get("count").asLong()).isZero();
    }

    private ResultActions adminStarts(Admin admin, Object body) throws Exception {
        return mvc.perform(post("/admin/support/tickets").header("Authorization", bearer(admin))
                .contentType(MediaType.APPLICATION_JSON).content(toJson(body)));
    }

    @Test
    @DisplayName("An admin writes first to an account: an unread conversation for the user, handled for the admins, logged")
    void adminStartsConversation() throws Exception {
        Admin admin = createAdmin("moderator@venus.test");
        Worker worker = createWorker("w@venus.test");

        JsonNode detail = json.readTree(adminStarts(admin, Map.of("userId", worker.getId().toString(),
                        "subject", "About a report", "message", "Could you tell us more?"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        long ticketId = detail.get("ticket").get("id").asLong();
        assertThat(detail.get("ticket").get("status").asString()).isEqualTo("ANSWERED");
        assertThat(detail.get("messages").get(0).get("fromAdmin").asBoolean()).isTrue();

        assertThat(getJson(worker, "/account/support/unread-count").get("count").asLong()).isEqualTo(1);
        mvc.perform(get("/account/support/tickets/" + ticketId).header("Authorization", bearer(worker)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.messages[0].fromSupport").value(true))
                .andExpect(jsonPath("$.messages[0].content").value("Could you tell us more?"));
        // The user answers: back in the admins' list
        userWrites(worker, ticketId, "Sure.").andExpect(status().isOk());
        assertThat(ids(inbox(admin, ""))).containsExactly(ticketId);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM admin_audit_logs WHERE action_type = 'SUPPORT_START'",
                Integer.class)).isEqualTo(1);
    }

    @Test
    @DisplayName("Writing first: unknown account 404, an admin 400, invalid fields 400; nothing saved")
    void adminStartsConversation_invalid() throws Exception {
        Admin admin = createAdmin("moderator@venus.test");
        Client client = createClient("c@venus.test");
        adminStarts(admin, Map.of("userId", java.util.UUID.randomUUID().toString(), "subject", "S", "message", "M"))
                .andExpect(status().isNotFound());
        adminStarts(admin, Map.of("userId", createAdmin("other@venus.test").getId().toString(), "subject", "S", "message", "M"))
                .andExpect(status().isBadRequest());
        adminStarts(admin, Map.of("userId", client.getId().toString(), "subject", " ", "message", "M"))
                .andExpect(status().isBadRequest());
        adminStarts(admin, Map.of("userId", client.getId().toString(), "subject", "S",
                "message", "x".repeat(InputLimits.SUPPORT_MESSAGE_MAX + 1))).andExpect(status().isBadRequest());
        adminStarts(admin, Map.of("userId", "not-a-uuid", "subject", "S", "message", "M")).andExpect(status().isBadRequest());
        adminStarts(admin, Map.of("subject", "S", "message", "M")).andExpect(status().isBadRequest());
        assertThat(ticketRepository.count()).isZero();
    }

    @Test
    @DisplayName("The user writing again puts an answered or closed ticket back in the admin's list")
    void userWritesAgain_reopens() throws Exception {
        Admin admin = createAdmin("admin@venus.test");
        Client client = createClient("client@venus.test");
        long ticketId = openTicket(client, "Help");

        adminReplies(admin, ticketId, "Done.").andExpect(status().isOk());
        userWrites(client, ticketId, "It still does not work.").andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("OPEN"));
        assertThat(ids(inbox(admin, ""))).containsExactly(ticketId);

        mvc.perform(post("/admin/support/tickets/" + ticketId + "/close").header("Authorization", bearer(admin)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.ticket.status").value("CLOSED"));
        assertThat(inbox(admin, "")).isEmpty();
        userWrites(client, ticketId, "One more thing.").andExpect(status().isOk());
        assertThat(ids(inbox(admin, ""))).containsExactly(ticketId);
    }

    @Test
    @DisplayName("Close and reopen by an admin, every admin action in the audit log with the user as target")
    void closeReopen_audited() throws Exception {
        Admin admin = createAdmin("admin@venus.test");
        Client client = createClient("client@venus.test");
        long ticketId = openTicket(client, "Thank you");

        mvc.perform(post("/admin/support/tickets/" + ticketId + "/close").header("Authorization", bearer(admin)))
                .andExpect(status().isOk());
        mvc.perform(post("/admin/support/tickets/" + ticketId + "/reopen").header("Authorization", bearer(admin)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.ticket.status").value("OPEN"));
        adminReplies(admin, ticketId, "You're welcome").andExpect(status().isOk());

        JsonNode logs = getJson(admin, "/admin/logs");
        List<String> actions = new ArrayList<>();
        logs.forEach(e -> actions.add(e.get("actionType").asString()));
        assertThat(actions).containsExactly("SUPPORT_REPLY", "SUPPORT_REOPEN", "SUPPORT_CLOSE"); // newest first
        assertThat(logs.get(0).get("targetId").asString()).isEqualTo(client.getId().toString());
        assertThat(logs.get(0).get("details").asString()).contains("#" + ticketId).contains("Thank you");
    }

    @Test
    @DisplayName("Inbox filters: status, and search by user name, email, user id, ticket number or subject")
    void inbox_filtersAndSearch() throws Exception {
        Admin admin = createAdmin("admin@venus.test");
        Client alice = createClient("alice@venus.test");
        Worker bob = createWorker("bob@venus.test");
        long a1 = openTicket(alice, "Payment question");
        long b1 = openTicket(bob, "Photos missing");
        long a2 = openTicket(alice, "Second question");
        adminReplies(admin, a2, "Answered").andExpect(status().isOk());

        assertThat(ids(inbox(admin, "?status=ALL"))).containsExactly(a1, b1, a2);
        assertThat(ids(inbox(admin, "?status=PENDING"))).containsExactly(a1, b1);
        assertThat(ids(inbox(admin, "?status=ALL&q=ALICE@venus"))).containsExactly(a1, a2);
        assertThat(ids(inbox(admin, "?status=ALL&q=" + bob.getId()))).containsExactly(b1);
        assertThat(ids(json.readTree(mvc.perform(get("/admin/support/tickets").header("Authorization", bearer(admin))
                        .param("status", "ALL").param("q", "#" + b1))
                .andReturn().getResponse().getContentAsString()))).containsExactly(b1);
        assertThat(ids(inbox(admin, "?status=ALL&q=photos"))).containsExactly(b1);
        assertThat(ids(inbox(admin, "?status=ALL&q=" + reload(alice).getUsername()))).containsExactly(a1, a2);

        // A user's tickets are grouped: count in each row, the others listed when one is opened
        assertThat(inbox(admin, "?status=ALL").get(0).get("userTicketCount").asLong()).isEqualTo(2);
        JsonNode detail = getJson(admin, "/admin/support/tickets/" + a1);
        assertThat(ids(detail.get("otherTickets"))).containsExactly(a2);
    }

    @Test
    @DisplayName("Pending counts add up messages, certifications and reports to handle")
    void pendingCounts_allKinds() throws Exception {
        Admin admin = createAdmin("admin@venus.test");
        Client client = createClient("client@venus.test");
        Worker worker = createVisibleWorker("luna@venus.test");
        openTicket(client, "Help");
        reportRepository.save(new Report(worker, client, "Fake photos"));

        mvc.perform(get("/admin/pending-counts").header("Authorization", bearer(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.messages").value(1))
                .andExpect(jsonPath("$.reports").value(1))
                .andExpect(jsonPath("$.certifications").value(0))
                .andExpect(jsonPath("$.minors").value(0))
                .andExpect(jsonPath("$.total").value(2));
    }

    @Test
    @DisplayName("Advertisers declaring an age under 18 are counted for the admins until one of them is banned")
    void pendingCounts_minors() throws Exception {
        Admin admin = createAdmin("admin@venus.test");
        Worker minor = createVisibleWorker("minor@venus.test");
        minor.setBirthdate(java.time.LocalDate.now().minusYears(17));
        workerRepository.save(minor);
        Worker almost = createVisibleWorker("eighteen@venus.test");
        almost.setBirthdate(java.time.LocalDate.now().minusYears(18)); // 18 today: adult
        workerRepository.save(almost);

        mvc.perform(get("/admin/pending-counts").header("Authorization", bearer(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.minors").value(1))
                .andExpect(jsonPath("$.total").value(1));

        minor.setBanned(true);
        workerRepository.save(minor);
        mvc.perform(get("/admin/pending-counts").header("Authorization", bearer(admin)))
                .andExpect(jsonPath("$.minors").value(0));
    }

    // ── Privacy ──────────────────────────────────────────────────────────────

    @Test
    @DisplayName("Another user's ticket does not exist for you: read, write and mark as read all give 404")
    void otherUsersTicket_notFound() throws Exception {
        Client owner = createClient("owner@venus.test");
        Client intruder = createClient("intruder@venus.test");
        Worker worker = createWorker("worker@venus.test");
        long ticketId = openTicket(owner, "Private");

        for (VenusUser other : List.of(intruder, worker)) {
            mvc.perform(get("/account/support/tickets/" + ticketId).header("Authorization", bearer(other)))
                    .andExpect(status().isNotFound());
            userWrites(other, ticketId, "Hijack").andExpect(status().isNotFound());
            mvc.perform(post("/account/support/tickets/" + ticketId + "/read").header("Authorization", bearer(other)))
                    .andExpect(status().isNotFound());
            assertThat(getJson(other, "/account/support/tickets")).isEmpty();
        }
        assertThat(messageRepository.countByTicketId(ticketId)).isEqualTo(1);
    }

    @Test
    @DisplayName("Admins cannot open tickets as users")
    void admin_cannotUseUserSide() throws Exception {
        Admin admin = createAdmin("admin@venus.test");
        open(admin, "Subject", "Message").andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("A deleted user's tickets go with the account; an admin's replies can outlive the admin's account")
    void accountDeletion() throws Exception {
        Admin admin = createAdmin("admin@venus.test");
        Admin otherAdmin = createAdmin("other@venus.test");
        Client client = createClient("client@venus.test");
        Client stays = createClient("stays@venus.test");
        long gone = openTicket(client, "Delete me");
        long kept = openTicket(stays, "Keep me");
        adminReplies(otherAdmin, kept, "Answer from an admin who leaves").andExpect(status().isOk());

        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .delete("/admin/users/" + client.getId()).header("Authorization", bearer(admin)))
                .andExpect(status().is2xxSuccessful());
        assertThat(ticketRepository.findById(gone)).isEmpty();

        // Admins cannot be deleted through the API today; this is what account cleanup does for one
        tx.executeWithoutResult(s -> {
            messageRepository.clearAuthor(otherAdmin.getId());
            ticketRepository.clearHandledBy(otherAdmin.getId());
        });
        JsonNode detail = getJson(admin, "/admin/support/tickets/" + kept);
        assertThat(detail.get("messages").get(1).get("fromAdmin").asBoolean()).isTrue();
        assertThat(detail.get("messages").get(1).get("admin").isNull()).isTrue();
        assertThat(detail.get("ticket").get("handledBy").isNull()).isTrue();
    }

    // ── Hostile input and limits ─────────────────────────────────────────────

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {
            "{}",
            "{\"subject\":\"\",\"message\":\"Hello\"}",
            "{\"subject\":\"   \",\"message\":\"Hello\"}",
            "{\"subject\":\"Hello\",\"message\":\"\"}",
            "{\"subject\":\"Hello\",\"message\":\"\\n\\t \"}",
            "{\"subject\":null,\"message\":\"Hello\"}",
            "{\"subject\":[\"x\"],\"message\":\"Hello\"}",
            "not json"
    })
    @DisplayName("Invalid new ticket: 400, nothing saved")
    void invalidTicket_rejected(String body) throws Exception {
        Client client = createClient("client@venus.test");
        mvc.perform(post("/account/support/tickets").header("Authorization", bearer(client))
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest());
        assertThat(ticketRepository.count()).isZero();
    }

    @Test
    @DisplayName("Subject and messages longer than the limits: 400")
    void tooLong_rejected() throws Exception {
        Admin admin = createAdmin("admin@venus.test");
        Client client = createClient("client@venus.test");
        open(client, "s".repeat(InputLimits.SUPPORT_SUBJECT_MAX + 1), "Hello").andExpect(status().isBadRequest());
        open(client, "Hello", "m".repeat(InputLimits.SUPPORT_MESSAGE_MAX + 1)).andExpect(status().isBadRequest());

        long ticketId = openTicket(client, "s".repeat(InputLimits.SUPPORT_SUBJECT_MAX));
        userWrites(client, ticketId, "m".repeat(InputLimits.SUPPORT_MESSAGE_MAX + 1)).andExpect(status().isBadRequest());
        adminReplies(admin, ticketId, "m".repeat(InputLimits.SUPPORT_MESSAGE_MAX + 1)).andExpect(status().isBadRequest());
        adminReplies(admin, ticketId, "  ").andExpect(status().isBadRequest());
        userWrites(client, ticketId, "m".repeat(InputLimits.SUPPORT_MESSAGE_MAX)).andExpect(status().isOk());
    }

    @Test
    @DisplayName("Bad ids, bad status filter and too long search: 4xx, never 500")
    void badParameters_clientErrors() throws Exception {
        Admin admin = createAdmin("admin@venus.test");
        Client client = createClient("client@venus.test");
        mvc.perform(get("/account/support/tickets/not-a-number").header("Authorization", bearer(client)))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/account/support/tickets/999").header("Authorization", bearer(client)))
                .andExpect(status().isNotFound());
        mvc.perform(get("/admin/support/tickets/999").header("Authorization", bearer(admin)))
                .andExpect(status().isNotFound());
        adminReplies(admin, 999, "Hello").andExpect(status().isNotFound());
        mvc.perform(get("/admin/support/tickets?status=EVERYTHING").header("Authorization", bearer(admin)))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/admin/support/tickets?q=" + "x".repeat(InputLimits.SEARCH_MAX + 1)).header("Authorization", bearer(admin)))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("Message content is stored as typed (HTML is not interpreted by the API; the front displays it as text)")
    void htmlKeptAsText() throws Exception {
        Client client = createClient("client@venus.test");
        open(client, "<b>Hi</b>", "<script>alert(1)</script>").andExpect(status().isCreated())
                .andExpect(jsonPath("$.subject").value("<b>Hi</b>"))
                .andExpect(jsonPath("$.messages[0].content").value("<script>alert(1)</script>"));
    }

    @Test
    @DisplayName("At most 5 tickets waiting for an admin per user")
    void openTicketsLimit() throws Exception {
        Admin admin = createAdmin("admin@venus.test");
        Client client = createClient("client@venus.test");
        List<Long> tickets = new ArrayList<>();
        for (int i = 0; i < InputLimits.SUPPORT_OPEN_TICKETS_MAX; i++) tickets.add(openTicket(client, "Ticket " + i));
        open(client, "One too many", "Hello").andExpect(status().isConflict());

        // Once an admin answered one, a new ticket is allowed again
        adminReplies(admin, tickets.getFirst(), "Answered").andExpect(status().isOk());
        open(client, "Now allowed", "Hello").andExpect(status().isCreated());
    }

    @Test
    @DisplayName("At most 20 messages per hour per user (new tickets included): then 429")
    void hourlyRateLimit() throws Exception {
        Client client = createClient("client@venus.test");
        long ticketId = openTicket(client, "Flood");
        for (int i = 1; i < InputLimits.SUPPORT_MESSAGES_PER_HOUR; i++) {
            userWrites(client, ticketId, "Message " + i).andExpect(status().isOk());
        }
        userWrites(client, ticketId, "One too many").andExpect(status().isTooManyRequests());
        open(client, "New ticket", "Hello").andExpect(status().isTooManyRequests());

        // The limit is per account: another user is not affected
        Client other = createClient("other@venus.test");
        openTicket(other, "Unaffected");
    }

    @Test
    @DisplayName("Inbox filter: the conversations where a given admin wrote; a bad id gives 400")
    void inboxWrittenBy() throws Exception {
        Admin anna = createAdmin("anna@venus.test");
        Admin boris = createAdmin("boris@venus.test");
        Client client = createClient("visitor@venus.test");
        long first = openTicket(client, "First");
        long second = openTicket(client, "Second");
        long third = openTicket(client, "Third");
        adminReplies(anna, first, "Anna here").andExpect(status().isOk());
        adminReplies(boris, second, "Boris here").andExpect(status().isOk());
        adminReplies(anna, second, "Anna too").andExpect(status().isOk());

        assertThat(ids(inbox(anna, "?status=ALL&admin=" + anna.getId()))).containsExactlyInAnyOrder(first, second);
        assertThat(ids(inbox(anna, "?status=ALL&admin=" + boris.getId()))).containsExactly(second);
        assertThat(ids(inbox(anna, "?status=ALL"))).containsExactlyInAnyOrder(first, second, third);
        assertThat(ids(inbox(anna, "?status=ALL&admin=" + java.util.UUID.randomUUID()))).isEmpty();
        mvc.perform(get("/admin/support/tickets?admin=not-an-id").header("Authorization", bearer(anna)))
                .andExpect(status().isBadRequest());
    }
}
