package com.serv.features;

import com.serv.common.AdminRight;
import com.serv.common.CertificationStatus;
import com.serv.database.entities.Admin;
import com.serv.database.entities.CertificationRequest;
import com.serv.database.entities.LegalText;
import com.serv.database.entities.Worker;
import com.serv.database.repositories.CertificationRequestRepository;
import com.serv.support.IntegrationTest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * An admin who leaves is deleted: what they did stays (logs, published texts, replies), but nothing of their rights
 * survives, not even when someone registers again with the same address.
 */
@DisplayName("Deleting an admin")
class AdminDeletionTest extends IntegrationTest {

    @Autowired CertificationRequestRepository certifications;

    @Test
    @DisplayName("An admin who acted on the site can be deleted; the address registered again is a plain visitor")
    void deletedThenRegisteredAgain() throws Exception {
        Admin staff = createAdmin("staff@venus.test", AdminRight.STAFF);
        Admin mod = createAdmin("mod@venus.test", AdminRight.MODERATION, AdminRight.LEGAL);
        String oldToken = bearer(mod);
        Worker worker = createWorker("worker@venus.test");

        // What the admin did: a logged action, a published legal text, a certification under review
        mvc.perform(post("/admin/profiles/" + worker.getId() + "/status").header("Authorization", oldToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"locked\":true}"))
                .andExpect(status().isOk());
        mvc.perform(post("/admin/legal").header("Authorization", oldToken).contentType(MediaType.APPLICATION_JSON)
                        .content(toJson(Map.of("key", LegalText.ADULT_NOTICE, "language", "en", "content", "New text"))))
                .andExpect(status().isOk());
        CertificationRequest review = new CertificationRequest();
        review.setWorker(reload(worker));
        review.setStatus(CertificationStatus.PENDING_APPROVAL);
        review.setLockedByAdmin(reload(mod));
        review.setCreatedAt(java.time.LocalDateTime.now());
        review.setVerificationCode("A1B2");
        Long reviewId = certifications.save(review).getId();

        mvc.perform(delete("/admin/users/" + mod.getId()).header("Authorization", bearer(staff)))
                .andExpect(status().isOk());
        assertThat(userRepository.findById(mod.getId())).isEmpty();
        // The review is released for the other admins
        assertThat(certifications.findById(reviewId).orElseThrow().getLockedByAdmin()).isNull();

        // What the admin did stays in the logs, signed with the id and name they had
        mvc.perform(get("/admin/logs").header("Authorization", bearer(staff)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.actionType == 'UPDATE_WORKER_STATUS')].adminId").value(mod.getId().toString()))
                .andExpect(jsonPath("$[?(@.actionType == 'UPDATE_WORKER_STATUS')].adminName").value(mod.getUsername() != null ? mod.getUsername() : "mod@venus.test"))
                .andExpect(jsonPath("$[?(@.actionType == 'UPDATE_WORKER_STATUS')].adminDeleted").value(true))
                .andExpect(jsonPath("$[?(@.actionType == 'DELETE_USER')].adminDeleted").value(false));

        // The tokens of the deleted account are refused
        mvc.perform(get("/admin/users").header("Authorization", oldToken)).andExpect(status().isUnauthorized());

        // Same address, new account: a visitor, without any admin right
        mvc.perform(post("/auth/register/client").contentType(MediaType.APPLICATION_JSON)
                        .content(toJson(Map.of("email", "mod@venus.test", "password", PASSWORD))))
                .andExpect(status().isOk());
        var again = userRepository.findByEmail("mod@venus.test").orElseThrow();
        assertThat(again.getId()).isNotEqualTo(mod.getId());
        assertThat(again.isAdmin()).isFalse();
        String newToken = bearer(again);
        mvc.perform(get("/admin/users").header("Authorization", newToken)).andExpect(status().isForbidden());
        mvc.perform(post("/admin/legal").header("Authorization", newToken).contentType(MediaType.APPLICATION_JSON)
                        .content(toJson(Map.of("key", LegalText.ADULT_NOTICE, "language", "en", "content", "x"))))
                .andExpect(status().isForbidden());
        // The old token does not reach the new account either (same address, other account)
        mvc.perform(get("/auth/session-check").header("Authorization", oldToken)).andExpect(status().isUnauthorized());
        mvc.perform(get("/auth/session-check").header("Authorization", newToken))
                .andExpect(status().isOk());
    }
}
