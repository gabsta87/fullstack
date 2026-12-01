package com.serv.requests;

import com.serv.common.InputLimits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** A message added to an existing support ticket (by its author or by an admin). */
public record SupportMessageRequest(
        @NotBlank @Size(max = InputLimits.SUPPORT_MESSAGE_MAX) String content
) {
}
