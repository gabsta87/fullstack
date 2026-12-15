package com.serv.services.config;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class SmtpClientFactoryTest {

    private final SmtpClientFactory factory = new SmtpClientFactory();

    @Test
    @DisplayName("Always encrypted, server identity checked, with timeouts")
    void encrypted() {
        var starttls = factory.create(new MailServer("smtp.test.com", 587, "STARTTLS", "u", "p", "a@test.com")).getJavaMailProperties();
        assertThat(starttls).containsEntry("mail.smtp.starttls.required", "true")
                .containsEntry("mail.smtp.ssl.checkserveridentity", "true").containsKey("mail.smtp.timeout");
        var ssl = factory.create(new MailServer("smtp.test.com", 465, "SSL", "u", "p", "a@test.com")).getJavaMailProperties();
        assertThat(ssl).containsEntry("mail.smtp.ssl.enable", "true");
    }

    @Test
    @DisplayName("Passwords never appear when the configuration is printed")
    void hidden() {
        assertThat(new MailServer("smtp.test.com", 587, "STARTTLS", "user", "hunter2", "a@test.com").toString()).doesNotContain("hunter2");
        assertThat(new SmsAccount("aspsms", "KEY", "hunter2", "Venus").toString()).doesNotContain("hunter2", "KEY");
    }
}
