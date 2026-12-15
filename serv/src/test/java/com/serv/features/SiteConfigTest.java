package com.serv.features;

import com.serv.common.AdminRight;
import com.serv.common.SettingKey;
import com.serv.database.entities.Admin;
import com.serv.database.entities.Email;
import com.serv.requests.Register;
import com.serv.services.MailService;
import com.serv.services.SettingsService;
import com.serv.services.config.MailServer;
import com.serv.services.config.SiteConfigService;
import com.serv.services.config.SmsAccount;
import com.serv.services.config.SmtpClientFactory;
import com.serv.services.sms.AspsmsClient;
import com.serv.support.IntegrationTest;
import jakarta.mail.AuthenticationFailedException;
import jakarta.mail.MessagingException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.MediaType;
import org.springframework.mail.MailSendException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Mail server, SMS provider and contact settings changed from the dashboard (no real server is ever called). */
@ExtendWith(OutputCaptureExtension.class)
class SiteConfigTest extends IntegrationTest {

    private static final String SECRET = "Smtp-Pass-77";

    @MockitoBean SmtpClientFactory smtpClients;
    @MockitoBean AspsmsClient aspsms;
    @Autowired SiteConfigService config;
    @Autowired SettingsService settings;
    @Autowired MailService mailService;

    private final JavaMailSenderImpl smtp = mock(JavaMailSenderImpl.class);
    private Admin admin;

    @BeforeEach
    void setUp() {
        when(smtpClients.create(any())).thenReturn(smtp);
        admin = createAdmin("site@venus.test", AdminRight.SITE);
    }

    private static Map<String, String> mail(String... changes) {
        Map<String, String> values = new HashMap<>(Map.of("MAIL_HOST", "smtp.provider.com", "MAIL_PORT", "587",
                "MAIL_SECURITY", "STARTTLS", "MAIL_USERNAME", "venus", "MAIL_PASSWORD", SECRET,
                "MAIL_SENDER", "no-reply@provider.com"));
        for (int i = 0; i < changes.length; i += 2) values.put(changes[i], changes[i + 1]);
        return values;
    }

    private static Map<String, String> sms(String provider, String userkey, String password) {
        return Map.of("SMS_PROVIDER", provider, "SMS_SENDER", "Venus", "ASPSMS_USERKEY", userkey, "ASPSMS_PASSWORD", password);
    }

    private ResultActions call(MockHttpServletRequestBuilder request, Map<String, String> values) throws Exception {
        return mvc.perform(request.header("Authorization", bearer(admin)).contentType(MediaType.APPLICATION_JSON)
                .content(toJson(Map.of("values", values))));
    }

    private ResultActions save(String group, Map<String, String> values) throws Exception {
        return call(put("/admin/config/" + group), values);
    }

    @Test
    @DisplayName("Only the SITE right opens the configuration, reading included")
    void rights() throws Exception {
        Admin moderator = createAdmin("mod@venus.test", AdminRight.MODERATION, AdminRight.STAFF, AdminRight.LEGAL);
        mvc.perform(get("/admin/config").header("Authorization", bearer(moderator))).andExpect(status().isForbidden());
        mvc.perform(get("/admin/config").header("Authorization", bearer(admin))).andExpect(status().isOk())
                .andExpect(jsonPath("$.passwordRequired").value(false))
                .andExpect(jsonPath("$.groups.length()").value(3))
                .andExpect(jsonPath("$.groups[0].custom").value(false));
    }

    @Test
    @DisplayName("Saved mail server: signed in to first, password encrypted, never sent back, logged or audited")
    void savesMail(CapturedOutput output) throws Exception {
        save("MAIL", mail()).andExpect(status().isOk())
                .andExpect(jsonPath("$.groups[0].custom").value(true))
                .andExpect(jsonPath("$.groups[0].values.MAIL_HOST").value("smtp.provider.com"))
                .andExpect(jsonPath("$.groups[0].secrets.MAIL_PASSWORD").value(true))
                .andExpect(content().string(not(containsString(SECRET))));
        verify(smtp).testConnection();
        assertThat(config.mailServer().password()).isEqualTo(SECRET);
        assertThat(jdbc.queryForList("SELECT config_value FROM site_config", String.class)).noneMatch(v -> v.contains(SECRET));
        assertThat(jdbc.queryForList("SELECT * FROM admin_audit_logs").toString()).contains("CONFIG_UPDATED").doesNotContain(SECRET);
        assertThat(output).doesNotContain(SECRET);
    }

