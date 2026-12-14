package com.serv.features;

import com.serv.common.PresenceCalendar;
import com.serv.database.entities.GeographicZone;
import com.serv.database.entities.Worker;
import com.serv.support.IntegrationTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.JsonNode;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The advertisers' presence calendar: a forecast of the days they expect to be in a city, shown on the profile;
 * during a stay, the gallery shows them in the stay's city.
 */
class PresenceCalendarTest extends IntegrationTest {

    @org.springframework.beans.factory.annotation.Autowired
    private com.serv.services.UserCleanupService userCleanupService;

    private Worker worker;
    private GeographicZone lausanne;
    private final LocalDate today = PresenceCalendar.today();

    @BeforeEach
    void setUp() {
        worker = createVisibleWorker("presence@venus.test");
        GeographicZone vaud = zoneRepository.save(new GeographicZone("Vaud-" + UUID.randomUUID(), null));
        lausanne = zoneRepository.save(new GeographicZone("Lausanne-" + UUID.randomUUID(), vaud));
    }

    private static Map<String, Object> stay(LocalDate start, LocalDate end, Integer zoneId) {
        return Map.of("start", start.toString(), "end", end.toString(), "zoneId", zoneId);
    }

    private ResultActions save(Worker w, List<?> periods) throws Exception {
        return mvc.perform(put("/account/worker/presence").header("Authorization", bearer(w))
                .contentType(MediaType.APPLICATION_JSON).content(toJson(Map.of("periods", periods))));
    }

