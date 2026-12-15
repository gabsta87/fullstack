package com.serv.services.sms;

import com.serv.common.PhoneNumbers;
import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * Development and staging only ({@code app.sms.provider=log}, set in application-dev, -staging and -test): nothing is
 * sent, the text (with the code) is written to the logs ({@code docker logs venus-backend 2>&1 | grep "SMS not sent"})
 * so the verification can be tested. The number itself is never logged (its last two digits only). Production never
 * uses it: without a real provider it gets {@link DisabledSmsSender}.
 */
@Slf4j
@Component
@ConditionalOnProperty(name = "app.sms.provider", havingValue = "log")
public class LogSmsSender implements SmsSender {

    /** Not in the constructor: {@link SwitchableSmsSender} also uses one, next to the real provider. */
    @PostConstruct
    void announce() {
        log.info("SMS provider: log (no SMS is sent, the texts are written to the logs)");
    }

    @Override
    public void send(SmsMessage message) {
        log.info("SMS not sent (provider 'log') to {} for account {}: {}",
                PhoneNumbers.masked(message.to()), message.accountId(), message.text());
    }

    @Override
    public String name() {
        return "log";
    }
}
