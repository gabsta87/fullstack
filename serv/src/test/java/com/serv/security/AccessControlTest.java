package com.serv.security;

import com.serv.common.AdminRight;
import com.serv.database.entities.*;
import com.serv.support.IntegrationTest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.MediaType;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AccessControlTest extends IntegrationTest {

    // ── Public profiles ──────────────────────────────────────────────────────

    @Nested
    class PublicProfiles {

        private Worker hiddenBy(Consumer<Worker> change) {
            Worker w = createVisibleWorker("w" + UUID.randomUUID().toString().substring(0, 8) + "@venus.test");
            Worker fresh = workerRepository.findById(w.getId()).orElseThrow();
            change.accept(fresh);
            return workerRepository.save(fresh);
        }

        @Test
        @DisplayName("A complete, active profile is public")
        void visibleProfile() throws Exception {
            Worker w = createVisibleWorker("luna@venus.test");
            mvc.perform(get("/workers/" + w.getId())).andExpect(status().isOk())
                    .andExpect(jsonPath("$.email").doesNotExist())
                    .andExpect(jsonPath("$.verificationCode").doesNotExist())
                    .andExpect(jsonPath("$.birthdate").doesNotExist());
        }

        @Test
        @DisplayName("Banned, locked, hidden, expired, incomplete and minor profiles are not public")
        void nonPublicProfiles() throws Exception {
            for (Worker w : new Worker[]{
                    hiddenBy(x -> x.setBanned(true)),
                    hiddenBy(x -> x.setLocked(true)),
                    hiddenBy(x -> x.setHidden(true)),
                    hiddenBy(x -> x.setExpired(true)),
                    hiddenBy(x -> x.setInvalid(true)),
                    hiddenBy(x -> x.setBirthdate(java.time.LocalDate.now().minusYears(17)))}) {
                mvc.perform(get("/workers/" + w.getId())).andExpect(status().isNotFound());
                mvc.perform(get("/workers/" + w.getId()).header("Authorization", bearer(createClient(
                        "c" + UUID.randomUUID().toString().substring(0, 8) + "@venus.test")))).andExpect(status().isNotFound());
            }
        }

        @Test
        @DisplayName("Favorites list only the profiles that are public now; one that is public again comes back")
        void favoritesOnlyPublic() throws Exception {
            Client c = createClient("fan@venus.test");
            Worker stays = createVisibleWorker("stays@venus.test");
            Worker[] leaving = {createVisibleWorker("hidden@venus.test"), createVisibleWorker("banned@venus.test"),
                    createVisibleWorker("terms@venus.test")};
            for (Worker w : new Worker[]{stays, leaving[0], leaving[1], leaving[2]}) {
                mvc.perform(post("/account/client/favorites/" + w.getId()).header("Authorization", bearer(c)))
                        .andExpect(status().isOk());
            }
            List<Consumer<Worker>> changes = List.of(
                    x -> x.setHidden(true),
                    x -> x.setBanned(true),
                    // New worker terms not accepted, delay over (the case of the report)
                    x -> { x.setTermsAccepted(false); x.setTermsGraceUntil(null); });
            for (int i = 0; i < leaving.length; i++) {
                Worker fresh = workerRepository.findById(leaving[i].getId()).orElseThrow();
                changes.get(i).accept(fresh);
                workerRepository.save(fresh);
            }

            for (String path : new String[]{"/account/client/me", "/account/client/favorites/" + stays.getId()}) {
                var call = path.endsWith("me") ? get(path) : post(path);
                mvc.perform(call.header("Authorization", bearer(c))).andExpect(status().isOk())
                        .andExpect(jsonPath("$.favorites.length()").value(1))
                        .andExpect(jsonPath("$.favorites[0].id").value(stays.getId().toString()));
            }
            mvc.perform(get("/account/client/favorites").header("Authorization", bearer(c)))
                    .andExpect(jsonPath("$.length()").value(1));

            Worker back = workerRepository.findById(leaving[0].getId()).orElseThrow();
            back.setHidden(false);
            workerRepository.save(back);
            mvc.perform(get("/account/client/me").header("Authorization", bearer(c)))
                    .andExpect(jsonPath("$.favorites.length()").value(2));
        }

        @Test
        @DisplayName("Admins can still open a non-public profile; so can its owner")
        void adminAndOwnerCanSee() throws Exception {
            Worker banned = hiddenBy(x -> x.setHidden(true));
            mvc.perform(get("/workers/" + banned.getId()).header("Authorization", bearer(createAdmin("admin@venus.test"))))
                    .andExpect(status().isOk());
            mvc.perform(get("/workers/" + banned.getId()).header("Authorization", bearer(banned)))
                    .andExpect(status().isOk());
        }

        @Test
        @DisplayName("Gallery only lists public profiles")
        void galleryFilters() throws Exception {
            Worker visible = createVisibleWorker("luna@venus.test");
            hiddenBy(x -> x.setBanned(true));
            createWorker("incomplete@venus.test");
            mvc.perform(get("/workers")).andExpect(status().isOk())
                    .andExpect(jsonPath("$.length()").value(1))
                    .andExpect(jsonPath("$[0].id").value(visible.getId().toString()));
        }

        @ParameterizedTest
        @ValueSource(strings = {"page=-5", "page=abc", "minAge=abc", "zoneId=undefined", "bodyType=%27%20OR%201%3D1",
                "username=%25%25%25", "username=%27%3B%20DROP%20TABLE%20users%3B--"})
        @DisplayName("Odd gallery filters never cause a server error")
        void galleryOddFilters(String query) throws Exception {
            int code = mvc.perform(get("/workers?" + query)).andReturn().getResponse().getStatus();
            assertThat(code).isIn(200, 400);
        }

        @Test
        @DisplayName("Gallery rejects absurdly long search strings")
        void galleryLongSearch() throws Exception {
            mvc.perform(get("/workers").param("username", "x".repeat(500))).andExpect(status().isBadRequest());
        }

        @Test
        @DisplayName("Unknown or malformed profile ids give 404 / 400, never 500")
        void badIds() throws Exception {
            mvc.perform(get("/workers/" + UUID.randomUUID())).andExpect(status().isNotFound());
            mvc.perform(get("/workers/not-a-uuid")).andExpect(status().isBadRequest());
        }
    }

    // ── Clients ──────────────────────────────────────────────────────────────

    @Nested
    class Clients {

        @Test
        @DisplayName("Comments are validated and trimmed")
        void commentValidation() throws Exception {
            Client c = createClient("client@venus.test");
            Worker w = createVisibleWorker("luna@venus.test");
            String url = "/account/client/comment";

            for (String body : new String[]{
                    toJson(Map.of("content", "", "workerId", w.getId().toString())),
                    toJson(Map.of("content", "   ", "workerId", w.getId().toString())),
                    toJson(Map.of("content", "x".repeat(2001), "workerId", w.getId().toString())),
                    toJson(Map.of("content", "Hello", "workerId", "not-a-uuid")),
                    toJson(Map.of("content", "Hello")),
                    "{}"}) {
                mvc.perform(post(url).header("Authorization", bearer(c)).contentType(MediaType.APPLICATION_JSON).content(body))
                        .andExpect(status().isBadRequest());
            }
            assertThat(commentRepository.count()).isZero();

            mvc.perform(post(url).header("Authorization", bearer(c)).contentType(MediaType.APPLICATION_JSON)
                    .content(toJson(Map.of("content", "  Great  ", "workerId", w.getId().toString()))))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.content").value("Great"));
        }

        @Test
        @DisplayName("A visitor always comments under a pseudonym, never derived from the email")
        void commentPseudonym() throws Exception {
            mvc.perform(post("/auth/register/client").contentType(MediaType.APPLICATION_JSON)
                    .content(toJson(Map.of("email", "jane.doe@venus.test", "password", PASSWORD)))).andExpect(status().isOk());
            Client fresh = clientRepository.findAll().stream()
                    .filter(x -> x.getEmail().getValue().equals("jane.doe@venus.test")).findFirst().orElseThrow();
            assertThat(fresh.getUsername()).matches("visitor-\\d{4}");

            // Account created before pseudonyms existed: it gets one when it comments.
            Client legacy = clientRepository.findById(fresh.getId()).orElseThrow();
            legacy.setUsername(null);
            clientRepository.save(legacy);
            Worker w = createVisibleWorker("luna@venus.test");
            mvc.perform(post("/account/client/comment").header("Authorization", bearer(legacy)).contentType(MediaType.APPLICATION_JSON)
                    .content(toJson(Map.of("content", "Hello", "workerId", w.getId().toString()))))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.authorUsername").value(org.hamcrest.Matchers.matchesPattern("visitor-\\d{4}")));

            // Clearing the name gives a new pseudonym instead of nothing.
            mvc.perform(patch("/account/data").header("Authorization", bearer(legacy)).contentType(MediaType.APPLICATION_JSON)
                    .content("{\"username\":\"   \"}")).andExpect(status().isOk());
            assertThat(clientRepository.findById(fresh.getId()).orElseThrow().getUsername()).matches("visitor-\\d{4}");
        }

        @Test
        @DisplayName("A visitor changes their username without a password; another account's name, any case, is refused")
        void visitorUsername() throws Exception {
            Client c = createClient("client@venus.test");
            Client other = createClient("other@venus.test");
            Worker w = createVisibleWorker("luna@venus.test");
            String otherName = clientRepository.findById(other.getId()).orElseThrow().getUsername();
            String workerName = workerRepository.findById(w.getId()).orElseThrow().getUsername();

            java.util.function.Function<String, org.springframework.test.web.servlet.ResultActions> rename = name -> {
                try {
                    return mvc.perform(patch("/account/data").header("Authorization", bearer(c))
                            .contentType(MediaType.APPLICATION_JSON).content(toJson(Map.of("username", name))));
                } catch (Exception e) { throw new RuntimeException(e); }
            };

            rename.apply("  Night Owl  ").andExpect(status().isOk());
            assertThat(clientRepository.findById(c.getId()).orElseThrow().getUsername()).isEqualTo("Night Owl");
            rename.apply("night owl").andExpect(status().isOk()); // their own name, other case

            rename.apply(otherName.toUpperCase()).andExpect(status().isConflict());
            rename.apply(workerName).andExpect(status().isConflict());
            rename.apply("x".repeat(51)).andExpect(status().isBadRequest());
            rename.apply("Bad\u0000Name").andExpect(status().isBadRequest());
            rename.apply("Line\nBreak").andExpect(status().isBadRequest());
            assertThat(clientRepository.findById(c.getId()).orElseThrow().getUsername()).isEqualTo("night owl");

            // Reviews are signed with the new name
            mvc.perform(post("/account/client/comment").header("Authorization", bearer(c)).contentType(MediaType.APPLICATION_JSON)
                    .content(toJson(Map.of("content", "Hello", "workerId", w.getId().toString()))))
                    .andExpect(jsonPath("$.authorUsername").value("night owl"));
        }

        @Test
        @DisplayName("A password change notifies the account; an email change notifies the previous address")
        void credentialChangeNotices() throws Exception {
            Client c = createClient("client@venus.test");
            mvc.perform(patch("/account/data").header("Authorization", bearer(c)).header("Accept-Language", "fr")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(toJson(Map.of("oldPassword", PASSWORD, "password", "Another-Horse-77"))))
                    .andExpect(status().isOk());
            var sent = org.mockito.ArgumentCaptor.forClass(jakarta.mail.internet.MimeMessage.class);
            org.mockito.Mockito.verify(mailSender).send(sent.capture());
            assertThat(sent.getValue().getSubject()).isEqualTo("Votre mot de passe Venus a été modifié");
            assertThat(sent.getValue().getAllRecipients()[0].toString()).isEqualTo("client@venus.test");

            org.mockito.Mockito.clearInvocations(mailSender);
            mvc.perform(patch("/account/data").header("Authorization", bearer(clientRepository.findById(c.getId()).orElseThrow()))
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(toJson(Map.of("oldPassword", "Another-Horse-77", "email", "new@venus.test"))))
                    .andExpect(status().isOk());
            org.mockito.Mockito.verify(mailSender, org.mockito.Mockito.times(2)).send(sent.capture());
            assertThat(sent.getAllValues().stream().map(m -> {
                try { return m.getAllRecipients()[0] + " " + m.getSubject(); } catch (Exception e) { throw new RuntimeException(e); }
            })).contains("client@venus.test The email address of your Venus account was changed");

            // Wrong current password: nothing changes, nothing is sent
            org.mockito.Mockito.clearInvocations(mailSender);
            mvc.perform(patch("/account/data").header("Authorization", bearer(clientRepository.findById(c.getId()).orElseThrow()))
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(toJson(Map.of("oldPassword", "wrong", "password", "Third-Horse-99"))))
                    .andExpect(status().isUnauthorized());
            org.mockito.Mockito.verifyNoInteractions(mailSender);
        }

        @Test
        @DisplayName("Comments cannot target a hidden or banned profile")
        void commentOnHiddenProfile() throws Exception {
            Client c = createClient("client@venus.test");
            Worker w = createVisibleWorker("luna@venus.test");
            Worker fresh = workerRepository.findById(w.getId()).orElseThrow();
            fresh.setBanned(true);
            workerRepository.save(fresh);
            mvc.perform(post("/account/client/comment").header("Authorization", bearer(c)).contentType(MediaType.APPLICATION_JSON)
                    .content(toJson(Map.of("content", "Hello", "workerId", w.getId().toString()))))
                    .andExpect(status().isNotFound());
        }

        @Test
        @DisplayName("A client cannot delete another client's comment")
        void cannotDeleteOthersComment() throws Exception {
            Client author = createClient("author@venus.test");
            Client attacker = createClient("attacker@venus.test");
            Worker w = createVisibleWorker("luna@venus.test");
            Comment comment = commentRepository.save(new Comment(author, w, "Mine"));

            mvc.perform(delete("/account/client/comment/" + comment.getId()).header("Authorization", bearer(attacker)))
                    .andExpect(status().isForbidden());
            assertThat(commentRepository.findById(comment.getId())).isPresent();
        }

        @Test
        @DisplayName("Reports are validated")
        void reportValidation() throws Exception {
            Client c = createClient("client@venus.test");
            Worker w = createVisibleWorker("luna@venus.test");
            for (String body : new String[]{
                    toJson(Map.of("reason", "", "workerId", w.getId().toString())),
                    toJson(Map.of("reason", "x".repeat(1001), "workerId", w.getId().toString())),
                    toJson(Map.of("reason", "Fake", "workerId", "abc")),
                    "{}"}) {
                mvc.perform(post("/account/client/report-account").header("Authorization", bearer(c))
                        .contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isBadRequest());
            }
        }

        @Test
        @DisplayName("Favorites only accept public profiles")
        void favoritesOnlyPublic() throws Exception {
            Client c = createClient("client@venus.test");
            Worker incomplete = createWorker("incomplete@venus.test");
            mvc.perform(post("/account/client/favorites/" + incomplete.getId()).header("Authorization", bearer(c)))
                    .andExpect(status().isNotFound());
            mvc.perform(post("/account/client/favorites/" + UUID.randomUUID()).header("Authorization", bearer(c)))
                    .andExpect(status().isNotFound());
        }
    }

    // ── Account settings ─────────────────────────────────────────────────────

    @Nested
    class AccountSettings {

        private org.springframework.test.web.servlet.ResultActions patchData(VenusUser user, Map<String, ?> body) throws Exception {
            return mvc.perform(patch("/account/data").header("Authorization", bearer(user))
                    .contentType(MediaType.APPLICATION_JSON).content(toJson(body)));
        }

        @Test
        @DisplayName("Changing the password requires the current password")
        void passwordNeedsOld() throws Exception {
            Client c = createClient("client@venus.test");
            patchData(c, Map.of("password", "New-Password-1")).andExpect(status().isBadRequest());
            patchData(c, Map.of("password", "New-Password-1", "oldPassword", "wrong")).andExpect(status().isUnauthorized());
            assertThat(reload(c).checkPassword(PASSWORD)).isTrue();
        }

        @Test
        @DisplayName("A password change revokes old tokens and returns a new one")
        void passwordChangeRotatesToken() throws Exception {
            Client c = createClient("client@venus.test");
            String oldAuth = bearer(c);
            String newToken = patchData(c, Map.of("password", "New-Password-1", "oldPassword", PASSWORD))
                    .andExpect(status().isOk())
                    .andExpect(header().exists("X-Auth-Token"))
                    .andReturn().getResponse().getHeader("X-Auth-Token");

            mvc.perform(get("/auth/session-check").header("Authorization", oldAuth)).andExpect(status().isUnauthorized());
            mvc.perform(get("/auth/session-check").header("Authorization", "Bearer " + newToken)).andExpect(status().isOk());
        }

        @Test
        @DisplayName("The new password must follow the policy")
        void passwordPolicy() throws Exception {
            Client c = createClient("client@venus.test");
            patchData(c, Map.of("password", "short", "oldPassword", PASSWORD)).andExpect(status().isBadRequest());
            assertThat(reload(c).checkPassword(PASSWORD)).isTrue();
        }

        @Test
        @DisplayName("Changing the email requires the current password and a free, valid address")
        void emailChange() throws Exception {
            Client c = createClient("client@venus.test");
            createClient("taken@venus.test");
            patchData(c, Map.of("email", "new@venus.test")).andExpect(status().isBadRequest());
            patchData(c, Map.of("email", "TAKEN@venus.test", "oldPassword", PASSWORD)).andExpect(status().isConflict());
            patchData(c, Map.of("email", "not-an-email", "oldPassword", PASSWORD)).andExpect(status().isBadRequest());
            assertThat(reload(c).getEmail().getValue()).isEqualTo("client@venus.test");
        }

        @Test
        @DisplayName("A failed check leaves the account untouched (no partial update)")
        void noPartialUpdate() throws Exception {
            Client c = createClient("client@venus.test");
            patchData(c, Map.of("username", "Renamed", "password", "short", "oldPassword", PASSWORD))
                    .andExpect(status().isBadRequest());
            assertThat(reload(c).getUsername()).isEqualTo("client");
        }

        @Test
        @DisplayName("Usernames are limited in size")
        void usernameSize() throws Exception {
            Client c = createClient("client@venus.test");
            patchData(c, Map.of("username", "x".repeat(51))).andExpect(status().isBadRequest());
        }
    }

    // ── Admin privileges ─────────────────────────────────────────────────────

    @Nested
    class AdminPrivileges {

        private org.springframework.test.web.servlet.ResultActions setStatus(Admin actor, VenusUser target, String body) throws Exception {
            return mvc.perform(post("/admin/profiles/" + target.getId() + "/status").header("Authorization", bearer(actor))
                    .contentType(MediaType.APPLICATION_JSON).content(body));
        }

        @Test
        @DisplayName("An admin can ban a worker, which ends the worker's sessions")
        void adminBansWorker() throws Exception {
            Admin admin = createAdmin("admin@venus.test");
            Worker w = createVisibleWorker("luna@venus.test");
            String workerAuth = bearer(w);
            setStatus(admin, w, "{\"banned\":true}").andExpect(status().isOk());
            mvc.perform(get("/account/worker/me").header("Authorization", workerAuth)).andExpect(status().isUnauthorized());
        }

        @Test
        @DisplayName("Without the STAFF right, an admin cannot ban, lock or delete another admin")
        void adminCannotTouchAdmin() throws Exception {
            Admin admin = createAdmin("admin@venus.test", AdminRight.MODERATION, AdminRight.SITE, AdminRight.LEGAL);
            Admin other = createAdmin("other@venus.test");
            setStatus(admin, other, "{\"banned\":true}").andExpect(status().isForbidden());
            setStatus(admin, other, "{\"locked\":true}").andExpect(status().isForbidden());
            mvc.perform(delete("/admin/users/" + other.getId()).header("Authorization", bearer(admin)))
                    .andExpect(status().isForbidden());
            assertThat(reload(other).isBanned()).isFalse();
            assertThat(userRepository.findById(other.getId())).isPresent();
        }

        @Test
        @DisplayName("Nobody can ban or delete a super admin")
        void superAdminProtected() throws Exception {
            Admin admin = createAdmin("admin@venus.test");
            SuperAdmin root = createSuperAdmin("root@venus.test");
            SuperAdmin root2 = createSuperAdmin("root2@venus.test");
            setStatus(admin, root, "{\"banned\":true}").andExpect(status().isForbidden());
            setStatus(root2, root, "{\"banned\":true}").andExpect(status().isForbidden());
            mvc.perform(delete("/admin/users/" + root.getId()).header("Authorization", bearer(admin)))
                    .andExpect(status().isForbidden());
        }

        @Test
        @DisplayName("A super admin can moderate admins")
        void superAdminModeratesAdmins() throws Exception {
            SuperAdmin root = createSuperAdmin("root@venus.test");
            Admin admin = createAdmin("admin@venus.test");
            setStatus(root, admin, "{\"banned\":true}").andExpect(status().isOk());
            assertThat(reload(admin).isBanned()).isTrue();
        }

        @Test
        @DisplayName("An admin cannot change their own status")
        void noSelfStatus() throws Exception {
            Admin admin = createAdmin("admin@venus.test");
            setStatus(admin, admin, "{\"banned\":false,\"locked\":false}").andExpect(status().isBadRequest());
        }

        @Test
        @DisplayName("Credit days are bounded")
        void creditDaysBounded() throws Exception {
            Admin admin = createAdmin("admin@venus.test");
            Worker w = createWorker("w@venus.test");
            for (int days : new int[]{-1, 100_000}) {
                mvc.perform(post("/admin/profiles/update-days").header("Authorization", bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(toJson(Map.of("workerId", w.getId().toString(), "newDaysValue", days, "reason", "test"))))
                        .andExpect(status().isBadRequest());
            }
        }

        @Test
        @DisplayName("Region names are validated and loops in the hierarchy are refused")
        void regions() throws Exception {
            Admin admin = createAdmin("admin@venus.test");
            String auth = bearer(admin);
            mvc.perform(post("/admin/region").header("Authorization", auth).contentType(MediaType.APPLICATION_JSON)
                    .content("{\"name\":\"\"}")).andExpect(status().isBadRequest());
            mvc.perform(post("/admin/region").header("Authorization", auth).contentType(MediaType.APPLICATION_JSON)
                    .content("{\"name\":\"Orphan\",\"parentId\":424242}")).andExpect(status().isNotFound());

            GeographicZone parent = zoneRepository.save(new GeographicZone("Parent", null));
            GeographicZone child = zoneRepository.save(new GeographicZone("Child", parent));

            mvc.perform(post("/admin/region").header("Authorization", auth).contentType(MediaType.APPLICATION_JSON)
                    .content(toJson(Map.of("id", parent.getId(), "name", "Parent", "parentId", child.getId()))))
                    .andExpect(status().isBadRequest());
            mvc.perform(post("/admin/region").header("Authorization", auth).contentType(MediaType.APPLICATION_JSON)
                    .content(toJson(Map.of("id", parent.getId(), "name", "Parent", "parentId", parent.getId()))))
                    .andExpect(status().isBadRequest());
        }

        @Test
        @DisplayName("Service names are validated and must stay unique")
        void services() throws Exception {
            Admin admin = createAdmin("admin@venus.test");
            String auth = bearer(admin);
            mvc.perform(post("/admin/service").header("Authorization", auth).contentType(MediaType.APPLICATION_JSON)
                    .content("{\"name\":\"  \"}")).andExpect(status().isBadRequest());
            mvc.perform(post("/admin/service").header("Authorization", auth).contentType(MediaType.APPLICATION_JSON)
                    .content("{\"name\":\"Massage\"}")).andExpect(status().isOk());
            mvc.perform(post("/admin/service").header("Authorization", auth).contentType(MediaType.APPLICATION_JSON)
                    .content("{\"name\":\"Massage\"}")).andExpect(status().isConflict());

            Service other = new Service();
            other.setName("Dinner");
            other = serviceRepository.save(other);
            mvc.perform(post("/admin/service").header("Authorization", auth).contentType(MediaType.APPLICATION_JSON)
                    .content(toJson(Map.of("id", other.getId(), "name", "Massage")))).andExpect(status().isConflict());
        }

        @Test
        @DisplayName("An admin invitation cannot reuse an existing account's email")
        void inviteExistingEmail() throws Exception {
            Admin admin = createAdmin("admin@venus.test");
            createClient("client@venus.test");
            mvc.perform(post("/admin/invite").header("Authorization", bearer(admin)).contentType(MediaType.APPLICATION_JSON)
                    .content("{\"email\":\"CLIENT@venus.test\"}")).andExpect(status().isConflict());
            mvc.perform(post("/admin/invite").header("Authorization", bearer(admin)).contentType(MediaType.APPLICATION_JSON)
                    .content("{\"email\":\"nope\"}")).andExpect(status().isBadRequest());
        }

        @Test
        @DisplayName("Admins delete a comment through /admin/comments/{id} only")
        void deleteComment() throws Exception {
            Admin admin = createAdmin("admin@venus.test");
            Comment comment = commentRepository.save(new Comment(createClient("c@venus.test"), createVisibleWorker("w@venus.test"), "Hi"));
            mvc.perform(delete("/admin/comment/" + comment.getId()).header("Authorization", bearer(admin)))
                    .andExpect(status().is4xxClientError());
            assertThat(commentRepository.findById(comment.getId())).isPresent();
            mvc.perform(delete("/admin/comments/" + comment.getId()).header("Authorization", bearer(admin)))
                    .andExpect(status().isOk());
            assertThat(commentRepository.findById(comment.getId())).isEmpty();
            mvc.perform(delete("/admin/comments/" + comment.getId()).header("Authorization", bearer(admin)))
                    .andExpect(status().isNotFound());
        }

        @Test
        @DisplayName("Audit snapshots of deleted items are valid JSON, whatever the name (MySQL json column)")
        void auditSnapshotsAreJson() throws Exception {
            Admin admin = createAdmin("admin@venus.test");
            Service service = serviceRepository.save(new Service("Quote \" and \\ backslash"));
            Comment comment = commentRepository.save(new Comment(createClient("c@venus.test"), createVisibleWorker("w@venus.test"), "Hi"));

            mvc.perform(patch("/admin/comments/" + comment.getId()).header("Authorization", bearer(admin))
                    .contentType(MediaType.TEXT_PLAIN).content("Edited")).andExpect(status().isOk());
            mvc.perform(delete("/admin/comments/" + comment.getId()).header("Authorization", bearer(admin)))
                    .andExpect(status().isOk());
            mvc.perform(delete("/admin/services/" + service.getId()).header("Authorization", bearer(admin)))
                    .andExpect(status().isOk());

            // H2 accepts any text in a json column, MySQL does not: parse every snapshot.
            var snapshots = jdbc.queryForList("SELECT target_snapshot FROM admin_audit_logs WHERE target_snapshot IS NOT NULL", String.class);
            assertThat(snapshots).hasSize(3);
            for (String snapshot : snapshots) {
                String raw = json.readTree(snapshot).isString() ? json.readTree(snapshot).asString() : snapshot;
                assertThat(json.readTree(raw).isObject()).as(snapshot).isTrue();
            }
            assertThat(snapshots).anySatisfy(x -> assertThat(x).contains("backslash"));
        }

        @Test
        @DisplayName("The audit log says who did what on which target, newest first")
        void auditLogReadable() throws Exception {
            Admin admin = createAdmin("admin@venus.test");
            Worker w = createVisibleWorker("luna@venus.test");
            mvc.perform(post("/admin/service").header("Authorization", bearer(admin)).contentType(MediaType.APPLICATION_JSON)
                    .content("{\"name\":\"Massage\"}")).andExpect(status().isOk());
            Comment comment = commentRepository.save(new Comment(createClient("c@venus.test"), w, "Original text"));
            mvc.perform(patch("/admin/comments/" + comment.getId()).header("Authorization", bearer(admin))
                    .contentType(MediaType.TEXT_PLAIN).content("Edited")).andExpect(status().isOk());

            mvc.perform(get("/admin/logs").header("Authorization", bearer(admin)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$[0].actionType").value("COMMENT_EDITED"))
                    .andExpect(jsonPath("$[0].adminName").value(admin.getUsername()))
                    .andExpect(jsonPath("$[0].targetSnapshot").value(org.hamcrest.Matchers.containsString(w.getId().toString())))
                    .andExpect(jsonPath("$[0].targetSnapshot").value(org.hamcrest.Matchers.containsString("Original text")))
                    .andExpect(jsonPath("$[1].actionType").value("CREATE_SERVICE"))
                    .andExpect(jsonPath("$[1].targetType").value("SERVICE"))
                    .andExpect(jsonPath("$[1].targetLabel").value("Massage"));
        }

        @Test
        @DisplayName("Admins cannot blank out a comment")
        void editCommentValidated() throws Exception {
            Admin admin = createAdmin("admin@venus.test");
            Comment comment = commentRepository.save(new Comment(createClient("c@venus.test"), createVisibleWorker("w@venus.test"), "Hi"));
            mvc.perform(patch("/admin/comments/" + comment.getId()).header("Authorization", bearer(admin))
                    .contentType(MediaType.TEXT_PLAIN).content("   ")).andExpect(status().isBadRequest());
        }
    }
}
