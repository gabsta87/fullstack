package com.serv.features;

import tools.jackson.databind.JsonNode;
import com.serv.common.AdminRight;
import com.serv.database.entities.Admin;
import com.serv.database.entities.Worker;
import com.serv.support.IntegrationTest;
import com.serv.support.TestImages;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.ResultActions;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Age certification: identity document + selfie, reviewed by an admin, images deleted after the decision. */
class AgeCertificationTest extends IntegrationTest {

    private ResultActions send(Worker w) throws Exception {
        return mvc.perform(multipart("/account/worker/age-verification")
                .file(new MockMultipartFile("document", "id.jpg", "image/jpeg", TestImages.jpeg(400, 260)))
                .file(new MockMultipartFile("selfie", "me.png", "image/png", TestImages.png(300, 400)))
                .header("Authorization", bearer(w)));
    }

    private JsonNode queue(Admin admin) throws Exception {
        String body = mvc.perform(get("/admin/age-verifications").header("Authorization", bearer(admin)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return json.readTree(body);
    }

    private ResultActions decide(Admin admin, long id, String body) throws Exception {
        return mvc.perform(post("/admin/age-verifications/" + id + "/decision").header("Authorization", bearer(admin))
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private Path privateFile(String url) {
        // /admin/age-documents/{workerId}/{file}
        String[] parts = url.split("/");
        return PRIVATE_MEDIA_DIR.resolve(parts[3]).resolve("age").resolve(parts[4]);
    }

    @Test
    @DisplayName("Approved: images deleted, the birthdate read on the document replaces the declared one; shown on the public profile only while the profile keeps that date")
    void approve() throws Exception {
        Worker w = createVisibleWorker("luna@venus.test");
        Admin admin = createAdmin("mod@venus.test");
        send(w).andExpect(status().isOk())
                .andExpect(jsonPath("$.ageCertified").value(false))
                .andExpect(jsonPath("$.ageVerification.status").value("PENDING_APPROVAL"));

        JsonNode item = queue(admin).get(0);
        assertThat(item.get("workerId").asString()).isEqualTo(w.getId().toString());
        assertThat(item.get("profilePhotoUrls")).hasSize(1);
        assertThat(item.get("workerEmail").asString()).isEqualTo("luna@venus.test");
        String documentUrl = item.get("documentUrl").asString();
        String selfieUrl = item.get("selfieUrl").asString();
        mvc.perform(get(documentUrl).header("Authorization", bearer(admin)))
                .andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.header()
                        .string("Cache-Control", org.hamcrest.Matchers.containsString("no-store")));
        assertThat(privateFile(selfieUrl)).exists();
        // Never in the public media directory
        assertThat(Files.exists(MEDIA_DIR.resolve(w.getId().toString()).resolve("age"))).isFalse();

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
        assertThat(privateFile(documentUrl)).doesNotExist();
        assertThat(privateFile(selfieUrl)).doesNotExist();
        mvc.perform(get(documentUrl).header("Authorization", bearer(admin))).andExpect(status().isNotFound());
        assertThat(queue(admin)).isEmpty();

        mvc.perform(get("/workers/" + w.getId())).andExpect(jsonPath("$.ageCertified").value(true));
        // Already certified: nothing more to send
        send(w).andExpect(status().isConflict());

        // Another birthdate hides the certification; the certified one shows it again, without an admin
        mvc.perform(patch("/account/worker/profile").header("Authorization", bearer(w))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"birthdate\":\"1990-01-01\"}"))
                .andExpect(status().isOk());
        mvc.perform(get("/workers/" + w.getId())).andExpect(jsonPath("$.ageCertified").value(false));
        mvc.perform(get("/account/worker/me").header("Authorization", bearer(w)))
                .andExpect(jsonPath("$.ageCertified").value(false))
                .andExpect(jsonPath("$.ageCertifiedBirthdate").value("1995-04-12"));
        mvc.perform(patch("/account/worker/profile").header("Authorization", bearer(w))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"birthdate\":\"1995-04-12\"}"))
                .andExpect(status().isOk());
        mvc.perform(get("/workers/" + w.getId())).andExpect(jsonPath("$.ageCertified").value(true));
    }

    @Test
    @DisplayName("Refused with a reason: images deleted, the advertiser sees the reason and may send again; under 18 cannot be approved")
    void refuse() throws Exception {
        Worker w = createVisibleWorker("luna@venus.test");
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
        assertThat(privateFile(item.get("documentUrl").asString())).doesNotExist();
        mvc.perform(get("/account/worker/me").header("Authorization", bearer(w)))
                .andExpect(jsonPath("$.ageVerification.status").value("REJECTED"))
                .andExpect(jsonPath("$.ageVerification.comment").value("The document is blurry"));
        mvc.perform(get("/workers/" + w.getId())).andExpect(jsonPath("$.ageCertified").value(false));

        send(w).andExpect(status().isOk()).andExpect(jsonPath("$.ageVerification.status").value("PENDING_APPROVAL"));
        assertThat(queue(admin)).hasSize(1);
    }

    @Test
    @DisplayName("Revoked by an admin: no longer certified, even with the same birthdate; pending counts include age requests")
    void revokeAndCounts() throws Exception {
        Worker w = createVisibleWorker("luna@venus.test");
        Admin admin = createAdmin("mod@venus.test");
        send(w).andExpect(status().isOk());
        mvc.perform(get("/admin/pending-counts").header("Authorization", bearer(admin)))
                .andExpect(jsonPath("$.ageCertifications").value(1));
        long id = queue(admin).get(0).get("id").asLong();
        decide(admin, id, "{\"approved\":true,\"documentBirthdate\":\"1995-04-12\"}").andExpect(status().isNoContent());

        String revoke = "{\"workerId\":\"" + w.getId() + "\",\"reason\":\"Forged document\"}";
        mvc.perform(post("/admin/age-verifications/revoke").header("Authorization", bearer(admin))
                .contentType(MediaType.APPLICATION_JSON).content(revoke)).andExpect(status().isNoContent());
        assertThat(reload(w).isAgeCertified()).isFalse();
        assertThat(reload(w).getAgeCertifiedBirthdate()).isNull();
        mvc.perform(post("/admin/age-verifications/revoke").header("Authorization", bearer(admin))
                .contentType(MediaType.APPLICATION_JSON).content(revoke)).andExpect(status().isConflict());
        mvc.perform(get("/workers/" + w.getId())).andExpect(jsonPath("$.ageCertified").value(false));
        // A new request is possible after a revocation
        send(w).andExpect(status().isOk());
    }

    @Test
    @DisplayName("Invalid input: missing image, not an image, bad decision bodies, unknown request; an admin without Moderation is refused")
    void invalid() throws Exception {
        Worker w = createVisibleWorker("luna@venus.test");
        mvc.perform(multipart("/account/worker/age-verification")
                .file(new MockMultipartFile("document", "id.jpg", "image/jpeg", TestImages.jpeg(100, 100)))
                .header("Authorization", bearer(w))).andExpect(status().isBadRequest());
        mvc.perform(multipart("/account/worker/age-verification")
                .file(new MockMultipartFile("document", "id.jpg", "image/jpeg", TestImages.htmlPayload()))
                .file(new MockMultipartFile("selfie", "me.jpg", "image/jpeg", TestImages.jpeg(100, 100)))
                .header("Authorization", bearer(w))).andExpect(status().isBadRequest());
        assertThat(Files.exists(PRIVATE_MEDIA_DIR.resolve(w.getId().toString()).resolve("age"))
                && Files.list(PRIVATE_MEDIA_DIR.resolve(w.getId().toString()).resolve("age")).findAny().isPresent()).isFalse();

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

        Admin noModeration = createAdmin("staff@venus.test", AdminRight.STAFF);
        mvc.perform(get("/admin/age-verifications").header("Authorization", bearer(noModeration)))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("Deleting the advertiser deletes the request and its images")
    void deletion() throws Exception {
        Worker w = createVisibleWorker("luna@venus.test");
        Admin admin = createAdmin("mod@venus.test");
        send(w).andExpect(status().isOk());
        String documentUrl = queue(admin).get(0).get("documentUrl").asString();
        mvc.perform(delete("/admin/users/" + w.getId()).header("Authorization", bearer(admin)))
                .andExpect(status().is2xxSuccessful());
        assertThat(queue(admin)).isEmpty();
        assertThat(privateFile(documentUrl)).doesNotExist();
    }
}
