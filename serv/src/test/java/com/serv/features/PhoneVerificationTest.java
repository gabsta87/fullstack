package com.serv.features;

import tools.jackson.databind.JsonNode;
import com.serv.database.entities.Worker;
import com.serv.services.sms.SmsSender;
import com.serv.support.IntegrationTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The advertiser's phone number confirmed by SMS: required to publish, a new number replaces the current one only
 * once its code is typed, limits against abuse (the site pays the SMS), numbers of Switzerland and its neighbours.
 */
@ExtendWith(OutputCaptureExtension.class)
class PhoneVerificationTest extends IntegrationTest {

    private static final String MOBILE = "+41791234567";
    private Worker worker;

    @BeforeEach
    void setUp() {
        worker = createWorker("phone@venus.test");
    }

    private ResultActions sendCode(String phone) throws Exception {
        return sendCode(worker, phone, "fr");
    }

    private ResultActions sendCode(Worker w, String phone, String language) throws Exception {
        Map<String, Object> body = new HashMap<>();
        body.put("phone", phone);
        if (language != null) body.put("language", language);
        return mvc.perform(post("/account/worker/phone/code").header("Authorization", bearer(w))
                .contentType(MediaType.APPLICATION_JSON).content(toJson(body)));
    }

    private ResultActions confirmCode(String code) throws Exception {
        return mvc.perform(post("/account/worker/phone/verify").header("Authorization", bearer(worker))
                .contentType(MediaType.APPLICATION_JSON).content(toJson(Map.of("code", code))));
    }

    /** The code of the last SMS "sent". */
    private String lastCode() throws Exception {
        ArgumentCaptor<SmsSender.SmsMessage> captor = ArgumentCaptor.forClass(SmsSender.SmsMessage.class);
        verify(smsSender, atLeastOnce()).send(captor.capture());
        Matcher m = Pattern.compile("\\b(\\d{6})\\b").matcher(captor.getValue().text());
        assertThat(m.find()).isTrue();
        return m.group(1);
    }

    private Worker fresh() {
        return workerRepository.findById(worker.getId()).orElseThrow();
    }

    /** Lets another code be asked for at once (the delay between two codes is tested on its own). */
    private void skipResendDelay() {
        jdbc.update("UPDATE workers SET phone_code_sent_at = ? WHERE id = ?",
                java.sql.Timestamp.from(java.time.Instant.now().minusSeconds(120)), worker.getId());
    }

    @Test
    @DisplayName("A code sent by SMS, in the page's language, confirms the number")
    void confirm(CapturedOutput output) throws Exception {
        sendCode("079 123 45 67").andExpect(status().isOk())
                .andExpect(jsonPath("$.pendingPhone").value(MOBILE))
                .andExpect(jsonPath("$.phoneVerified").value(false))
                .andExpect(jsonPath("$.phoneCodeExpiresAt").isNotEmpty());
        ArgumentCaptor<SmsSender.SmsMessage> captor = ArgumentCaptor.forClass(SmsSender.SmsMessage.class);
        verify(smsSender).send(captor.capture());
        assertThat(captor.getValue().to()).isEqualTo(MOBILE);
        assertThat(captor.getValue().text()).contains("code de vérification");
        String code = lastCode();
        assertThat(fresh().getPhoneCodeHash()).isNotEqualTo(code); // only a hash is stored

        confirmCode(" " + code + " ").andExpect(status().isOk())
                .andExpect(jsonPath("$.phone").value(MOBILE))
                .andExpect(jsonPath("$.phoneVerified").value(true))
                .andExpect(jsonPath("$.pendingPhone").doesNotExist());
        assertThat(fresh().isPhoneVerified()).isTrue();
        // Neither the number nor the code in the logs
        assertThat(output.getAll()).doesNotContain(MOBILE).doesNotContain(code).contains("Phone number verified for account " + worker.getId());
        // Used: the same code does not work twice
        confirmCode(code).andExpect(status().isNotFound()).andExpect(jsonPath("$.reason").value("NO_CODE"));
    }

