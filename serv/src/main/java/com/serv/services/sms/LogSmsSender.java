package com.serv.services.sms;

import com.serv.common.PhoneNumbers;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * Stand-in while no SMS provider is set up ({@code app.sms.provider=log}, the default): nothing is sent, the text is
 * written to the logs ({@code docker logs venus-backend 2>&1 | grep "SMS not sent"}) so the verification can be
 * tested. The number itself is never logged (its last two digits only). Never for a real production site.
 */
@Slf4j
@Component
@ConditionalOnProperty(name = "app.sms.provider", havingValue = "log", matchIfMissing = true)
public class LogSmsSender implements SmsSender {

    public LogSmsSender() {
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
