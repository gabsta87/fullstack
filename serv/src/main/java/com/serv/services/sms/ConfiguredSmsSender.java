package com.serv.services.sms;

import com.serv.common.PhoneNumbers;
import com.serv.common.SettingKey;
import com.serv.services.SettingsService;
import com.serv.services.config.SiteConfigService;
import com.serv.services.config.SmsAccount;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Sends the SMS with the provider configured at that moment (dashboard, else the server's configuration).
 * <ul>
 * <li>Production: the real provider, or a refusal when there is none. The text, which holds the code, is never logged.
 * <li>Test environments ({@code app.test-settings=true}): the real provider while {@link SettingKey#REAL_SMS} is on;
 * otherwise nothing is sent and the text is written to the logs
 * ({@code docker logs venus-backend 2>&1 | grep "SMS not sent"}), with the last two digits of the number only.
 * </ul>
 */
@Slf4j
@Component
public class ConfiguredSmsSender implements SmsSender {

    private final SiteConfigService config;
    private final SettingsService settings;
    private final AspsmsClient aspsms;
    private final boolean testSettings;

    public ConfiguredSmsSender(SiteConfigService config, SettingsService settings, AspsmsClient aspsms,
                               @Value("${app.test-settings}") boolean testSettings) {
        this.config = config;
        this.settings = settings;
        this.aspsms = aspsms;
        this.testSettings = testSettings;
    }

    @Override
    public void send(SmsMessage message) throws SmsException {
        SmsAccount account = config.smsAccount();
        if (real(account)) {
            aspsms.send(account, message);
        } else if (testSettings) {
            log.info("SMS not sent (test environment) to {} for account {}: {}",
                    PhoneNumbers.masked(message.to()), message.accountId(), message.text());
        } else {
            throw new SmsException("No SMS provider configured", null);
        }
    }

    private boolean real(SmsAccount account) {
        return account.usable() && (!testSettings || settings.get(SettingKey.REAL_SMS) == 1);
    }

    @Override
    public String name() {
        SmsAccount account = config.smsAccount();
        return real(account) ? account.provider() : testSettings ? "log" : "none";
    }
}
