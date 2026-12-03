package com.serv.requests;

import com.serv.common.InputLimits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.UUID;

/** A private conversation an admin starts with another admin. */
public record AdminNewConversation(
        @NotNull UUID recipientId,
        @NotBlank @Size(max = InputLimits.SUPPORT_SUBJECT_MAX) String subject,
        @NotBlank @Size(max = InputLimits.SUPPORT_MESSAGE_MAX) String message
) {
}
