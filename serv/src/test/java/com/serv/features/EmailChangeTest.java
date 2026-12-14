package com.serv.features;

import com.serv.controllers.AccountController;
import com.serv.database.entities.Client;
import com.serv.database.entities.Worker;
import com.serv.support.IntegrationTest;
import jakarta.mail.BodyPart;
import jakarta.mail.Multipart;
import jakarta.mail.Part;
import jakarta.mail.internet.MimeMessage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Changing the email address like the phone number: a code goes to the new address, which replaces the current one
 * only once the code is typed; the current password is needed; the previous address is told.
 */
@ExtendWith(OutputCaptureExtension.class)
class EmailChangeTest extends IntegrationTest {

    private Client client;

    @BeforeEach
    void setUp() {
        client = createClient("client@venus.test");
    }

    private ResultActions sendCode(String email, String password) throws Exception {
        return mvc.perform(post("/account/email/code").header("Authorization", bearer(reload(client)))
                .header("Accept-Language", "fr")
                .contentType(MediaType.APPLICATION_JSON).content(toJson(Map.of("email", email, "oldPassword", password))));
    }

    private ResultActions confirm(String code) throws Exception {
        return mvc.perform(post("/account/email/verify").header("Authorization", bearer(reload(client)))
                .contentType(MediaType.APPLICATION_JSON).content(toJson(Map.of("code", code))));
    }

    /** The last email sent: recipient, subject and text. */
    private List<MimeMessage> sentMails() {
        ArgumentCaptor<MimeMessage> captor = ArgumentCaptor.forClass(MimeMessage.class);
        verify(mailSender, atLeastOnce()).send(captor.capture());
        return captor.getAllValues();
    }

    private static String textOf(Part part) throws Exception {
        Object content = part.getContent();
        if (content instanceof String s) return s;
        if (content instanceof Multipart multipart) {
            StringBuilder text = new StringBuilder();
            for (int i = 0; i < multipart.getCount(); i++) {
                BodyPart body = multipart.getBodyPart(i);
                text.append(textOf(body));
            }
            return text.toString();
        }
        return "";
    }

    private String lastCode() throws Exception {
        List<MimeMessage> mails = sentMails();
        Matcher m = Pattern.compile(">(\\d{6})<").matcher(textOf(mails.getLast()));
        assertThat(m.find()).isTrue();
        return m.group(1);
    }

    private void skipResendDelay() {
        jdbc.update("UPDATE users SET email_code_sent_at = ? WHERE id = ?",
                java.sql.Timestamp.from(Instant.now().minusSeconds(120)), client.getId());
    }

    @Test
    @DisplayName("The code goes to the new address; the address changes once it is typed and the old one is told")
    void changedWithCode(CapturedOutput output) throws Exception {
        sendCode("New@Venus.test", PASSWORD).andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value("client@venus.test"))
                .andExpect(jsonPath("$.pendingEmail").value("new@venus.test"))
                .andExpect(jsonPath("$.codeExpiresAt").isNotEmpty());
        MimeMessage mail = sentMails().getLast();
        assertThat(mail.getAllRecipients()[0].toString()).isEqualTo("new@venus.test");
        assertThat(mail.getSubject()).contains("nouvelle adresse e-mail");
        String code = lastCode();
        // Until then nothing changes: the account still signs in with its current address
        assertThat(reload(client).getEmail().getValue()).isEqualTo("client@venus.test");
        assertThat(reload(client).getEmailCodeHash()).isNotEqualTo(code);
        mvc.perform(get("/account/email").header("Authorization", bearer(reload(client)))).andExpect(status().isOk())
                .andExpect(jsonPath("$.pendingEmail").value("new@venus.test"));

