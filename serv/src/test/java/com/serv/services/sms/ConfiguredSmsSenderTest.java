package com.serv.services.sms;

import com.serv.common.SettingKey;
import com.serv.services.SettingsService;
import com.serv.services.config.SiteConfigService;
import com.serv.services.config.SmsAccount;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(OutputCaptureExtension.class)
class ConfiguredSmsSenderTest {

    private static final SmsSender.SmsMessage MESSAGE =
            new SmsSender.SmsMessage("+41791234567", "Venus: 123456", UUID.randomUUID());
    private static final SmsAccount REAL = new SmsAccount("aspsms", "KEY", "PASS", "Venus");
    private static final SmsAccount NONE = new SmsAccount("none", "", "", "Venus");

    private final SiteConfigService config = mock(SiteConfigService.class);
    private final SettingsService settings = mock(SettingsService.class);
    private final AspsmsClient aspsms = mock(AspsmsClient.class);

    private ConfiguredSmsSender sender(boolean testSettings) {
        return new ConfiguredSmsSender(config, settings, aspsms, testSettings);
    }

    @Test
    @DisplayName("Test environment: provider and switch are read at each SMS; otherwise the text goes to the logs")
    void testEnvironment(CapturedOutput output) throws Exception {
        var sender = sender(true);
        when(config.smsAccount()).thenReturn(REAL);
        when(settings.get(SettingKey.REAL_SMS)).thenReturn(0);
        sender.send(MESSAGE);
        assertThat(sender.name()).isEqualTo("log");
        verify(aspsms, never()).send(any(), any());
        assertThat(output).contains("SMS not sent", "123456").doesNotContain("791234567");

        when(settings.get(SettingKey.REAL_SMS)).thenReturn(1);
        sender.send(MESSAGE);
        assertThat(sender.name()).isEqualTo("aspsms");
        verify(aspsms, times(1)).send(REAL, MESSAGE);

        when(config.smsAccount()).thenReturn(NONE);
        sender.send(MESSAGE);
        verifyNoMoreInteractions(aspsms);
    }

    @Test
    @DisplayName("Production: real provider whatever the switch says; without one, refused and never logged")
    void production(CapturedOutput output) throws Exception {
        var sender = sender(false);
        when(config.smsAccount()).thenReturn(REAL);
        sender.send(MESSAGE);
        verify(aspsms).send(REAL, MESSAGE);

        for (SmsAccount unusable : new SmsAccount[]{NONE, new SmsAccount("aspsms", "KEY", "", "Venus")}) {
            when(config.smsAccount()).thenReturn(unusable);
            assertThatThrownBy(() -> sender.send(MESSAGE)).isInstanceOf(SmsSender.SmsException.class);
            assertThat(sender.name()).isEqualTo("none");
        }
        verifyNoInteractions(settings);
        assertThat(output).doesNotContain("123456");
    }
}
