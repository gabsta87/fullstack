package com.serv.features;

import com.serv.common.AdminRight;
import com.serv.database.entities.Admin;
import com.serv.services.AbuseProtectionService;
import com.serv.services.MailService;
import com.serv.services.config.SmtpClientFactory;
import com.serv.support.IntegrationTest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.ResultActions;

import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Production: every change asks for the admin's own password again. */
@TestPropertySource(properties = "app.test-settings=false")
class SiteConfigProductionTest extends IntegrationTest {

    private static final Map<String, String> MAIL = Map.of("MAIL_HOST", "smtp.provider.com", "MAIL_PORT", "465",
            "MAIL_SECURITY", "SSL", "MAIL_USERNAME", "venus", "MAIL_PASSWORD", "pw", "MAIL_SENDER", "no-reply@provider.com");

    @MockitoBean SmtpClientFactory smtpClients;
    @Autowired MailService mailService;

    private ResultActions send(Admin admin, boolean reset, String password) throws Exception {
        Map<String, Object> body = new HashMap<>(Map.of("values", reset ? Map.of() : MAIL));
        if (password != null) body.put("password", password);
        return mvc.perform((reset ? post("/admin/config/MAIL/reset") : put("/admin/config/MAIL"))
                .header("Authorization", bearer(admin)).contentType(MediaType.APPLICATION_JSON).content(toJson(body)));
    }

    @Test
    @DisplayName("No password or a wrong one: 403, nothing checked nor saved; super admins included")
    void passwordRequired() throws Exception {
        JavaMailSenderImpl smtp = mock(JavaMailSenderImpl.class);
        when(smtpClients.create(any())).thenReturn(smtp);
        for (Admin admin : new Admin[]{createAdmin("site@venus.test", AdminRight.SITE), createSuperAdmin("super@venus.test")}) {
            mvc.perform(get("/admin/config").header("Authorization", bearer(admin)))
                    .andExpect(jsonPath("$.passwordRequired").value(true));
            send(admin, false, null).andExpect(status().isForbidden()).andExpect(jsonPath("$.reason").value("PASSWORD_REQUIRED"));
            send(admin, false, "Wrong-Password-1").andExpect(status().isForbidden()).andExpect(jsonPath("$.reason").value("WRONG_PASSWORD"));
            send(admin, true, "Wrong-Password-1").andExpect(status().isForbidden());
            verifyNoInteractions(smtp);
            send(admin, false, PASSWORD).andExpect(status().isOk());

            // No switch in production: the saved server is used at once
            mailService.sendSimpleMessage(admin.getEmail(), "s", "t");
            verify(smtp).send(any(SimpleMailMessage.class));
            send(admin, true, PASSWORD).andExpect(status().isOk());
            clearInvocations(smtp);
        }
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM site_config", Integer.class)).isZero();
    }

    @Test
    @DisplayName("Guessing the password is limited like the login")
    void limited() throws Exception {
        Admin admin = createAdmin("site@venus.test", AdminRight.SITE);
        for (int i = 0; i < AbuseProtectionService.MAX_LOGIN_FAILURES; i++) send(admin, false, "Guess-" + i);
        send(admin, false, PASSWORD).andExpect(status().isTooManyRequests()).andExpect(jsonPath("$.reason").value("LIMIT"));
    }
}
