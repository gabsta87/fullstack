package com.serv.services;

import com.serv.common.ConfigKey;
import com.serv.common.SettingKey;
import com.serv.database.repositories.AppSettingRepository;
import com.serv.dto.SettingDTO;
import com.serv.services.config.SiteConfigService;
import com.serv.services.config.SmsAccount;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class TestOnlySettingsTest {

    private final AppSettingRepository repository = mock(AppSettingRepository.class);

    private final SiteConfigService config = mock(SiteConfigService.class);

    private SettingsService service(boolean testSettings, String provider) {
        when(config.smsAccount()).thenReturn(new SmsAccount(provider, "KEY", "PASS", "Venus"));
        when(repository.findAll()).thenReturn(List.of());
        when(repository.findById(any())).thenReturn(Optional.empty());
        return new SettingsService(repository, config, testSettings);
    }

    private static void assertRefused(SettingsService service, int value, int status) {
        assertThatThrownBy(() -> service.update(Map.of("REAL_SMS", value), UUID.randomUUID()))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode().value()).isEqualTo(status));
    }

    @Test
    @DisplayName("Production: the test settings are neither listed nor accepted")
    void production() {
        var service = service(false, "aspsms");
        assertThat(service.all()).noneMatch(SettingDTO::testOnly).hasSize(SettingKey.values().length - 2);
        assertRefused(service, 0, 400);
        verify(repository, never()).save(any());
    }

    @Test
    @DisplayName("Test environment with ASPSMS: the switch is available, 0 or 1 only")
    void withProvider() {
        var service = service(true, "aspsms");
        assertThat(service.all()).filteredOn(SettingDTO::testOnly)
                .containsExactly(new SettingDTO("REAL_SMS", 1, 1, 0, 1, true, true),
                        new SettingDTO("REAL_MAIL", 0, 0, 0, 1, true, false));
        assertThat(service.update(Map.of("REAL_SMS", 0), UUID.randomUUID())).containsOnlyKeys(SettingKey.REAL_SMS);
        assertRefused(service, 2, 400);
        assertRefused(service, -1, 400);
    }

    @Test
    @DisplayName("Test environment without a provider: listed as unavailable, every change refused")
    void withoutProvider() {
        var service = service(true, "none");
        assertThat(service.all()).filteredOn(SettingDTO::testOnly).hasSize(2).noneMatch(SettingDTO::available);
        assertRefused(service, 1, 409);
    }

    @Test
    @DisplayName("Real emails: available once a mail server is saved in the dashboard, never in production")
    void realMail() {
        var service = service(true, "none");
        assertThatThrownBy(() -> service.update(Map.of("REAL_MAIL", 1), UUID.randomUUID()))
                .isInstanceOfSatisfying(ResponseStatusException.class, e -> assertThat(e.getStatusCode().value()).isEqualTo(409));
        when(config.isCustom(ConfigKey.Group.MAIL)).thenReturn(true);
        assertThat(service.update(Map.of("REAL_MAIL", 1), UUID.randomUUID())).containsOnlyKeys(SettingKey.REAL_MAIL);
        assertThatThrownBy(() -> service(false, "none").update(Map.of("REAL_MAIL", 1), UUID.randomUUID()))
                .isInstanceOfSatisfying(ResponseStatusException.class, e -> assertThat(e.getStatusCode().value()).isEqualTo(400));
    }
}