    @Test
    @DisplayName("A server that refuses the sign-in or cannot be reached is not saved")
    void refusedServer() throws Exception {
        doThrow(new AuthenticationFailedException("535 " + SECRET)).when(smtp).testConnection();
        save("MAIL", mail()).andExpect(status().is(422)).andExpect(jsonPath("$.reason").value("MAIL_AUTH"))
                .andExpect(content().string(not(containsString(SECRET))));
        doThrow(new MessagingException("no route")).when(smtp).testConnection();
        save("MAIL", mail()).andExpect(status().is(422)).andExpect(jsonPath("$.reason").value("MAIL_CONNECTION"));
        doThrow(new MessagingException("STARTTLS is required")).when(smtp).testConnection();
        save("MAIL", mail()).andExpect(status().is(422)).andExpect(jsonPath("$.reason").value("MAIL_TLS"));
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM site_config", Integer.class)).isZero();
    }

    @Test
    @DisplayName("The stored password is kept for the same account only: never sent to another server")
    void storedPassword() throws Exception {
        save("MAIL", mail()).andExpect(status().isOk());
        save("MAIL", mail("MAIL_PASSWORD", "", "MAIL_SENDER", "hello@provider.com")).andExpect(status().isOk());
        assertThat(config.mailServer()).isEqualTo(new MailServer("smtp.provider.com", 587, "STARTTLS", "venus", SECRET, "hello@provider.com"));

        clearInvocations(smtpClients);
        for (String[] change : new String[][]{{"MAIL_HOST", "evil.example.com"}, {"MAIL_USERNAME", "other"}, {"MAIL_PORT", "2525"}}) {
            Map<String, String> values = mail("MAIL_PASSWORD", "", change[0], change[1]);
            save("MAIL", values).andExpect(status().isBadRequest()).andExpect(jsonPath("$.reason").value("SECRET_REQUIRED"));
            call(post("/admin/config/mail-test"), values).andExpect(status().isBadRequest());
        }
        verifyNoInteractions(smtpClients);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "MAIL_HOST|localhost", "MAIL_HOST|venus-db", "MAIL_HOST|127.0.0.1", "MAIL_HOST|[::1]", "MAIL_HOST|a.com/x",
            "MAIL_HOST|''", "MAIL_PORT|3306", "MAIL_PORT|abc", "MAIL_PORT|''", "MAIL_SECURITY|NONE", "MAIL_USERNAME|''",
            "MAIL_SENDER|not-an-address", "MAIL_SENDER|''"})
    @DisplayName("Invalid mail values: 400 with the field, nothing called")
    void invalidMail(String key, String value) throws Exception {
        save("MAIL", mail(key, value)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.reason").value("INVALID")).andExpect(jsonPath("$.field").value(key));
        verifyNoInteractions(smtpClients);
    }

    @Test
    @DisplayName("Malformed requests: 400, never 500")
    void malformed() throws Exception {
        save("NOPE", mail()).andExpect(status().isBadRequest());
        save("MAIL", mail("SUPPORT_EMAIL", "a@b.com")).andExpect(status().isBadRequest());
        save("MAIL", mail("MAIL_PASSWORD", "x".repeat(501))).andExpect(status().isBadRequest());
        save("MAIL", mail("MAIL_USERNAME", "a\r\nb")).andExpect(status().isBadRequest());
        save("MAIL", Map.of()).andExpect(status().isBadRequest());
        for (String body : new String[]{"{}", "[]", "", "{\"values\":{\"MAIL_HOST\":null}}", "{\"values\":{\"MAIL_HOST\":{}}}"}) {
            mvc.perform(put("/admin/config/MAIL").header("Authorization", bearer(admin))
                    .contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isBadRequest());
        }
    }

    @Test
    @DisplayName("Test environment: the saved server sends only while the switch is on, the server's own otherwise")
    void realMailSwitch() throws Exception {
        save("MAIL", mail()).andExpect(status().isOk());
        mailService.sendSimpleMessage(new Email("to@venus.test"), "s", "t");
        verify(mailSender).send(any(SimpleMailMessage.class));
        verify(smtp, never()).send(any(SimpleMailMessage.class));

        settings.update(Map.of("REAL_MAIL", 1), admin.getId());
        mailService.sendSimpleMessage(new Email("to@venus.test"), "s", "t");
        ArgumentCaptor<SimpleMailMessage> sent = ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(smtp).send(sent.capture());
        assertThat(sent.getValue().getFrom()).isEqualTo("no-reply@provider.com");

        // Back to the server's values: its own mail server again, at once
        call(post("/admin/config/MAIL/reset"), Map.of()).andExpect(status().isOk())
                .andExpect(jsonPath("$.groups[0].custom").value(false));
        assertThat(settings.available(SettingKey.REAL_MAIL)).isFalse();
        mailService.sendSimpleMessage(new Email("to@venus.test"), "s", "t");
        verify(mailSender, times(2)).send(any(SimpleMailMessage.class));
    }

    @Test
    @DisplayName("Test email: to the admin's own address, nothing saved; a refused sender is explained")
    void testMail() throws Exception {
        call(post("/admin/config/mail-test"), mail()).andExpect(status().isNoContent());
        ArgumentCaptor<SimpleMailMessage> sent = ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(smtp).send(sent.capture());
        assertThat(sent.getValue().getTo()).containsExactly("site@venus.test");
        assertThat(config.mailServer().host()).isNotEqualTo("smtp.provider.com");

        doThrow(new MailSendException("550")).when(smtp).send(any(SimpleMailMessage.class));
        call(post("/admin/config/mail-test"), mail()).andExpect(status().is(422))
                .andExpect(jsonPath("$.reason").value("MAIL_SENDER_REFUSED"));
    }

    @Test
    @DisplayName("SMS provider: credentials checked by ASPSMS before saving; \"none\" needs none")
    void smsProvider() throws Exception {
        when(aspsms.accepts(any())).thenReturn(false);
        save("SMS", sms("aspsms", "KEY12345", "pw")).andExpect(status().is(422))
                .andExpect(jsonPath("$.reason").value("SMS_CREDENTIALS"));
        when(aspsms.accepts(any())).thenReturn(true);
        save("SMS", sms("aspsms", "KEY12345", "pw")).andExpect(status().isOk());
        assertThat(config.smsAccount()).isEqualTo(new SmsAccount("aspsms", "KEY12345", "pw", "Venus"));
        assertThat(settings.available(SettingKey.REAL_SMS)).isTrue();

        // Another account: its password must be typed
        save("SMS", sms("aspsms", "OTHER123", "")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.field").value("ASPSMS_PASSWORD"));
        // Turned off with the same account: the password is kept
        save("SMS", sms("none", "KEY12345", "")).andExpect(status().isOk());
        assertThat(config.smsAccount().usable()).isFalse();
        save("SMS", sms("aspsms", "KEY12345", "")).andExpect(status().isOk());
        assertThat(config.smsAccount().usable()).isTrue();

        save("SMS", Map.of("SMS_PROVIDER", "none", "SMS_SENDER", "TwelveLetter")).andExpect(status().isBadRequest());
        save("SMS", Map.of("SMS_PROVIDER", "none", "SMS_SENDER", "Venus")).andExpect(status().isOk());
        save("SMS", sms("twilio", "KEY12345", "pw")).andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("Site: the support address and the email verification apply at once")
    void site() throws Exception {
        save("SITE", Map.of("SUPPORT_EMAIL", "Help@Venus.test", "EMAIL_VERIFICATION_REQUIRED", "true")).andExpect(status().isOk());
        assertThat(config.supportEmail()).isEqualTo("help@venus.test");
        mvc.perform(post("/auth/register/client").contentType(MediaType.APPLICATION_JSON)
                .content(toJson(new Register("new@venus.test", PASSWORD)))).andExpect(status().isOk());
        assertThat(userRepository.findByEmail("new@venus.test").orElseThrow().isLocked()).isTrue();
        save("SITE", Map.of("SUPPORT_EMAIL", "help@venus.test", "EMAIL_VERIFICATION_REQUIRED", "maybe")).andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("No constraint lists today's keys in the database: a key added later can be saved on an existing one")
    void noKeyListInTheDatabase() {
        assertThat(jdbc.queryForList("SELECT check_clause FROM information_schema.check_constraints", String.class))
                .noneMatch(c -> c.contains("MAIL_HOST"));
    }
}