        String oldToken = bearer(reload(client));
        clearInvocations(mailSender);
        String newToken = confirm(" " + code + " ").andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value("new@venus.test"))
                .andExpect(jsonPath("$.pendingEmail").doesNotExist())
                .andReturn().getResponse().getHeader(AccountController.NEW_TOKEN_HEADER);
        assertThat(newToken).isNotBlank();
        assertThat(reload(client).getEmail().getValue()).isEqualTo("new@venus.test");
        assertThat(reload(client).isLocked()).isFalse();
        // The previous address is told; other sessions are closed, the new token works
        assertThat(sentMails().getLast().getAllRecipients()[0].toString()).isEqualTo("client@venus.test");
        mvc.perform(get("/account/email").header("Authorization", oldToken)).andExpect(status().isUnauthorized());
        mvc.perform(get("/account/email").header("Authorization", "Bearer " + newToken)).andExpect(status().isOk());
        // Used: the same code does not work twice
        confirm(code).andExpect(status().isNotFound()).andExpect(jsonPath("$.reason").value("NO_CODE"));
        // Neither the code nor an address in the logs
        assertThat(output.getAll()).doesNotContain(code).doesNotContain("new@venus.test")
                .contains("Email changed for account " + client.getId());
    }

    @Test
    @DisplayName("Asking for a code needs the right password and a valid, free, different address")
    void refusals() throws Exception {
        createClient("taken@venus.test");
        sendCode("new@venus.test", "wrong").andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.reason").value("WRONG_PASSWORD"));
        sendCode("not-an-email", PASSWORD).andExpect(status().isBadRequest()).andExpect(jsonPath("$.reason").value("INVALID"));
        sendCode("TAKEN@venus.test", PASSWORD).andExpect(status().isConflict()).andExpect(jsonPath("$.reason").value("TAKEN"));
        sendCode("Client@venus.test", PASSWORD).andExpect(status().isConflict()).andExpect(jsonPath("$.reason").value("SAME"));
        sendCode("a".repeat(250) + "@venus.test", PASSWORD).andExpect(status().isBadRequest());
        mvc.perform(post("/account/email/code").header("Authorization", bearer(client))
                .contentType(MediaType.APPLICATION_JSON).content(toJson(Map.of("email", "new@venus.test"))))
                .andExpect(status().isBadRequest());
        confirm("12345").andExpect(status().isBadRequest());
        confirm("123456").andExpect(status().isNotFound()).andExpect(jsonPath("$.reason").value("NO_CODE"));
        verifyNoInteractions(mailSender);
        assertThat(reload(client).getPendingEmail()).isNull();
        // The old way (address in PATCH /account/data) is refused
        mvc.perform(patch("/account/data").header("Authorization", bearer(client)).contentType(MediaType.APPLICATION_JSON)
                .content(toJson(Map.of("email", "new@venus.test", "oldPassword", PASSWORD)))).andExpect(status().isBadRequest());
        assertThat(reload(client).getEmail().getValue()).isEqualTo("client@venus.test");
    }

    @Test
    @DisplayName("Five wrong codes end the code; a minute between two codes; five codes a day")
    void limits() throws Exception {
        sendCode("new@venus.test", PASSWORD).andExpect(status().isOk());
        String code = lastCode();
        String wrong = code.equals("000000") ? "111111" : "000000";
        for (int left = 4; left >= 1; left--) {
            confirm(wrong).andExpect(status().isBadRequest()).andExpect(jsonPath("$.attemptsLeft").value(left));
        }
        confirm(wrong).andExpect(status().isBadRequest()).andExpect(jsonPath("$.reason").value("EXPIRED"));
        confirm(code).andExpect(status().isGone()).andExpect(jsonPath("$.reason").value("EXPIRED"));
        assertThat(reload(client).getEmail().getValue()).isEqualTo("client@venus.test");

        sendCode("new@venus.test", PASSWORD).andExpect(status().isTooManyRequests()).andExpect(jsonPath("$.reason").value("WAIT"));
        // Cancelling keeps the delay
        mvc.perform(delete("/account/email/code").header("Authorization", bearer(client))).andExpect(status().isOk())
                .andExpect(jsonPath("$.pendingEmail").doesNotExist());
        sendCode("new@venus.test", PASSWORD).andExpect(status().isTooManyRequests());
        for (int i = 2; i <= 5; i++) {
            skipResendDelay();
            sendCode("new" + i + "@venus.test", PASSWORD).andExpect(status().isOk());
        }
        skipResendDelay();
        sendCode("new6@venus.test", PASSWORD).andExpect(status().isTooManyRequests()).andExpect(jsonPath("$.reason").value("LIMIT"));
    }

    @Test
    @DisplayName("An address taken meanwhile is refused at confirmation; each account has its own pending change")
    void takenMeanwhileAndOwnAccount() throws Exception {
        sendCode("new@venus.test", PASSWORD).andExpect(status().isOk());
        String code = lastCode();
        Worker other = createWorker("other@venus.test");
        // Another account cannot confirm or cancel this change
        mvc.perform(post("/account/email/verify").header("Authorization", bearer(other)).contentType(MediaType.APPLICATION_JSON)
                .content(toJson(Map.of("code", code)))).andExpect(status().isNotFound());
        mvc.perform(delete("/account/email/code").header("Authorization", bearer(other))).andExpect(status().isOk());
        assertThat(reload(client).getPendingEmail()).isEqualTo("new@venus.test");

        createClient("new@venus.test");
        confirm(code).andExpect(status().isConflict()).andExpect(jsonPath("$.reason").value("TAKEN"));
        assertThat(reload(client).getEmail().getValue()).isEqualTo("client@venus.test");
        assertThat(reload(client).getPendingEmail()).isNull();
    }
}
