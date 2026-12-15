package com.serv.services.config;

import com.serv.common.ConfigKey.Group;
import com.serv.common.SettingKey;
import com.serv.services.SettingsService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Component;

/**
 * Which mail server sends the next email: the one saved in the dashboard, else the server's own configuration
 * ({@code spring.mail.*}). On test environments the first one is only used while {@link SettingKey#REAL_MAIL} is on.
 */
@Component
public class MailChannel {

    /** A ready SMTP client and the address to send from. */
    public record Channel(JavaMailSender sender, String from) {}

    private record Built(MailServer server, JavaMailSender sender) {}

    private final JavaMailSender serverSender;
    private final SiteConfigService config;
    private final SettingsService settings;
    private final SmtpClientFactory clients;
    private final boolean testSettings;
    /** The client of the last configuration used: rebuilt when the configuration changes. */
    private volatile Built built;

    public MailChannel(JavaMailSender serverSender, SiteConfigService config, SettingsService settings,
                       SmtpClientFactory clients, @Value("${app.test-settings}") boolean testSettings) {
        this.serverSender = serverSender;
        this.config = config;
        this.settings = settings;
        this.clients = clients;
        this.testSettings = testSettings;
    }

    public Channel current() {
        if (!config.isCustom(Group.MAIL) || (testSettings && settings.get(SettingKey.REAL_MAIL) == 0)) {
            return new Channel(serverSender, config.serverMailSender());
        }
        MailServer server = config.mailServer();
        Built last = built;
        if (last == null || !last.server().equals(server)) {
            last = new Built(server, clients.create(server));
            built = last;
        }
        return new Channel(last.sender(), server.sender());
    }
}
