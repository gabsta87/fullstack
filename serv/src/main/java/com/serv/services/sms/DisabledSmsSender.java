package com.serv.services.sms;

import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * No SMS provider configured ({@code app.sms.provider=none}, the default, e.g. production before a provider is set
 * up): every sending is refused (the advertiser is told the SMS could not be sent) and the code is never written
 * anywhere. Development and staging use {@link LogSmsSender} instead.
 */
@Slf4j
@Component
@ConditionalOnProperty(name = "app.sms.provider", havingValue = "none", matchIfMissing = true)
public class DisabledSmsSender implements SmsSender {

    public DisabledSmsSender() {
        log.info("SMS provider: none (phone numbers cannot be verified until a provider is configured)");
    }

    @Override
    public void send(SmsMessage message) throws SmsException {
        throw new SmsException("No SMS provider configured", null);
    }

    @Override
    public String name() {
        return "none";
    }
}
