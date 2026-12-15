package com.serv.dto;

import com.serv.common.SettingKey;

/**
 * A setting with its current value and the range the admins may choose from.
 *
 * @param testOnly  only exists on test environments (shown apart from the site's real settings)
 * @param available false when this server cannot apply it (e.g. real SMS without a provider): read-only
 */
public record SettingDTO(String key, int value, int defaultValue, int min, int max, boolean testOnly, boolean available) {

    public static SettingDTO of(SettingKey key, int value, boolean available) {
        return new SettingDTO(key.name(), value, key.defaultValue(), key.min(), key.max(), key.testOnly(), available);
    }
}
