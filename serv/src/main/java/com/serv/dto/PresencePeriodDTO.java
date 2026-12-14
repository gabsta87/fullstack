package com.serv.dto;

import com.serv.database.entities.PresencePeriod;
import com.serv.database.entities.Worker;

import java.util.List;

/** A stay of the presence calendar (days as yyyy-MM-dd, both included) and its zone. */
public record PresencePeriodDTO(String start, String end, Integer zoneId, String zoneName) {

    public static PresencePeriodDTO from(PresencePeriod p) {
        return new PresencePeriodDTO(p.getStartDate().toString(), p.getEndDate().toString(),
                p.getZone().getId(), p.getZone().getName());
    }

    /** The stays not over yet: past days are never shown. */
    public static List<PresencePeriodDTO> upcoming(Worker w) {
        return w.upcomingPresence().stream().map(PresencePeriodDTO::from).toList();
    }
}
