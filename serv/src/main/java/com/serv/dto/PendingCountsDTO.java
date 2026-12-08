package com.serv.dto;

/**
 * What the admins still have to handle, shown as badges on the dashboard.
 *
 * @param minors advertisers whose birthdate gives an age under 18 (hidden profiles, not banned yet)
 */
public record PendingCountsDTO(long messages, long certifications, long reports, long minors, long comments, long total) {

    /** @param comments comments flagged by advertisers (Reports tab) */
    public static PendingCountsDTO of(long messages, long certifications, long reports, long minors, long comments) {
        return new PendingCountsDTO(messages, certifications, reports, minors, comments,
                messages + certifications + reports + minors + comments);
    }
}
