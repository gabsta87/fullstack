package com.serv.services.config;

import com.serv.common.ConfigKey;
import com.serv.common.ConfigKey.Group;
import com.serv.database.entities.Admin;
import com.serv.database.entities.Email;
import com.serv.database.repositories.AdminRepository;
import com.serv.dto.SiteConfigDTO;
import com.serv.services.AbuseProtectionService;
import com.serv.services.AdminAuditService;
import com.serv.services.sms.AspsmsClient;
import com.serv.services.sms.SmsSender.SmsException;
import jakarta.mail.AuthenticationFailedException;
import jakarta.mail.MessagingException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.MessageSource;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.http.HttpStatus;
import org.springframework.mail.MailAuthenticationException;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import javax.net.ssl.SSLException;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Changes the site's configuration from the dashboard. Whoever controls the mail server can read the password-reset
 * links of every account, so: the new values must work before they are saved (sign-in to the mail server or to the SMS
 * provider), production asks for the admin's password again, and a stored password is never sent to a new server.
 * The audit log names what changed, never the secrets.
 */
@Slf4j
@Service
public class SiteConfigAdminService {

    private final SiteConfigService config;
    private final SmtpClientFactory smtpClients;
    private final AspsmsClient aspsms;
    private final AdminRepository admins;
    private final AdminAuditService audit;
    private final AbuseProtectionService abuseProtection;
    private final MessageSource messages;
    private final TransactionTemplate transaction;
    private final boolean passwordRequired;

    public SiteConfigAdminService(SiteConfigService config, SmtpClientFactory smtpClients, AspsmsClient aspsms,
                                  AdminRepository admins, AdminAuditService audit, AbuseProtectionService abuseProtection,
                                  MessageSource messages, TransactionTemplate transaction,
                                  @Value("${app.test-settings}") boolean testSettings) {
        this.config = config;
        this.smtpClients = smtpClients;
        this.aspsms = aspsms;
        this.admins = admins;
        this.audit = audit;
        this.abuseProtection = abuseProtection;
        this.messages = messages;
        this.transaction = transaction;
        this.passwordRequired = !testSettings;
    }

    public SiteConfigDTO read() {
        return new SiteConfigDTO(passwordRequired, Arrays.stream(Group.values())
                .map(g -> SiteConfigDTO.GroupDTO.of(g, config.isCustom(g), config.values(g))).toList());
    }

    public void save(Group group, Map<String, String> typed, String password, Admin admin) {
        checkPassword(password, admin);
        Map<ConfigKey, String> values = check(group, typed);
        // The network calls stay outside the transaction
        switch (group) {
            case MAIL -> checkMailServer(smtpClients.create(SiteConfigService.toMailServer(values)));
            case SMS -> checkSmsAccount(SiteConfigService.toSmsAccount(values));
            case SITE -> { }
        }
        Map<ConfigKey, String> before = config.values(group);
        List<String> changed = values.entrySet().stream()
                .filter(e -> !e.getValue().equals(before.get(e.getKey()))).map(e -> e.getKey().name()).toList();
        transaction.executeWithoutResult(tx -> {
            config.save(values, admin.getId());
            audit.log(admin, "CONFIG_UPDATED", Map.of("type", "CONFIG", "group", group.name(), "changed", changed),
                    group.name() + " configuration updated: " + (changed.isEmpty() ? "same values" : String.join(", ", changed)), null);
        });
    }

    /** Back to the server's own configuration. */
    public void reset(Group group, String password, Admin admin) {
        checkPassword(password, admin);
        transaction.executeWithoutResult(tx -> {
            config.reset(group);
            audit.log(admin, "CONFIG_RESET", Map.of("type", "CONFIG", "group", group.name()),
                    group.name() + " configuration: back to the server's values", null);
        });
    }

    /** Sends an email to the admin's own address with these values, saved or not. */
    public void sendTestMail(Map<String, String> typed, Admin admin) {
        MailServer server = SiteConfigService.toMailServer(check(Group.MAIL, typed));
        JavaMailSenderImpl client = smtpClients.create(server);
        checkMailServer(client);
        Email to = admins.findById(admin.getId()).orElseThrow().getEmail();
        Locale locale = LocaleContextHolder.getLocale();
        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(server.sender());
        message.setTo(to.toString());
        message.setSubject(messages.getMessage("email.test.subject", null, locale));
        message.setText(messages.getMessage("email.test.body", null, locale));
        try {
            client.send(message);
        } catch (MailAuthenticationException e) {
            throw new ConfigRefusedException(HttpStatus.UNPROCESSABLE_CONTENT, "MAIL_AUTH");
        } catch (MailException e) {
            // Signed in, but the message was not accepted: usually a sender address or domain not allowed
            throw new ConfigRefusedException(HttpStatus.UNPROCESSABLE_CONTENT, "MAIL_SENDER_REFUSED", ConfigKey.MAIL_SENDER.name());
        }
        log.info("Test email sent for admin {}", admin.getId());
    }

