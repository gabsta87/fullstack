package com.serv.features;

import com.serv.common.AdminRight;
import com.serv.database.entities.Client;
import com.serv.database.entities.Comment;
import com.serv.database.entities.Worker;
import com.serv.support.IntegrationTest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Advertisers flag the comments of their profile; hidden until an admin restores, refuses or deletes them. */
class CommentModerationTest extends IntegrationTest {

    private Comment comment(Client author, Worker worker, String content) {
        return commentRepository.save(new Comment(author, worker, content));
    }

    private void flag(Worker worker, Comment c, String body, int expectedStatus) throws Exception {
        var request = put("/account/worker/comments/" + c.getId() + "/flag").header("Authorization", bearer(worker));
        if (body != null) request.contentType(MediaType.APPLICATION_JSON).content(body);
        mvc.perform(request).andExpect(status().is(expectedStatus));
    }

    @Test
    @DisplayName("A flagged comment leaves the public profile at once; its author, the advertiser and admins still see it, marked")
    void flaggedIsHidden() throws Exception {
        Worker w = createVisibleWorker("luna@venus.test");
        Client author = createClient("author@venus.test");
        Client other = createClient("other@venus.test");
        Comment c = comment(author, w, "Rude words");
        comment(other, w, "Lovely");

        flag(w, c, "{\"reason\":\"  Insulting  \"}", 200);
        Comment saved = commentRepository.findById(c.getId()).orElseThrow();
        assertThat(saved.isFlagged()).isTrue();
        assertThat(saved.getFlagReason()).isEqualTo("Insulting");
        assertThat(reload(w).getCommentsFlagged()).isEqualTo(1);

        mvc.perform(get("/workers/" + w.getId())).andExpect(jsonPath("$.comments.length()").value(1))
                .andExpect(jsonPath("$.comments[0].content").value("Lovely"));
        mvc.perform(get("/workers/" + w.getId()).header("Authorization", bearer(other)))
                .andExpect(jsonPath("$.comments.length()").value(1));
        for (String viewer : new String[]{bearer(author), bearer(w), bearer(createAdmin("mod@venus.test"))}) {
            mvc.perform(get("/workers/" + w.getId()).header("Authorization", viewer))
                    .andExpect(jsonPath("$.comments.length()").value(2))
                    .andExpect(jsonPath("$.comments[?(@.content == 'Rude words')].flagged").value(true));
        }

        // Idempotent: flagging again changes nothing (no second count)
        flag(w, c, null, 200);
        assertThat(reload(w).getCommentsFlagged()).isEqualTo(1);
        mvc.perform(get("/admin/pending-counts").header("Authorization", bearer(createAdmin("a@venus.test"))))
                .andExpect(jsonPath("$.comments").value(1));
    }

    @Test
    @DisplayName("Only comments of one's own profile; reason too long refused; other roles refused")
    void hostile() throws Exception {
        Worker w = createVisibleWorker("luna@venus.test");
        Worker rival = createVisibleWorker("rival@venus.test");
        Client author = createClient("author@venus.test");
        Comment onRival = comment(author, rival, "Great");

        flag(w, onRival, null, 404); // another advertiser's comment: as if it did not exist
        assertThat(commentRepository.findById(onRival.getId()).orElseThrow().isFlagged()).isFalse();
        mvc.perform(put("/account/worker/comments/999999/flag").header("Authorization", bearer(w)))
                .andExpect(status().isNotFound());

        Comment mine = comment(author, w, "Meh");
        flag(w, mine, "{\"reason\":\"" + "x".repeat(1001) + "\"}", 400);
        flag(w, mine, "{\"reason\":42}", 200); // a number is read as text by Jackson: still within limits
        mvc.perform(put("/account/worker/comments/" + mine.getId() + "/flag").header("Authorization", bearer(author)))
                .andExpect(status().isForbidden());
        mvc.perform(put("/account/worker/comments/abc/flag").header("Authorization", bearer(w)))
                .andExpect(status().is4xxClientError());
    }

    @Test
    @DisplayName("Admins list the flagged comments; restore makes it public again, counted, logged, and it cannot be flagged again until edited")
    void restore() throws Exception {
        Worker w = createVisibleWorker("luna@venus.test");
        Client author = createClient("author@venus.test");
        Comment c = comment(author, w, "Honest but critical");
        flag(w, c, "{\"reason\":\"I do not like it\"}", 200);
        String mod = bearer(createAdmin("mod@venus.test", AdminRight.MODERATION));

        mvc.perform(get("/admin/comments/flagged").header("Authorization", mod))
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].content").value("Honest but critical"))
                .andExpect(jsonPath("$[0].flagReason").value("I do not like it"))
                .andExpect(jsonPath("$[0].authorEmail").value("author@venus.test"))
                .andExpect(jsonPath("$[0].workerCommentsFlagged").value(1));

        // Without the Moderation right: refused
        mvc.perform(post("/admin/comments/" + c.getId() + "/restore")
                        .header("Authorization", bearer(createAdmin("legal@venus.test", AdminRight.LEGAL))))
                .andExpect(status().isForbidden());

