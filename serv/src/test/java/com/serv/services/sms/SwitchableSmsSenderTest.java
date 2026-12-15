package com.serv.services.sms;

import com.serv.common.SettingKey;
import com.serv.services.SettingsService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import tools.jackson.databind.ObjectMapper;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class SwitchableSmsSenderTest {

    private static final SmsSender.SmsMessage MESSAGE =
            new SmsSender.SmsMessage("+41791234567", "Venus: 123456", UUID.randomUUID());

    private final AspsmsSmsSender real = mock(AspsmsSmsSender.class);
    private final SettingsService settings = mock(SettingsService.class);

    private ApplicationContextRunner server(String provider, boolean testSettings) {
        return new ApplicationContextRunner()
                .withBean(ObjectMapper.class, ObjectMapper::new)
                .withBean(SettingsService.class, () -> settings)
                .withPropertyValues("app.sms.provider=" + provider, "app.test-settings=" + testSettings,
                        "app.sms.sender=Venus", "app.sms.aspsms.url=https://sms.test",
                        "app.sms.aspsms.userkey=KEY", "app.sms.aspsms.password=PASS")
                .withUserConfiguration(AspsmsSmsSender.class, LogSmsSender.class, DisabledSmsSender.class,
                        SwitchableSmsSender.class);
    }

    @Test
    @DisplayName("The switch is read at each SMS: on = real provider, off = logs only, nothing sent")
    void follows() throws Exception {
        when(real.name()).thenReturn("aspsms");
        var sender = new SwitchableSmsSender(real, settings);

        when(settings.get(SettingKey.REAL_SMS)).thenReturn(0);
        sender.send(MESSAGE);
        assertThat(sender.name()).isEqualTo("log");
        verify(real, never()).send(any());

        when(settings.get(SettingKey.REAL_SMS)).thenReturn(1);
        sender.send(MESSAGE);
        assertThat(sender.name()).isEqualTo("aspsms");
        verify(real, times(1)).send(MESSAGE);
    }

    @Test
    @DisplayName("Production has no switch: the provider is used directly, the codes can never go to the logs")
    void production() {
        server("aspsms", false).run(c -> {
            assertThat(c).hasSingleBean(SmsSender.class);
            assertThat(c.getBean(SmsSender.class)).isInstanceOf(AspsmsSmsSender.class);
        });
        server("none", false).run(c -> assertThat(c.getBean(SmsSender.class)).isInstanceOf(DisabledSmsSender.class));
    }

    @Test
    @DisplayName("Test environments: the switch with a real provider, the logs without one")
    void testEnvironments() {
        server("aspsms", true).run(c -> assertThat(c.getBean(SmsSender.class)).isInstanceOf(SwitchableSmsSender.class));
        server("log", true).run(c -> assertThat(c.getBean(SmsSender.class)).isInstanceOf(LogSmsSender.class));
    }
}
