package com.serv.services.config;

import com.serv.common.ConfigKey;
import com.serv.common.ConfigKey.Group;
import com.serv.database.entities.SiteConfig;
import com.serv.database.repositories.SiteConfigRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The site's configuration: the values saved in the dashboard, group by group, or the server's own configuration for
 * a group never saved. Read at each use, without a cache: a change applies at once, to every following email or SMS.
 */
@Slf4j
@Service
public class SiteConfigService {

    private final SiteConfigRepository repository;
    private final SecretCipher cipher;
    private final Map<ConfigKey, String> serverValues = new EnumMap<>(ConfigKey.class);

    public SiteConfigService(SiteConfigRepository repository, SecretCipher cipher, Environment env) {
        this.repository = repository;
        this.cipher = cipher;
        String port = env.getProperty("spring.mail.port", "587");
        serverValues.put(ConfigKey.MAIL_HOST, env.getProperty("spring.mail.host", ""));
        serverValues.put(ConfigKey.MAIL_PORT, port);
        serverValues.put(ConfigKey.MAIL_SECURITY, "465".equals(port) ? "SSL" : "STARTTLS");
        serverValues.put(ConfigKey.MAIL_USERNAME, env.getProperty("spring.mail.username", ""));
        serverValues.put(ConfigKey.MAIL_PASSWORD, env.getProperty("spring.mail.password", ""));
        serverValues.put(ConfigKey.MAIL_SENDER, env.getProperty("app.mail.sender", "no-reply@mondomaine.com"));
        serverValues.put(ConfigKey.SMS_PROVIDER, "aspsms".equals(env.getProperty("app.sms.provider")) ? "aspsms" : "none");
        serverValues.put(ConfigKey.SMS_SENDER, env.getProperty("app.sms.sender", "Venus"));
        serverValues.put(ConfigKey.ASPSMS_USERKEY, env.getProperty("app.sms.aspsms.userkey", ""));
        serverValues.put(ConfigKey.ASPSMS_PASSWORD, env.getProperty("app.sms.aspsms.password", ""));
        serverValues.put(ConfigKey.SUPPORT_EMAIL, env.getProperty("app.support-email", "support@venus-app.com"));
        serverValues.put(ConfigKey.EMAIL_VERIFICATION_REQUIRED,
                env.getProperty("app.registration.email-verification-required", "true"));
    }

    /** The values in use for this group, secrets included: never send or log this map. */
    public Map<ConfigKey, String> values(Group group) {
        List<SiteConfig> rows = rows(group);
        Map<ConfigKey, String> values = new EnumMap<>(ConfigKey.class);
        ConfigKey.of(group).forEach(k -> values.put(k, rows.isEmpty() ? serverValues.get(k) : ""));
        rows.forEach(row -> values.put(ConfigKey.valueOf(row.getName()), read(row)));
        return values;
    }

    /** True once the group was saved in the dashboard. */
    public boolean isCustom(Group group) {
        return !rows(group).isEmpty();
    }

    /** The mail server saved in the dashboard, or the server's own when there is none. */
    public MailServer mailServer() {
        return toMailServer(values(Group.MAIL));
    }

    public static MailServer toMailServer(Map<ConfigKey, String> v) {
        return new MailServer(v.get(ConfigKey.MAIL_HOST), Integer.parseInt(v.get(ConfigKey.MAIL_PORT)),
                v.get(ConfigKey.MAIL_SECURITY), v.get(ConfigKey.MAIL_USERNAME), v.get(ConfigKey.MAIL_PASSWORD),
                v.get(ConfigKey.MAIL_SENDER));
    }

    /** The sender address of the server's own configuration (used with its mail server). */
    public String serverMailSender() {
        return serverValues.get(ConfigKey.MAIL_SENDER);
    }

    public SmsAccount smsAccount() {
        return toSmsAccount(values(Group.SMS));
    }

    public static SmsAccount toSmsAccount(Map<ConfigKey, String> v) {
        return new SmsAccount(v.get(ConfigKey.SMS_PROVIDER), v.get(ConfigKey.ASPSMS_USERKEY),
                v.get(ConfigKey.ASPSMS_PASSWORD), v.get(ConfigKey.SMS_SENDER));
    }

    public String supportEmail() {
        return values(Group.SITE).get(ConfigKey.SUPPORT_EMAIL);
    }

    public boolean emailVerificationRequired() {
        return !"false".equals(values(Group.SITE).get(ConfigKey.EMAIL_VERIFICATION_REQUIRED));
    }

    /** Saves a whole group, already checked. */
    @Transactional
    public void save(Map<ConfigKey, String> values, UUID adminId) {
        values.forEach((key, value) -> {
            SiteConfig row = repository.findById(key.name()).orElseGet(() -> new SiteConfig(key));
            row.setValue(key.secret() && !value.isEmpty() ? cipher.encrypt(key.name(), value) : value);
            row.setUpdatedAt(LocalDateTime.now());
            row.setUpdatedBy(adminId);
            repository.save(row);
        });
    }

    /** Back to the server's own configuration for this group. */
    @Transactional
    public void reset(Group group) {
        repository.deleteAll(rows(group));
    }

    private List<SiteConfig> rows(Group group) {
        return repository.findAllById(ConfigKey.of(group).stream().map(Enum::name).toList());
    }

    private String read(SiteConfig row) {
        if (!ConfigKey.valueOf(row.getName()).secret() || row.getValue().isEmpty()) return row.getValue();
        return cipher.decrypt(row.getName(), row.getValue()).orElseGet(() -> {
            log.error("{} cannot be decrypted (app.jwt.secret changed?): type it again in the dashboard", row.getName());
            return "";
        });
    }
}