        mvc.perform(post("/admin/comments/" + c.getId() + "/restore").header("Authorization", mod))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.flagged").value(false));
        mvc.perform(post("/admin/comments/" + c.getId() + "/restore").header("Authorization", mod))
                .andExpect(status().isConflict());
        assertThat(reload(w).getCommentFlagsRejected()).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM admin_audit_logs WHERE action_type = 'COMMENT_RESTORED'", Integer.class))
                .isEqualTo(1);
        mvc.perform(get("/workers/" + w.getId())).andExpect(jsonPath("$.comments.length()").value(1))
                .andExpect(jsonPath("$.comments[0].kept").value(true)); // the page greys its flag
        mvc.perform(get("/admin/comments/flagged").header("Authorization", mod)).andExpect(jsonPath("$.length()").value(0));

        // The advertiser cannot hide it again (no flag loop while the admins decide)…
        flag(w, c, null, 409);
        // …until its author changes it
        mvc.perform(post("/account/client/comment").header("Authorization", bearer(author))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"content\":\"Edited text\",\"workerId\":\"" + w.getId() + "\"}"))
                .andExpect(status().isOk());
        mvc.perform(get("/workers/" + w.getId())).andExpect(jsonPath("$.comments[0].kept").value(false));
        flag(w, c, null, 200);
    }

    @Test
    @DisplayName("Deleting a flagged comment clears it from the list; an edit by its author keeps it hidden")
    void deleteAndEdit() throws Exception {
        Worker w = createVisibleWorker("luna@venus.test");
        Client author = createClient("author@venus.test");
        Comment c = comment(author, w, "Spam");
        flag(w, c, null, 200);

        mvc.perform(post("/account/client/comment").header("Authorization", bearer(author))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"content\":\"Spam again\",\"workerId\":\"" + w.getId() + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.flagged").value(true));
        mvc.perform(get("/workers/" + w.getId())).andExpect(jsonPath("$.comments.length()").value(0));

        String mod = bearer(createAdmin("mod@venus.test"));
        mvc.perform(delete("/admin/comments/" + c.getId()).header("Authorization", mod)).andExpect(status().isOk());
        mvc.perform(get("/admin/comments/flagged").header("Authorization", mod)).andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    @DisplayName("Refused: stays hidden, leaves the queue, logged; its author can neither edit, delete nor write another one there")
    void reject() throws Exception {
        Worker w = createVisibleWorker("luna@venus.test");
        Client author = createClient("author@venus.test");
        Comment c = comment(author, w, "Insults");
        String mod = bearer(createAdmin("mod@venus.test", AdminRight.MODERATION));

        // Not flagged: nothing to refuse
        mvc.perform(post("/admin/comments/" + c.getId() + "/reject").header("Authorization", mod))
                .andExpect(status().isConflict());
        mvc.perform(post("/admin/comments/999999/reject").header("Authorization", mod))
                .andExpect(status().isNotFound());
        flag(w, c, null, 200);
        mvc.perform(post("/admin/comments/" + c.getId() + "/reject")
                        .header("Authorization", bearer(createAdmin("legal@venus.test", AdminRight.LEGAL))))
                .andExpect(status().isForbidden());

        mvc.perform(post("/admin/comments/" + c.getId() + "/reject").header("Authorization", mod))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.rejected").value(true))
                .andExpect(jsonPath("$.flagged").value(true));
        mvc.perform(post("/admin/comments/" + c.getId() + "/reject").header("Authorization", mod))
                .andExpect(status().isConflict());
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM admin_audit_logs WHERE action_type = 'COMMENT_REJECTED'", Integer.class))
                .isEqualTo(1);
        mvc.perform(get("/admin/comments/flagged").header("Authorization", mod)).andExpect(jsonPath("$.length()").value(0));
        mvc.perform(get("/admin/pending-counts").header("Authorization", mod)).andExpect(jsonPath("$.comments").value(0));
        mvc.perform(get("/workers/" + w.getId())).andExpect(jsonPath("$.comments.length()").value(0));

        // Its author still sees it, marked, but cannot change it, delete it or write a new one on this profile
        mvc.perform(get("/workers/" + w.getId()).header("Authorization", bearer(author)))
                .andExpect(jsonPath("$.comments[0].rejected").value(true));
        mvc.perform(post("/account/client/comment").header("Authorization", bearer(author))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"content\":\"Nicer words\",\"workerId\":\"" + w.getId() + "\"}"))
                .andExpect(status().isConflict());
        mvc.perform(delete("/account/client/comment/" + c.getId()).header("Authorization", bearer(author)))
                .andExpect(status().isConflict());
        Comment saved = commentRepository.findById(c.getId()).orElseThrow();
        assertThat(saved.getContent()).isEqualTo("Insults");
        assertThat(commentRepository.count()).isEqualTo(1);

        // Flagging it again changes nothing (still hidden, not back in the queue)
        flag(w, c, null, 200);
        mvc.perform(get("/admin/comments/flagged").header("Authorization", mod)).andExpect(jsonPath("$.length()").value(0));
    }
}
