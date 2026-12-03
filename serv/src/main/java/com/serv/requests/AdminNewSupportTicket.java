package com.serv.requests;

import com.serv.common.InputLimits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.UUID;

/** A conversation an admin starts with a visitor or an advertiser (e.g. about a report): the admin writes first. */
public record AdminNewSupportTicket(
        @NotNull UUID userId,
        @NotBlank @Size(max = InputLimits.SUPPORT_SUBJECT_MAX) String subject,
        @NotBlank @Size(max = InputLimits.SUPPORT_MESSAGE_MAX) String message
) {
}