    @Test
    @DisplayName("A new number replaces the verified one only once its code is typed")
    void changeKeepsOldNumberUntilConfirmed() throws Exception {
        sendCode(MOBILE).andExpect(status().isOk());
        confirmCode(lastCode()).andExpect(status().isOk());
        sendCode(MOBILE).andExpect(status().isConflict()).andExpect(jsonPath("$.reason").value("ALREADY_VERIFIED"));

        skipResendDelay();
        sendCode("+33612345678").andExpect(status().isOk());
        Worker w = fresh();
        assertThat(w.getPhone()).isEqualTo(MOBILE);
        assertThat(w.isPhoneVerified()).isTrue();
        assertThat(w.getPendingPhone()).isEqualTo("+33612345678");

        // Given up: the old number stays, verified
        mvc.perform(delete("/account/worker/phone/code").header("Authorization", bearer(worker))).andExpect(status().isOk())
                .andExpect(jsonPath("$.pendingPhone").doesNotExist());
        assertThat(fresh().getPhone()).isEqualTo(MOBILE);

        skipResendDelay();
        sendCode("+33612345678").andExpect(status().isOk());
        confirmCode(lastCode()).andExpect(status().isOk()).andExpect(jsonPath("$.phone").value("+33612345678"));
        assertThat(fresh().isPhoneVerified()).isTrue();
    }

    @Test
    @DisplayName("Five wrong codes end the code; an expired code is refused")
    void wrongAndExpiredCodes() throws Exception {
        sendCode(MOBILE).andExpect(status().isOk());
        String code = lastCode();
        String wrong = code.equals("000000") ? "111111" : "000000";
        confirmCode(wrong).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.reason").value("WRONG_CODE")).andExpect(jsonPath("$.attemptsLeft").value(4));
        for (int i = 0; i < 3; i++) confirmCode(wrong).andExpect(status().isBadRequest());
        confirmCode(wrong).andExpect(status().isBadRequest()).andExpect(jsonPath("$.reason").value("EXPIRED"));
        confirmCode(code).andExpect(status().isGone()).andExpect(jsonPath("$.reason").value("EXPIRED"));
        assertThat(fresh().getPhone()).isNull();

        skipResendDelay();
        sendCode(MOBILE).andExpect(status().isOk());
        String second = lastCode();
        jdbc.update("UPDATE workers SET phone_code_expires_at = ? WHERE id = ?",
                java.sql.Timestamp.from(java.time.Instant.now().minusSeconds(1)), worker.getId());
        confirmCode(second).andExpect(status().isGone()).andExpect(jsonPath("$.reason").value("EXPIRED"));
        assertThat(fresh().isPhoneVerified()).isFalse();
    }

    @Test
    @DisplayName("A minute between two codes, five codes a day per account")
    void sendingLimits() throws Exception {
        sendCode(MOBILE).andExpect(status().isOk());
        sendCode(MOBILE).andExpect(status().isTooManyRequests()).andExpect(jsonPath("$.reason").value("WAIT"));
        // Cancelling does not skip the delay
        mvc.perform(delete("/account/worker/phone/code").header("Authorization", bearer(worker))).andExpect(status().isOk());
        sendCode(MOBILE).andExpect(status().isTooManyRequests()).andExpect(jsonPath("$.reason").value("WAIT"));

        List<String> numbers = List.of("+41791234568", "+41791234569", "+41791234570", "+41791234571", "+41791234572");
        for (int i = 0; i < 4; i++) {
            skipResendDelay();
            sendCode(numbers.get(i)).andExpect(status().isOk());
        }
        skipResendDelay();
        sendCode(numbers.get(4)).andExpect(status().isTooManyRequests()).andExpect(jsonPath("$.reason").value("LIMIT"));
        verify(smsSender, times(5)).send(any());
    }

    @Test
    @DisplayName("Three codes a day per number, whatever the account")
    void perNumberLimit() throws Exception {
        for (int i = 0; i < 3; i++) {
            Worker other = createWorker("other" + i + "@venus.test");
            sendCode(other, MOBILE, "en").andExpect(status().isOk());
        }
        Worker fourth = createWorker("fourth@venus.test");
        sendCode(fourth, MOBILE, "en").andExpect(status().isTooManyRequests()).andExpect(jsonPath("$.reason").value("LIMIT"));
    }

