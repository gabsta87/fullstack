package com.serv.features;

import com.serv.database.entities.Client;
import com.serv.database.entities.Worker;
import com.serv.services.InactivityClockMigration;
import com.serv.support.IntegrationTest;
import jakarta.mail.internet.MimeMessage;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** A profile not refreshed for 5 days shows as unavailable until its next refresh (computed on read). */
class InactivityTest extends IntegrationTest {

    @Autowired InactivityClockMigration migration;

    private void lastRefreshed(Worker worker, Instant at) {
        jdbc.update("UPDATE workers SET last_refreshed = ? WHERE id = ?", at == null ? null : Timestamp.from(at), worker.getId());
    }

    private void refresh(Worker worker, String body, int expectedStatus) throws Exception {
        var request = post("/account/worker/refresh").header("Authorization", bearer(worker));
        if (body != null) request.contentType(MediaType.APPLICATION_JSON).content(body);
        mvc.perform(request).andExpect(status().is(expectedStatus));
    }

    @Test
    @DisplayName("A new profile starts its clock at registration; after 5 days without refresh it is unavailable, then last in the gallery")
    void unavailableAfterFiveDays() throws Exception {
        Worker active = createVisibleWorker("active@venus.test");
        Worker idle = createVisibleWorker("idle@venus.test");
        assertThat(reload(idle).getLastRefreshed()).isNotNull();
        // Higher priority, but inactive: still after the active one
        jdbc.update("UPDATE workers SET gallery_position_priority = 99 WHERE id = ?", idle.getId());
        lastRefreshed(idle, Instant.now().minus(Duration.ofDays(5)).minusSeconds(60));

        mvc.perform(get("/workers/" + idle.getId()))
                .andExpect(jsonPath("$.available").value(false))
                .andExpect(jsonPath("$.lastRefreshed").isNotEmpty());
        mvc.perform(get("/workers"))
                .andExpect(jsonPath("$[0].id").value(active.getId().toString()))
                .andExpect(jsonPath("$[0].available").value(true))
                .andExpect(jsonPath("$[1].id").value(idle.getId().toString()))
                .andExpect(jsonPath("$[1].available").value(false));
        // Their own profile keeps their choice, and says since when it is inactive
        mvc.perform(get("/account/worker/me").header("Authorization", bearer(idle)))
                .andExpect(jsonPath("$.available").value(true))
                .andExpect(jsonPath("$.inactiveFrom").isNotEmpty());

        // Just under 5 days: still available
        lastRefreshed(idle, Instant.now().minus(Duration.ofDays(5)).plusSeconds(60));
        mvc.perform(get("/workers/" + idle.getId())).andExpect(jsonPath("$.available").value(true));
    }

    @Test
    @DisplayName("Filters on services and languages still work with the new gallery order")
    void filtersStillWork() throws Exception {
        Worker w = createVisibleWorker("luna@venus.test");
        String service = reload(w).getServices().getFirst().getName();
        createVisibleWorker("mira@venus.test");
        mvc.perform(get("/workers").param("services", service))
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(w.getId().toString()));
        mvc.perform(get("/workers").param("languages", "FR")).andExpect(status().isOk());
    }

    @Test
    @DisplayName("The refresh brings an inactive profile back and tells the visitors waiting for it")
    void refreshBringsItBack() throws Exception {
        Client c = createClient("client@venus.test");
        Worker w = createVisibleWorker("luna@venus.test");
        lastRefreshed(w, Instant.now().minus(Duration.ofDays(6)));

        mvc.perform(put("/account/client/availability-alerts/" + w.getId()).header("Authorization", bearer(c)))
                .andExpect(status().isNoContent());

        // Switching "online" does not bring it back: only a refresh does (and no email)
        mvc.perform(patch("/account/worker/availability").header("Authorization", bearer(w))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"available\":true}"))
                .andExpect(status().isOk());
        verify(mailSender, after(300).never()).send(any(MimeMessage.class));

        refresh(w, null, 200);
        mvc.perform(get("/workers/" + w.getId())).andExpect(jsonPath("$.available").value(true));
        verify(mailSender, timeout(5000)).send(any(MimeMessage.class));
    }

    @Test
    @DisplayName("The refresh carries the card's short message: saved, removed when blank, too long refused, kept when refused")
    void shortMessage() throws Exception {
        Worker w = createVisibleWorker("luna@venus.test");

        refresh(w, "{\"shortDescription\":\"  Ce soir 🔥🇧🇷  \"}", 200);
        assertThat(reload(w).getShortDescription()).isEqualTo("Ce soir 🔥🇧🇷");

        refresh(w, "{}", 200); // no message: unchanged
        assertThat(reload(w).getShortDescription()).isEqualTo("Ce soir 🔥🇧🇷");

        refresh(w, "{\"shortDescription\":\"" + "x".repeat(46) + "\"}", 400);
        refresh(w, "{\"shortDescription\":\"   \"}", 200);
        assertThat(reload(w).getShortDescription()).isNull();

        refresh(w, "{\"shortDescription\":\"Quatre\"}", 200); // 4th of the day
        refresh(w, "{\"shortDescription\":\"Cinq\"}", 429);
        assertThat(reload(w).getShortDescription()).isEqualTo("Quatre");
    }

    @Test
    @DisplayName("At startup, profiles never refreshed get a full period from now")
    void migration() throws Exception {
        Worker w = createVisibleWorker("luna@venus.test");
        lastRefreshed(w, null);
        migration.run(null);
        assertThat(reload(w).getLastRefreshed()).isAfter(Instant.now().minusSeconds(60));
        assertThat(reload(w).isAvailableNow()).isTrue();
    }
}
