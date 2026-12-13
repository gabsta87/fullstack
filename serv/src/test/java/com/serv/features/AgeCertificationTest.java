package com.serv.features;

import tools.jackson.databind.JsonNode;
import com.serv.common.AdminRight;
import com.serv.database.entities.Admin;
import com.serv.database.entities.Worker;
import com.serv.database.repositories.IdentityDocumentRepository;
import com.serv.services.IdentityRetentionCleanup;
import com.serv.support.IntegrationTest;
import com.serv.support.TestImages;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.ResultActions;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Age certification: identity document (front and back) and a selfie holding it, reviewed by an admin. Required to
 * publish a profile; the images are kept (legal obligation), even after the account is closed, for 10 years.
 */
class AgeCertificationTest extends IntegrationTest {

    @Autowired private IdentityDocumentRepository documentRepository;
    @Autowired private IdentityRetentionCleanup retentionCleanup;

    /** A complete profile whose age is not certified yet: not published. */
    private Worker uncertified(String email) {
        Worker w = createVisibleWorker(email);
        w.clearAgeCertification();
        return workerRepository.save(w);
    }

    private ResultActions send(Worker w) throws Exception {
        return mvc.perform(multipart("/account/worker/age-verification")
                .file(new MockMultipartFile("document", "id.jpg", "image/jpeg", TestImages.jpeg(400, 260)))
                .file(new MockMultipartFile("documentBack", "id-back.jpg", "image/jpeg", TestImages.jpeg(400, 260)))
                .file(new MockMultipartFile("selfie", "me.png", "image/png", TestImages.png(300, 400)))
                .header("Authorization", bearer(w)));
    }

