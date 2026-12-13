package com.serv.features;

import com.serv.database.entities.Worker;
import com.serv.support.IntegrationTest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Refresh: back to the top of the gallery, 4 times over the last 24 hours. */
class GalleryRefreshTest extends IntegrationTest {

    private int priorityOf(Worker worker) {
        return jdbc.queryForObject("SELECT gallery_position_priority FROM workers WHERE id = ?", Integer.class, worker.getId());
    }

    private void refreshedAt(Worker worker, Instant at) {
        jdbc.update("INSERT INTO worker_gallery_refreshes (worker_id, refreshed_at) VALUES (?, ?)",
                worker.getId(), Timestamp.from(at));
    }

    @Test
    @DisplayName("Each refresh puts the profile above every other one; the fifth within 24 hours is refused (429)")
    void fourPerDay() throws Exception {
        Worker me = createVisibleWorker("me@venus.test");
        Worker other = createVisibleWorker("other@venus.test");
        jdbc.update("UPDATE workers SET gallery_position_priority = 41 WHERE id = ?", other.getId());

        mvc.perform(get("/account/worker/refresh").header("Authorization", bearer(me)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.used").value(0))
                .andExpect(jsonPath("$.max").value(4))
                .andExpect(jsonPath("$.nextAvailableAt").doesNotExist());

        for (int i = 1; i <= 4; i++) {
            mvc.perform(post("/account/worker/refresh").header("Authorization", bearer(me)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.used").value(i));
        }
        assertThat(priorityOf(me)).isEqualTo(45); // 42, then above itself each time
        assertThat(priorityOf(me)).isGreaterThan(priorityOf(other));

        mvc.perform(post("/account/worker/refresh").header("Authorization", bearer(me)))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.used").value(4))
                .andExpect(jsonPath("$.nextAvailableAt").isNotEmpty());
        assertThat(priorityOf(me)).isEqualTo(45);
    }

    @Test
    @DisplayName("Sliding window: refreshes older than 24 hours no longer count, and are dropped")
    void slidingWindow() throws Exception {
        Worker me = createVisibleWorker("me@venus.test");
        Instant now = Instant.now();
        for (int i = 0; i < 3; i++) refreshedAt(me, now.minus(Duration.ofHours(25 + i)));
        refreshedAt(me, now.minus(Duration.ofHours(23)));

        mvc.perform(get("/account/worker/refresh").header("Authorization", bearer(me)))
                .andExpect(jsonPath("$.used").value(1));
        mvc.perform(post("/account/worker/refresh").header("Authorization", bearer(me)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.used").value(2));
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM worker_gallery_refreshes WHERE worker_id = ?",
                Integer.class, me.getId())).isEqualTo(2);
    }

    @Test
    @DisplayName("Only advertisers refresh; a closed account loses its refreshes")
    void othersAndDeletion() throws Exception {
        String client = bearer(createClient("c@venus.test"));
        mvc.perform(post("/account/worker/refresh").header("Authorization", client)).andExpect(status().isForbidden());

        Worker me = createVisibleWorker("me@venus.test");
        mvc.perform(post("/account/worker/refresh").header("Authorization", bearer(me))).andExpect(status().isOk());
        mvc.perform(delete("/admin/users/" + me.getId()).header("Authorization", bearer(createSuperAdmin("boss@venus.test"))))
                .andExpect(status().is2xxSuccessful());
        assertThat(workerRepository.findById(me.getId())).get().matches(Worker::isClosed);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM worker_gallery_refreshes", Integer.class)).isZero();
    }
}