    @ParameterizedTest
    @CsvSource({
            "+34612345678, COUNTRY",           // Spanish mobile: not a neighbouring country
            "+447911123456, COUNTRY",          // British mobile
            "+41441234567, NOT_MOBILE",        // Zurich landline: no SMS
            "015123456789, NOT_INTERNATIONAL", // no prefix and not Swiss: country unknown
    })
    @DisplayName("Only mobile numbers of Switzerland and its neighbours can receive a code")
    void refusedNumbers(String phone, String reason) throws Exception {
        sendCode(phone).andExpect(status().isUnprocessableContent()).andExpect(jsonPath("$.reason").value(reason));
        verifyNoInteractions(smsSender);
    }

    @ParameterizedTest
    @ValueSource(strings = {"+33612345678", "+4915123456789", "+393123456789", "+43664123456", "+423660234567"})
    @DisplayName("Mobile numbers of France, Germany, Italy, Austria and Liechtenstein are accepted")
    void neighbours(String phone) throws Exception {
        sendCode(phone).andExpect(status().isOk());
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "phone", "<script>", "+99912345678", "123456789012345678901234567890123"})
    @DisplayName("Invalid numbers give 400")
    void invalidNumbers(String phone) throws Exception {
        sendCode(phone).andExpect(status().isBadRequest());
        verifyNoInteractions(smsSender);
    }

    @Test
    @DisplayName("Invalid codes and languages give 400; no code waiting gives 404")
    void invalidInputs() throws Exception {
        sendCode(worker, MOBILE, "french").andExpect(status().isBadRequest());
        sendCode(worker, MOBILE, "<b").andExpect(status().isBadRequest());
        for (String code : List.of("12345", "1234567", "abcdef", "", "12 456")) {
            confirmCode(code).andExpect(status().isBadRequest());
        }
        mvc.perform(post("/account/worker/phone/verify").header("Authorization", bearer(worker))
                .contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().isBadRequest());
        confirmCode("123456").andExpect(status().isNotFound()).andExpect(jsonPath("$.reason").value("NO_CODE"));
        // An unknown language falls back to English
        sendCode(worker, MOBILE, "xx").andExpect(status().isOk());
        ArgumentCaptor<SmsSender.SmsMessage> captor = ArgumentCaptor.forClass(SmsSender.SmsMessage.class);
        verify(smsSender).send(captor.capture());
        assertThat(captor.getValue().text()).contains("verification code");
    }

    @Test
    @DisplayName("When the provider fails, nothing waits and the page can try again")
    void providerFailure() throws Exception {
        doThrow(new SmsSender.SmsException("down", null)).when(smsSender).send(any());
        sendCode(MOBILE).andExpect(status().isServiceUnavailable()).andExpect(jsonPath("$.reason").value("NOT_SENT"));
        assertThat(fresh().getPendingPhone()).isNull();
    }

    @Test
    @DisplayName("Without a confirmed number the profile is not published")
    void requiredToPublish() throws Exception {
        Worker visible = createVisibleWorker("visible@venus.test");
        mvc.perform(get("/workers/" + visible.getId())).andExpect(status().isOk());
        jdbc.update("UPDATE workers SET phone_verified_at = NULL WHERE id = ?", visible.getId());
        List<String> issues = tx.execute(s -> {
            Worker reloaded = workerRepository.findById(visible.getId()).orElseThrow();
            assertThat(reloaded.isValid()).isFalse();
            return reloaded.profileIssues();
        });
        assertThat(issues).contains("PHONE_NOT_VERIFIED");
        mvc.perform(get("/workers/" + visible.getId())).andExpect(status().is4xxClientError());
        JsonNode gallery = json.readTree(mvc.perform(get("/workers")).andReturn().getResponse().getContentAsString());
        assertThat(gallery.toString()).doesNotContain(visible.getId().toString());
    }
}