    private void checkPassword(String password, Admin current) {
        if (!passwordRequired) return;
        if (password == null || password.isEmpty()) {
            throw new ConfigRefusedException(HttpStatus.FORBIDDEN, "PASSWORD_REQUIRED");
        }
        Admin admin = admins.findById(current.getId()).orElseThrow();
        String account = admin.getEmail().toString();
        if (abuseProtection.isLoginBlocked(account)) {
            throw new ConfigRefusedException(HttpStatus.TOO_MANY_REQUESTS, "LIMIT");
        }
        if (!admin.checkPassword(password)) {
            abuseProtection.recordLoginFailure(account);
            log.warn("SECURITY site configuration change refused for admin {}: wrong password", admin.getId());
            throw new ConfigRefusedException(HttpStatus.FORBIDDEN, "WRONG_PASSWORD");
        }
    }

    /** The whole group, each value checked; an empty password means "keep the stored one". */
    private Map<ConfigKey, String> check(Group group, Map<String, String> typed) {
        List<ConfigKey> keys = ConfigKey.of(group);
        typed.keySet().forEach(name -> {
            if (keys.stream().noneMatch(k -> k.name().equals(name))) {
                throw new ConfigRefusedException(HttpStatus.BAD_REQUEST, "UNKNOWN");
            }
        });
        boolean noSms = group == Group.SMS && "none".equals(typed.get(ConfigKey.SMS_PROVIDER.name()));
        Map<ConfigKey, String> current = config.values(group);
        Map<ConfigKey, String> values = new EnumMap<>(ConfigKey.class);
        for (ConfigKey key : keys) {
            String value = typed.get(key.name());
            if (value != null && !key.secret()) value = value.strip();
            if (key == ConfigKey.MAIL_HOST && value != null) value = value.toLowerCase(Locale.ROOT);
            if (key == ConfigKey.MAIL_SENDER || key == ConfigKey.SUPPORT_EMAIL) value = Email.normalize(value);
            boolean empty = value == null || value.isEmpty();
            if (key.secret() && empty) {
                value = keptSecret(key, values, current);
                if (value.isEmpty() && !noSms) {
                    throw new ConfigRefusedException(HttpStatus.BAD_REQUEST, "SECRET_REQUIRED", key.name());
                }
            } else if (empty && noSms && key == ConfigKey.ASPSMS_USERKEY) {
                value = "";
            } else if (!key.isValid(value)) {
                throw new ConfigRefusedException(HttpStatus.BAD_REQUEST, "INVALID", key.name());
            }
            values.put(key, value);
        }
        return values;
    }

    /**
     * The stored password, only for the same account on the same server: otherwise changing the host would be enough
     * to receive it. (Keys are checked in order: host, port, security and user come before the password.)
     */
    private static String keptSecret(ConfigKey key, Map<ConfigKey, String> values, Map<ConfigKey, String> current) {
        boolean sameAccount = values.entrySet().stream()
                .filter(e -> e.getKey() != ConfigKey.SMS_PROVIDER && e.getKey() != ConfigKey.SMS_SENDER)
                .allMatch(e -> e.getValue().equals(current.get(e.getKey())));
        return sameAccount ? current.get(key) : "";
    }

    private void checkMailServer(JavaMailSenderImpl client) {
        try {
            client.testConnection();
        } catch (AuthenticationFailedException e) {
            throw new ConfigRefusedException(HttpStatus.UNPROCESSABLE_CONTENT, "MAIL_AUTH");
        } catch (MessagingException e) {
            log.warn("Mail server check failed: {}", e.getClass().getSimpleName());
            throw new ConfigRefusedException(HttpStatus.UNPROCESSABLE_CONTENT, isTls(e) ? "MAIL_TLS" : "MAIL_CONNECTION");
        }
    }

    private static boolean isTls(Throwable e) {
        for (Throwable t = e; t != null && t != t.getCause(); t = t.getCause()) {
            if (t instanceof SSLException || (t.getMessage() != null && t.getMessage().contains("STARTTLS"))) return true;
        }
        return false;
    }

    private void checkSmsAccount(SmsAccount account) {
        if (!"aspsms".equals(account.provider())) return;
        try {
            if (!aspsms.accepts(account)) throw new ConfigRefusedException(HttpStatus.UNPROCESSABLE_CONTENT, "SMS_CREDENTIALS");
        } catch (SmsException e) {
            throw new ConfigRefusedException(HttpStatus.SERVICE_UNAVAILABLE, "SMS_UNREACHABLE");
        }
    }
}