    private JsonNode queue(Admin admin) throws Exception {
        String body = mvc.perform(get("/admin/age-verifications").header("Authorization", bearer(admin)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return json.readTree(body);
    }

    private JsonNode documents(Admin admin, Worker w) throws Exception {
        String body = mvc.perform(get("/admin/workers/" + w.getId() + "/identity-documents").header("Authorization", bearer(admin)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return json.readTree(body);
    }

    private ResultActions decide(Admin admin, long id, String body) throws Exception {
        return mvc.perform(post("/admin/age-verifications/" + id + "/decision").header("Authorization", bearer(admin))
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private ResultActions patchProfile(Worker w, String body) throws Exception {
        return mvc.perform(patch("/account/worker/profile").header("Authorization", bearer(w))
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private Path privateFile(String url) {
        // /admin/age-documents/{workerId}/{file}
        String[] parts = url.split("/");
        return PRIVATE_MEDIA_DIR.resolve(parts[3]).resolve("age").resolve(parts[4]);
    }

    private long approve(Admin admin, Worker w) throws Exception {
        long id = queue(admin).get(0).get("id").asLong();
        decide(admin, id, "{\"approved\":true,\"documentBirthdate\":\"1995-04-12\"}").andExpect(status().isNoContent());
        return id;
    }

    @Test
    @DisplayName("Not published before the age is certified; approved: three images kept, the birthdate read replaces the declared one and is locked")
    void approve() throws Exception {
        Worker w = uncertified("luna@venus.test");
        Admin admin = createAdmin("mod@venus.test");
        mvc.perform(get("/workers/" + w.getId())).andExpect(status().isNotFound());
        java.util.List<String> issues = tx.execute(t -> workerRepository.findById(w.getId()).orElseThrow().profileIssues());
        assertThat(issues).contains("AGE_NOT_CERTIFIED");

        send(w).andExpect(status().isOk())
                .andExpect(jsonPath("$.ageCertified").value(false))
                .andExpect(jsonPath("$.ageVerification.status").value("PENDING_APPROVAL"));
        mvc.perform(get("/workers/" + w.getId())).andExpect(status().isNotFound());

        JsonNode item = queue(admin).get(0);
        assertThat(item.get("workerId").asString()).isEqualTo(w.getId().toString());
        assertThat(item.get("profilePhotoUrls")).hasSize(1);
        assertThat(item.get("workerEmail").asString()).isEqualTo("luna@venus.test");
        String frontUrl = item.get("documentUrl").asString();
        String backUrl = item.get("documentBackUrl").asString();
        String selfieUrl = item.get("selfieUrl").asString();
        assertThat(java.util.Set.of(frontUrl, backUrl, selfieUrl)).hasSize(3);
        mvc.perform(get(backUrl).header("Authorization", bearer(admin)))
                .andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.header()
                        .string("Cache-Control", org.hamcrest.Matchers.containsString("no-store")));
        // Never in the public media directory, never readable by the advertiser
        assertThat(Files.exists(MEDIA_DIR.resolve(w.getId().toString()).resolve("age"))).isFalse();
        mvc.perform(get(frontUrl).header("Authorization", bearer(w))).andExpect(status().isForbidden());

        long id = item.get("id").asLong();
        mvc.perform(post("/admin/age-verifications/" + id + "/lock").header("Authorization", bearer(admin)))
                .andExpect(status().isOk());
        // Another admin cannot decide while it is being reviewed
        decide(createAdmin("other@venus.test"), id, "{\"approved\":true,\"documentBirthdate\":\"1995-04-12\"}")
                .andExpect(status().isConflict());

        decide(admin, id, "{\"approved\":true,\"documentBirthdate\":\"1995-04-12\"}").andExpect(status().isNoContent());
        Worker after = reload(w);
        assertThat(after.isAgeCertified()).isTrue();
        assertThat(after.getBirthdate()).isEqualTo(LocalDate.of(1995, 4, 12));
        // Kept: the images stay readable by the admins
        for (String url : new String[]{frontUrl, backUrl, selfieUrl}) assertThat(privateFile(url)).exists();
        mvc.perform(get(frontUrl).header("Authorization", bearer(admin))).andExpect(status().isOk());
        assertThat(queue(admin)).isEmpty();
        JsonNode history = documents(admin, w);
        assertThat(history).hasSize(1);
        assertThat(history.get(0).get("status").asString()).isEqualTo("CERTIFIED");
        assertThat(history.get(0).get("backUrl").asString()).isEqualTo(backUrl);

        mvc.perform(get("/workers/" + w.getId())).andExpect(status().isOk())
                .andExpect(jsonPath("$.ageCertified").value(true))
                .andExpect(jsonPath("$.age").value(after.getAge()));
        // Already certified: nothing more to send
        send(w).andExpect(status().isConflict());

        // The certified birthdate is locked (another age is shown with the "chosen age" display)
        patchProfile(w, "{\"birthdate\":\"1990-01-01\"}").andExpect(status().isConflict());
        patchProfile(w, "{\"birthdate\":\"\"}").andExpect(status().isConflict());
        patchProfile(w, "{\"birthdate\":\"1995-04-12\"}").andExpect(status().isOk());
        patchProfile(w, "{\"birthdate\":\"not-a-date\"}").andExpect(status().isBadRequest());
        assertThat(reload(w).getBirthdate()).isEqualTo(LocalDate.of(1995, 4, 12));
    }

    @Test
    @DisplayName("Age shown: the real one with the badge, a chosen one (18 to 99) without it, or none; filters follow what is shown")
    void ageDisplay() throws Exception {
        Worker w = createVisibleWorker("luna@venus.test");
        int real = w.getAge();
        mvc.perform(get("/workers/" + w.getId()))
                .andExpect(jsonPath("$.age").value(real)).andExpect(jsonPath("$.ageCertified").value(true));

        patchProfile(w, "{\"ageDisplay\":\"CHOSEN\"}").andExpect(status().isBadRequest()); // no chosen age yet
        patchProfile(w, "{\"ageDisplay\":\"CHOSEN\",\"chosenAge\":40}").andExpect(status().isOk())
                .andExpect(jsonPath("$.ageDisplay").value("CHOSEN"))
                .andExpect(jsonPath("$.displayedAge").value(40));
        mvc.perform(get("/workers/" + w.getId()))
                .andExpect(jsonPath("$.age").value(40)).andExpect(jsonPath("$.ageCertified").value(false));
        mvc.perform(get("/workers").param("minAge", "39").param("maxAge", "41"))
                .andExpect(jsonPath("$[?(@.id == '" + w.getId() + "')].age").value(org.hamcrest.Matchers.contains(40)));
        mvc.perform(get("/workers").param("minAge", String.valueOf(real)).param("maxAge", String.valueOf(real)))
                .andExpect(jsonPath("$[?(@.id == '" + w.getId() + "')]").isEmpty());

        patchProfile(w, "{\"ageDisplay\":\"HIDDEN\"}").andExpect(status().isOk());
        mvc.perform(get("/workers/" + w.getId()))
                .andExpect(jsonPath("$.age").doesNotExist()).andExpect(jsonPath("$.ageCertified").value(false));
        mvc.perform(get("/workers")).andExpect(jsonPath("$[?(@.id == '" + w.getId() + "')]").isNotEmpty());
        mvc.perform(get("/workers").param("minAge", "18"))
                .andExpect(jsonPath("$[?(@.id == '" + w.getId() + "')]").isEmpty());

        patchProfile(w, "{\"ageDisplay\":\"REAL\"}").andExpect(status().isOk());
        mvc.perform(get("/workers/" + w.getId())).andExpect(jsonPath("$.ageCertified").value(true));
    }

    @ParameterizedTest
    @ValueSource(strings = {"{\"chosenAge\":17}", "{\"chosenAge\":100}", "{\"chosenAge\":-1}", "{\"chosenAge\":\"old\"}",
            "{\"ageDisplay\":\"YOUNG\"}", "{\"ageDisplay\":\"RRRRRRRRRRRRRRRRRRRRRRRRRRRRRRRRRRRRRRRR\"}"})
    @DisplayName("Invalid age display or chosen age gives 400 and changes nothing")
    void invalidAgeDisplay(String body) throws Exception {
        Worker w = createVisibleWorker("luna@venus.test");
        patchProfile(w, body).andExpect(status().isBadRequest());
        Worker after = reload(w);
        assertThat(after.getAgeDisplay()).isEqualTo(com.serv.common.AgeDisplay.REAL);
        assertThat(after.getChosenAge()).isNull();
    }

    @Test
    @DisplayName("Refused with a reason: images kept, the advertiser sees the reason and may send again; every sending is kept")
    void refuse() throws Exception {
        Worker w = uncertified("luna@venus.test");
        Admin admin = createAdmin("mod@venus.test");
        send(w).andExpect(status().isOk());
        JsonNode item = queue(admin).get(0);
        long id = item.get("id").asLong();

        String minor = LocalDate.now().minusYears(17).toString();
        decide(admin, id, "{\"approved\":true,\"documentBirthdate\":\"" + minor + "\"}").andExpect(status().isBadRequest());
        decide(admin, id, "{\"approved\":true}").andExpect(status().isBadRequest());
        decide(admin, id, "{\"approved\":false}").andExpect(status().isBadRequest());
        assertThat(reload(w).isAgeCertified()).isFalse();

        decide(admin, id, "{\"approved\":false,\"comment\":\"The document is blurry\"}").andExpect(status().isNoContent());
        decide(admin, id, "{\"approved\":false,\"comment\":\"again\"}").andExpect(status().isConflict());
        assertThat(privateFile(item.get("documentUrl").asString())).exists();
        mvc.perform(get("/account/worker/me").header("Authorization", bearer(w)))
                .andExpect(jsonPath("$.ageVerification.status").value("REJECTED"))
                .andExpect(jsonPath("$.ageVerification.comment").value("The document is blurry"));
        mvc.perform(get("/workers/" + w.getId())).andExpect(status().isNotFound());

        send(w).andExpect(status().isOk()).andExpect(jsonPath("$.ageVerification.status").value("PENDING_APPROVAL"));
        assertThat(queue(admin)).hasSize(1);
        JsonNode history = documents(admin, w);
        assertThat(history).hasSize(2);
        assertThat(history.get(0).get("status").asString()).isEqualTo("PENDING_APPROVAL");
        assertThat(history.get(1).get("status").asString()).isEqualTo("REJECTED");
        assertThat(privateFile(history.get(1).get("selfieUrl").asString())).exists();
    }

    @Test
    @DisplayName("Revoked by an admin: no longer certified nor published; pending counts include age requests")
    void revokeAndCounts() throws Exception {
        Worker w = uncertified("luna@venus.test");
        Admin admin = createAdmin("mod@venus.test");
        send(w).andExpect(status().isOk());
        mvc.perform(get("/admin/pending-counts").header("Authorization", bearer(admin)))
                .andExpect(jsonPath("$.ageCertifications").value(1));
        approve(admin, w);

        String revoke = "{\"workerId\":\"" + w.getId() + "\",\"reason\":\"Forged document\"}";
        mvc.perform(post("/admin/age-verifications/revoke").header("Authorization", bearer(admin))
                .contentType(MediaType.APPLICATION_JSON).content(revoke)).andExpect(status().isNoContent());
        assertThat(reload(w).isAgeCertified()).isFalse();
        assertThat(reload(w).getAgeCertifiedBirthdate()).isNull();
        mvc.perform(post("/admin/age-verifications/revoke").header("Authorization", bearer(admin))
                .contentType(MediaType.APPLICATION_JSON).content(revoke)).andExpect(status().isConflict());
        mvc.perform(get("/workers/" + w.getId())).andExpect(status().isNotFound());
        assertThat(documents(admin, w)).hasSize(1);
        // A new request is possible after a revocation
        send(w).andExpect(status().isOk());
    }

    @Test
    @DisplayName("The photo certification review shows the selfie of the certified age as reference")
    void referenceForPhotoCertification() throws Exception {
        Worker w = uncertified("luna@venus.test");
        Admin admin = createAdmin("mod@venus.test");
        send(w).andExpect(status().isOk());
        String selfieUrl = queue(admin).get(0).get("selfieUrl").asString();
        approve(admin, w);

        mvc.perform(get("/account/worker/request-certification").header("Authorization", bearer(w))).andExpect(status().isOk());
        mvc.perform(multipart("/account/worker/certification-photo")
                .file(new MockMultipartFile("file", "code.jpg", "image/jpeg", TestImages.jpeg(300, 300)))
                .header("Authorization", bearer(w))).andExpect(status().isOk());
        mvc.perform(get("/admin/certification-requests").header("Authorization", bearer(admin)))
                .andExpect(jsonPath("$[0].ageReferenceUrl").value(selfieUrl));
    }

    @Test
    @DisplayName("Invalid input: a missing image, not an image, bad decision bodies, unknown request; an admin without Moderation is refused")
    void invalid() throws Exception {
        Worker w = uncertified("luna@venus.test");
        mvc.perform(multipart("/account/worker/age-verification")
                .file(new MockMultipartFile("document", "id.jpg", "image/jpeg", TestImages.jpeg(100, 100)))
                .file(new MockMultipartFile("selfie", "me.jpg", "image/jpeg", TestImages.jpeg(100, 100)))
                .header("Authorization", bearer(w))).andExpect(status().isBadRequest());
        mvc.perform(multipart("/account/worker/age-verification")
                .file(new MockMultipartFile("document", "id.jpg", "image/jpeg", TestImages.jpeg(100, 100)))
                .file(new MockMultipartFile("documentBack", "back.jpg", "image/jpeg", TestImages.jpeg(100, 100)))
                .file(new MockMultipartFile("selfie", "me.jpg", "image/jpeg", TestImages.htmlPayload()))
                .header("Authorization", bearer(w))).andExpect(status().isBadRequest());
        // The images saved before the bad one are removed
        Path ageDir = PRIVATE_MEDIA_DIR.resolve(w.getId().toString()).resolve("age");
        assertThat(Files.exists(ageDir) && Files.list(ageDir).findAny().isPresent()).isFalse();
        assertThat(documentRepository.count()).isZero();

        Admin admin = createAdmin("mod@venus.test");
        decide(admin, 999999, "{\"approved\":false,\"comment\":\"x\"}").andExpect(status().isNotFound());
        send(w).andExpect(status().isOk());
        long id = queue(admin).get(0).get("id").asLong();
        for (String body : new String[]{"{}", "{\"approved\":true,\"documentBirthdate\":\"not-a-date\"}",
                "{\"approved\":true,\"documentBirthdate\":\"2999-01-01\"}",
                "{\"approved\":false,\"comment\":\"" + "x".repeat(1001) + "\"}"}) {
            decide(admin, id, body).andExpect(status().isBadRequest());
        }
        mvc.perform(post("/admin/age-verifications/revoke").header("Authorization", bearer(admin))
                .contentType(MediaType.APPLICATION_JSON).content("{\"workerId\":\"" + w.getId() + "\",\"reason\":\"\"}"))
                .andExpect(status().isBadRequest());
        // Path traversal on the private images
        mvc.perform(get("/admin/age-documents/" + w.getId() + "/..%2F..%2Fsecret.jpg").header("Authorization", bearer(admin)))
                .andExpect(status().is4xxClientError());
        mvc.perform(get("/admin/workers/" + java.util.UUID.randomUUID() + "/identity-documents").header("Authorization", bearer(admin)))
                .andExpect(status().isNotFound());
        mvc.perform(get("/admin/workers/not-a-uuid/identity-documents").header("Authorization", bearer(admin)))
                .andExpect(status().isBadRequest());

        Admin noModeration = createAdmin("staff@venus.test", AdminRight.STAFF);
        mvc.perform(get("/admin/age-verifications").header("Authorization", bearer(noModeration)))
                .andExpect(status().isForbidden());
        mvc.perform(get("/admin/workers/" + w.getId() + "/identity-documents").header("Authorization", bearer(noModeration)))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("Closing an advertiser: profile and media erased, login refused, identity documents kept 10 years then deleted")
    void closure() throws Exception {
        Worker w = uncertified("luna@venus.test");
        Admin admin = createAdmin("mod@venus.test");
        send(w).andExpect(status().isOk());
        String frontUrl = queue(admin).get(0).get("documentUrl").asString();
        approve(admin, w);
        String token = bearer(w);

        mvc.perform(delete("/admin/users/" + w.getId()).header("Authorization", bearer(admin)))
                .andExpect(status().is2xxSuccessful());
        Worker closed = reload(w);
        assertThat(closed.isClosed()).isTrue();
        assertThat(closed.getDescription()).isNull();
        assertThat(closed.getPhone()).isNull();
        Integer photos = tx.execute(t -> workerRepository.findById(w.getId()).orElseThrow().getPhotos().size());
        assertThat(photos).isZero();
        assertThat(closed.getEmail().getValue()).isEqualTo("luna@venus.test");
        assertThat(Files.exists(MEDIA_DIR.resolve(w.getId().toString()))).isFalse();
        assertThat(privateFile(frontUrl)).exists();
        assertThat(documents(admin, w)).hasSize(1);
        mvc.perform(get(frontUrl).header("Authorization", bearer(admin))).andExpect(status().isOk());

        // No login, no session, no publication, nothing more to change
        mvc.perform(get("/account/worker/me").header("Authorization", token)).andExpect(status().isUnauthorized());
        mvc.perform(post("/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"luna@venus.test\",\"password\":\"" + PASSWORD + "\"}"))
                .andExpect(status().is4xxClientError());
        mvc.perform(get("/workers/" + w.getId())).andExpect(status().isNotFound());
        mvc.perform(delete("/admin/users/" + w.getId()).header("Authorization", bearer(admin)))
                .andExpect(status().isConflict());
        mvc.perform(post("/admin/profiles/" + w.getId() + "/status").header("Authorization", bearer(admin))
                .contentType(MediaType.APPLICATION_JSON).content("{\"locked\":false}")).andExpect(status().isConflict());

        // Within the retention period nothing goes; after it, the account and its documents are deleted
        assertThat(retentionCleanup.purge(Instant.now().plus(365 * 9, ChronoUnit.DAYS))).isZero();
        assertThat(privateFile(frontUrl)).exists();
        assertThat(retentionCleanup.purge(Instant.now().plus(365 * 10 + 5, ChronoUnit.DAYS))).isEqualTo(1);
        assertThat(workerRepository.findById(w.getId())).isEmpty();
        assertThat(privateFile(frontUrl)).doesNotExist();
        assertThat(documentRepository.count()).isZero();
    }
}
