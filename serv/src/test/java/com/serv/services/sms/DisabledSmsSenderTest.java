package com.serv.services.sms;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DisabledSmsSenderTest {

    @Test
    @DisplayName("Without an SMS provider (production default), every sending is refused and nothing is sent")
    void refuses() {
        var sender = new DisabledSmsSender();
        assertThatThrownBy(() -> sender.send(new SmsSender.SmsMessage("+41791234567", "Venus: 123456", UUID.randomUUID())))
                .isInstanceOf(SmsSender.SmsException.class);
    }
}
