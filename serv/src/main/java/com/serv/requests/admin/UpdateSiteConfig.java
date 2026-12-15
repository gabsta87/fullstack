package com.serv.requests.admin;

import com.serv.common.InputLimits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.Map;

/**
 * New configuration of one group, by key ({@code ConfigKey}, which checks each value).
 *
 * @param password the admin's own password (production only)
 */
public record UpdateSiteConfig(
        @NotNull @Size(max = 10) Map<@Size(max = 64) String, @Size(max = 500) String> values,
        @Size(max = InputLimits.PASSWORD_INPUT_MAX) String password) {

    /** Without the values: they may hold passwords. */
    @Override
    public String toString() {
        return "UpdateSiteConfig[...]";
    }
}
