package com.serv.dto;

import com.serv.common.ConfigKey;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The site's configuration for the dashboard. Secrets are never included: only whether there is one.
 *
 * @param passwordRequired the admin must type their own password to change it (production)
 */
public record SiteConfigDTO(boolean passwordRequired, List<GroupDTO> groups) {

    /**
     * @param custom  saved in the dashboard; false: the server's own configuration is in use
     * @param secrets for each secret, whether one is set
     */
    public record GroupDTO(String group, boolean custom, Map<String, String> values, Map<String, Boolean> secrets) {

        public static GroupDTO of(ConfigKey.Group group, boolean custom, Map<ConfigKey, String> current) {
            Map<String, String> values = new LinkedHashMap<>();
            Map<String, Boolean> secrets = new LinkedHashMap<>();
            current.forEach((key, value) -> {
                if (key.secret()) secrets.put(key.name(), !value.isEmpty());
                else values.put(key.name(), value);
            });
            return new GroupDTO(group.name(), custom, values, secrets);
        }
    }
}