    private ResultActions saveRaw(String body) throws Exception {
        return mvc.perform(put("/account/worker/presence").header("Authorization", bearer(worker))
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private int homeZone() {
        return reload(worker).getGeographicZone().getId();
    }

    private JsonNode publicProfile() throws Exception {
        return json.readTree(mvc.perform(get("/workers/" + worker.getId())).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString());
    }

    private List<String> galleryIds(Integer zoneId) throws Exception {
        String url = zoneId == null ? "/workers" : "/workers?zoneId=" + zoneId;
        JsonNode gallery = json.readTree(mvc.perform(get(url)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString());
        List<String> ids = new ArrayList<>();
        gallery.forEach(w -> ids.add(w.get("id").asString()));
        return ids;
    }

    @Test
    @DisplayName("Without a calendar nothing is shown; saved stays are shown on the profile, in order, and can be cleared")
    void savedAndShown() throws Exception {
        assertThat(publicProfile().get("presence").isEmpty()).isTrue();

        save(worker, List.of(
                stay(today.plusDays(10), today.plusDays(12), lausanne.getId()),
                stay(today, today.plusDays(4), homeZone())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].start").value(today.toString()))
                .andExpect(jsonPath("$[1].zoneName").value(lausanne.getName()));

        JsonNode presence = publicProfile().get("presence");
        assertThat(presence.size()).isEqualTo(2);
        assertThat(presence.get(0).get("end").asString()).isEqualTo(today.plusDays(4).toString());
        mvc.perform(get("/account/worker/me").header("Authorization", bearer(worker)))
                .andExpect(jsonPath("$.presence.length()").value(2));

        save(worker, List.of()).andExpect(status().isOk());
        assertThat(publicProfile().get("presence").isEmpty()).isTrue();
    }

    @Test
    @DisplayName("Past stays are dropped, a stay under way is kept from today, and past days are never shown")
    void pastDays() throws Exception {
        save(worker, List.of(
                stay(today.minusDays(9), today.minusDays(5), homeZone()),
                stay(today.minusDays(3), today.plusDays(2), homeZone())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].start").value(today.toString()));

        // A stay that ended since it was saved is no longer shown (nothing is scheduled to remove it)
        jdbc.update("UPDATE worker_presence_periods SET start_date = ?, end_date = ? WHERE worker_id = ?",
                today.minusDays(4), today.minusDays(1), worker.getId());
        assertThat(publicProfile().get("presence").isEmpty()).isTrue();
    }

    @Test
    @DisplayName("During a stay, the profile and the gallery show the advertiser in the stay's city, not in the profile's zone")
    void shownInTheCityOfTheStay() throws Exception {
        int home = homeZone();
        int vaud = lausanne.getParent().getId();
        assertThat(galleryIds(home)).contains(worker.getId().toString());
        assertThat(galleryIds(lausanne.getId())).doesNotContain(worker.getId().toString());

        // A stay to come changes nothing yet
        save(worker, List.of(stay(today.plusDays(1), today.plusDays(3), lausanne.getId()))).andExpect(status().isOk());
        assertThat(galleryIds(home)).contains(worker.getId().toString());
        assertThat(galleryIds(lausanne.getId())).doesNotContain(worker.getId().toString());

        // Under way: in Lausanne (and its region), no longer in the profile's zone
        save(worker, List.of(stay(today, today.plusDays(3), lausanne.getId()))).andExpect(status().isOk());
        assertThat(galleryIds(lausanne.getId())).contains(worker.getId().toString());
        assertThat(galleryIds(vaud)).contains(worker.getId().toString());
        assertThat(galleryIds(home)).doesNotContain(worker.getId().toString());
        assertThat(galleryIds(null)).contains(worker.getId().toString());
        assertThat(publicProfile().get("geographicZone").get("name").asString()).isEqualTo(lausanne.getName());
        JsonNode card = json.readTree(mvc.perform(get("/workers?zoneId=" + lausanne.getId()))
                .andReturn().getResponse().getContentAsString()).get(0);
        assertThat(card.get("geographicZone").get("name").asString()).isEqualTo(lausanne.getName());

        // A stay in the profile's own zone keeps it there
        save(worker, List.of(stay(today, today, home))).andExpect(status().isOk());
        assertThat(galleryIds(home)).contains(worker.getId().toString());
        assertThat(galleryIds(lausanne.getId())).doesNotContain(worker.getId().toString());
    }

    @Test
    @DisplayName("Invalid calendars are refused with 400 and leave the saved one untouched")
    void invalid() throws Exception {
        save(worker, List.of(stay(today, today.plusDays(1), homeZone()))).andExpect(status().isOk());
        int home = homeZone();

        save(worker, List.of(stay(today.plusDays(3), today.plusDays(1), home))).andExpect(status().isBadRequest());
        save(worker, List.of(stay(today, today.plusDays(PresenceCalendar.HORIZON_DAYS + 1), home))).andExpect(status().isBadRequest());
        save(worker, List.of(stay(today, today.plusDays(5), home), stay(today.plusDays(5), today.plusDays(6), home)))
                .andExpect(status().isBadRequest());
        save(worker, List.of(stay(today, today.plusDays(1), 999_999))).andExpect(status().isBadRequest());
        List<Map<String, Object>> tooMany = new ArrayList<>();
        for (int i = 0; i <= PresenceCalendar.PERIODS_MAX; i++) tooMany.add(stay(today.plusDays(2L * i), today.plusDays(2L * i), home));
        save(worker, tooMany).andExpect(status().isBadRequest());

        saveRaw("{\"periods\":[{\"start\":\"2026-02-30\",\"end\":\"2026-03-01\",\"zoneId\":" + home + "}]}").andExpect(status().isBadRequest());
        saveRaw("{\"periods\":[{\"start\":\"tomorrow\",\"end\":\"2026-03-01\",\"zoneId\":" + home + "}]}").andExpect(status().isBadRequest());
        saveRaw("{\"periods\":[{\"start\":\"" + today + "\",\"end\":\"" + today + "\"}]}").andExpect(status().isBadRequest());
        saveRaw("{\"periods\":[null]}").andExpect(status().isBadRequest());
        saveRaw("{}").andExpect(status().isBadRequest());
        saveRaw("{\"periods\":\"x\"}").andExpect(status().isBadRequest());

        assertThat(publicProfile().get("presence").size()).isEqualTo(1);
    }

    @Test
    @DisplayName("Each advertiser saves only their own calendar; closing the account erases it; deleting a zone removes its stays")
    void ownCalendarAndCleanup() throws Exception {
        Worker other = createVisibleWorker("other-presence@venus.test");
        save(other, List.of(stay(today, today.plusDays(2), lausanne.getId()))).andExpect(status().isOk());
        assertThat(publicProfile().get("presence").isEmpty()).isTrue();

        save(worker, List.of(stay(today, today.plusDays(2), lausanne.getId()))).andExpect(status().isOk());
        var admin = createAdmin("zones@venus.test", com.serv.common.AdminRight.SITE);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM worker_presence_periods", Integer.class)).isEqualTo(2);
        mvc.perform(delete("/admin/regions/" + lausanne.getParent().getId()).header("Authorization", bearer(admin)))
                .andExpect(status().isOk());
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM worker_presence_periods", Integer.class)).isZero();

        save(worker, List.of(stay(today, today.plusDays(2), homeZone()))).andExpect(status().isOk());
        tx.executeWithoutResult(t -> userCleanupService.closeWorker(workerRepository.findById(worker.getId()).orElseThrow()));
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM worker_presence_periods WHERE worker_id = ?", Integer.class, worker.getId())).isZero();
    }
}
