package com.serv.features;

import com.serv.database.entities.Client;
import com.serv.database.entities.GeographicZone;
import com.serv.database.entities.Worker;
import com.serv.services.CityArrivalMigration;
import com.serv.support.IntegrationTest;
import jakarta.mail.internet.MimeMessage;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** City alerts: an email to the visitors watching a zone when a public profile arrives there. */
class CityAlertTest extends IntegrationTest {

    @Autowired CityArrivalMigration migration;

    private GeographicZone zone(String name, GeographicZone parent) {
        return zoneRepository.save(new GeographicZone(name, parent));
    }

    private void watch(Client c, GeographicZone z, String language) throws Exception {
        mvc.perform(put("/account/client/city-alert").header("Authorization", bearer(c)).header("Accept-Language", language)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"zoneId\":" + z.getId() + "}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.zone.id").value(z.getId()));
    }

    /** The advertiser moves to this zone through their own profile (as the site does). */
    private void moveTo(Worker w, GeographicZone z) throws Exception {
        mvc.perform(patch("/account/worker/profile").header("Authorization", bearer(w))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"geographicZoneId\":" + z.getId() + "}"))
                .andExpect(status().isOk());
    }

    private static String recipient(MimeMessage m) {
        try {
            return m.getAllRecipients()[0].toString();
        } catch (jakarta.mail.MessagingException e) {
            throw new IllegalStateException(e);
        }
    }

    private List<MimeMessage> sent(int expected) {
        ArgumentCaptor<MimeMessage> captor = ArgumentCaptor.forClass(MimeMessage.class);
        verify(mailSender, timeout(5000).times(expected)).send(captor.capture());
        return captor.getAllValues();
    }

    @Test
    @DisplayName("Visitors watching the city or its region get one email in their language; others get nothing; once per arrival")
    void arrival() throws Exception {
        GeographicZone geneva = zone("Genève", null);
        GeographicZone plainpalais = zone("Plainpalais", geneva);
        GeographicZone lyon = zone("Lyon", null);
        Client cityWatcher = createClient("city@venus.test");
        Client regionWatcher = createClient("region@venus.test");
        Client elsewhere = createClient("lyon@venus.test");
        watch(cityWatcher, plainpalais, "fr");
        watch(regionWatcher, geneva, "en");
        watch(elsewhere, lyon, "en");
        mvc.perform(get("/account/client/city-alert").header("Authorization", bearer(cityWatcher)))
                .andExpect(jsonPath("$.zone.name").value("Plainpalais"))
                .andExpect(jsonPath("$.zone.parentId").value(geneva.getId()));

        Worker w = createVisibleWorker("luna@venus.test");
        moveTo(w, plainpalais);

        List<MimeMessage> mails = sent(2);
        assertThat(mails).extracting(m -> m.getAllRecipients()[0].toString())
                .containsExactlyInAnyOrder("city@venus.test", "region@venus.test");
        MimeMessage fr = mails.stream().filter(m -> recipient(m).startsWith("city")).findFirst().orElseThrow();
        assertThat(fr.getSubject()).isEqualTo("Nouveau profil à Plainpalais sur Venus : " + w.getUsername());

        // Another change in the same zone: nothing new
        mvc.perform(patch("/account/worker/profile").header("Authorization", bearer(w))
                .contentType(MediaType.APPLICATION_JSON).content("{\"description\":\"New text\"}")).andExpect(status().isOk());
        // Back and forth: the visitors already told about this profile are not told again (30 days)
        moveTo(w, lyon);
        moveTo(w, plainpalais);
        sent(3); // only the Lyon watcher, once
    }

    @Test
    @DisplayName("A profile that is not public is not announced; it is once it becomes public (here: unlocked by an admin)")
    void onlyPublicProfiles() throws Exception {
        GeographicZone lausanne = zone("Lausanne", null);
        Client c = createClient("client@venus.test");
        watch(c, lausanne, "en");
        Worker w = createVisibleWorker("luna@venus.test");
        w = reload(w);
        w.setLocked(true); // a locked advertiser still logs in to fix their profile, but is not public
        workerRepository.save(w);

        moveTo(w, lausanne);
        verify(mailSender, after(500).never()).send(any(MimeMessage.class));

        mvc.perform(post("/admin/profiles/" + w.getId() + "/status").header("Authorization", bearer(createAdmin("mod@venus.test")))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"locked\":false}"))
                .andExpect(status().isOk());
        sent(1);
    }

    @Test
    @DisplayName("At most 5 city alert emails per visitor per day")
    void dailyCap() throws Exception {
        GeographicZone bern = zone("Bern", null);
        Client c = createClient("client@venus.test");
        watch(c, bern, "en");
        for (int i = 0; i < 7; i++) {
            moveTo(createVisibleWorker("w" + i + "@venus.test"), bern);
        }
        sent(5);
        verify(mailSender, after(500).times(5)).send(any(MimeMessage.class));
    }

    @Test
    @DisplayName("The email link stops the alert without logging in; unknown tokens change nothing; removing it from the account works too")
    void unsubscribe() throws Exception {
        GeographicZone sion = zone("Sion", null);
        Client c = createClient("client@venus.test");
        watch(c, sion, "en");
        String token = reload(c).getAlertUnsubscribeToken();
        assertThat(token).hasSizeGreaterThan(30);

        mvc.perform(post("/auth/city-alert/unsubscribe").contentType(MediaType.APPLICATION_JSON).content("{\"token\":\"nope\"}"))
                .andExpect(status().isNoContent());
        assertThat(reload(c).getAlertZone()).isNotNull();
        mvc.perform(post("/auth/city-alert/unsubscribe").contentType(MediaType.APPLICATION_JSON).content("{\"token\":\"" + token + "\"}"))
                .andExpect(status().isNoContent());
        assertThat(reload(c).getAlertZone()).isNull();
        moveTo(createVisibleWorker("luna@venus.test"), sion);
        verify(mailSender, after(500).never()).send(any(MimeMessage.class));

        watch(c, sion, "en");
        mvc.perform(put("/account/client/city-alert").header("Authorization", bearer(c))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"zoneId\":null}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.zone").doesNotExist());
        assertThat(reload(c).getAlertZone()).isNull();
    }

    @Test
    @DisplayName("Invalid input: unknown or negative zone, too long or empty token (400); other roles refused")
    void invalid() throws Exception {
        Client c = createClient("client@venus.test");
        for (String body : new String[]{"{\"zoneId\":999999}", "{\"zoneId\":-3}", "{\"zoneId\":\"abc\"}"}) {
            mvc.perform(put("/account/client/city-alert").header("Authorization", bearer(c))
                    .contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isBadRequest());
        }
        for (String body : new String[]{"{\"token\":\"\"}", "{\"token\":\"" + "x".repeat(65) + "\"}", "{}"}) {
            mvc.perform(post("/auth/city-alert/unsubscribe").contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isBadRequest());
        }
        mvc.perform(put("/account/client/city-alert").header("Authorization", bearer(createVisibleWorker("w@venus.test")))
                .contentType(MediaType.APPLICATION_JSON).content("{\"zoneId\":null}")).andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("Deleting a zone ends the alerts on it; at startup, existing public profiles count as already announced")
    void zoneDeletionAndMigration() throws Exception {
        GeographicZone empty = zone("Empty", null);
        Client c = createClient("client@venus.test");
        watch(c, empty, "en");
        mvc.perform(delete("/admin/regions/" + empty.getId()).header("Authorization", bearer(createSuperAdmin("boss@venus.test"))))
                .andExpect(status().isOk());
        assertThat(reload(c).getAlertZone()).isNull();

        Worker w = createVisibleWorker("luna@venus.test");
        assertThat(reload(w).getAnnouncedZoneId()).isNull();
        migration.run(null);
        assertThat(reload(w).getAnnouncedZoneId()).isEqualTo(reload(w).getGeographicZone().getId());
    }
}
