package com.serv.services;

import com.serv.common.SettingKey;
import com.serv.database.repositories.AppSettingRepository;
import com.serv.dto.SettingDTO;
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

    private SettingsService service(boolean testSettings, String provider) {
        when(repository.findAll()).thenReturn(List.of());
        when(repository.findById(any())).thenReturn(Optional.empty());
        return new SettingsService(repository, testSettings, provider);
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
        assertThat(service.all()).noneMatch(SettingDTO::testOnly).hasSize(SettingKey.values().length - 1);
        assertRefused(service, 0, 400);
        verify(repository, never()).save(any());
    }

    @Test
    @DisplayName("Test environment with ASPSMS: the switch is available, 0 or 1 only")
    void withProvider() {
        var service = service(true, "aspsms");
        assertThat(service.all()).filteredOn(SettingDTO::testOnly)
                .containsExactly(new SettingDTO("REAL_SMS", 1, 1, 0, 1, true, true));
        assertThat(service.update(Map.of("REAL_SMS", 0), UUID.randomUUID())).containsOnlyKeys(SettingKey.REAL_SMS);
        assertRefused(service, 2, 400);
        assertRefused(service, -1, 400);
    }

    @Test
    @DisplayName("Test environment without a provider: listed as unavailable, every change refused")
    void withoutProvider() {
        var service = service(true, "log");
        assertThat(service.all()).filteredOn(SettingDTO::testOnly).singleElement()
                .matches(s -> !s.available());
        assertRefused(service, 1, 409);
    }
}
