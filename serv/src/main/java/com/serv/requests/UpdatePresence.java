package com.serv.requests;

import com.serv.common.PresenceCalendar;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.List;

/** The whole presence calendar of an advertiser (replaces the stays saved before; an empty list clears it). */
public record UpdatePresence(
        @NotNull @Size(max = PresenceCalendar.PERIODS_MAX) List<@NotNull @Valid Stay> periods
) {
    /** A stay: first and last day included (yyyy-MM-dd), in a zone (city or region). */
    public record Stay(
            @NotNull @Pattern(regexp = DATE) String start,
            @NotNull @Pattern(regexp = DATE) String end,
            @NotNull Integer zoneId
    ) {}

    public static final String DATE = "^\\d{4}-\\d{2}-\\d{2}$";
}
