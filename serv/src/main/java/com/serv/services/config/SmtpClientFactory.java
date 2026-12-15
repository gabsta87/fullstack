package com.serv.services.config;

import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.stereotype.Component;

import java.util.Properties;

/** Builds the SMTP client of a mail server configured in the dashboard: always encrypted, with timeouts. */
@Component
public class SmtpClientFactory {

    private static final String TIMEOUT_MS = "10000";

    public JavaMailSenderImpl create(MailServer server) {
        JavaMailSenderImpl sender = new JavaMailSenderImpl();
        sender.setHost(server.host());
        sender.setPort(server.port());
        sender.setUsername(server.username());
        sender.setPassword(server.password());
        sender.setDefaultEncoding("UTF-8");
        Properties p = sender.getJavaMailProperties();
        p.put("mail.smtp.auth", "true");
        p.put("mail.smtp.ssl.checkserveridentity", "true");
        if ("SSL".equals(server.security())) {
            p.put("mail.smtp.ssl.enable", "true");
        } else {
            // Required: the password never goes out in clear, even if the server (or someone in between) drops STARTTLS
            p.put("mail.smtp.starttls.enable", "true");
            p.put("mail.smtp.starttls.required", "true");
        }
        p.put("mail.smtp.connectiontimeout", TIMEOUT_MS);
        p.put("mail.smtp.timeout", TIMEOUT_MS);
        p.put("mail.smtp.writetimeout", TIMEOUT_MS);
        return sender;
    }
}
