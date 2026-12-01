package com.serv.requests;

import com.serv.common.InputLimits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** A user's new conversation with the admins: a subject and a first message. */
public record NewSupportTicket(
        @NotBlank @Size(max = InputLimits.SUPPORT_SUBJECT_MAX) String subject,
        @NotBlank @Size(max = InputLimits.SUPPORT_MESSAGE_MAX) String message
) {
}
