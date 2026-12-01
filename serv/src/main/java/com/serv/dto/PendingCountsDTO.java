package com.serv.dto;

/** What the admins still have to handle, shown as badges on the dashboard. */
public record PendingCountsDTO(long messages, long certifications, long reports, long total) {

    public static PendingCountsDTO of(long messages, long certifications, long reports) {
        return new PendingCountsDTO(messages, certifications, reports, messages + certifications + reports);
    }
}
