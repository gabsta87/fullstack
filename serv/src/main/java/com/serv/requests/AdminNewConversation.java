package com.serv.requests;

import com.serv.common.InputLimits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.UUID;

/** A message to another admin: added to their shared thread (started if needed). The subject is optional. */
public record AdminNewConversation(
        @NotNull UUID recipientId,
        @Size(max = InputLimits.SUPPORT_SUBJECT_MAX) String subject,
        @NotBlank @Size(max = InputLimits.SUPPORT_MESSAGE_MAX) String message
) {
}
