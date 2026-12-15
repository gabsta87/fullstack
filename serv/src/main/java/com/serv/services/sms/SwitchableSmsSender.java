package com.serv.services.sms;

import com.serv.common.SettingKey;
import com.serv.services.SettingsService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;

/**
 * Test environments with a real provider ({@code app.test-settings=true} and {@code app.sms.provider=aspsms}): the
 * admins turn the real SMS on and off from the dashboard ({@link SettingKey#REAL_SMS}). Off, the texts go to the logs
 * like with {@link LogSmsSender}, so production never has this bean: {@link AspsmsSmsSender} is used directly there.
 */
@Slf4j
@Primary
@Component
@ConditionalOnBooleanProperty("app.test-settings")
@ConditionalOnProperty(name = "app.sms.provider", havingValue = "aspsms")
public class SwitchableSmsSender implements SmsSender {

    private final AspsmsSmsSender real;
    private final LogSmsSender logs = new LogSmsSender();
    private final SettingsService settings;

    public SwitchableSmsSender(AspsmsSmsSender real, SettingsService settings) {
        this.real = real;
        this.settings = settings;
        log.info("SMS: real sending can be turned on and off in the dashboard (test environment)");
    }

    private SmsSender current() {
        return settings.get(SettingKey.REAL_SMS) == 1 ? real : logs;
    }

    @Override
    public void send(SmsMessage message) throws SmsException {
        current().send(message);
    }

    @Override
    public String name() {
        return current().name();
    }
}
