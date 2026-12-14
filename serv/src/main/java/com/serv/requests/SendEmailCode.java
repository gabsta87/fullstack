package com.serv.requests;

import com.serv.common.InputLimits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** A new email address (it replaces the current one once the code sent to it is typed) and the current password. */
public record SendEmailCode(
        @NotBlank @Size(max = InputLimits.EMAIL_MAX) String email,
        @NotBlank @Size(max = InputLimits.PASSWORD_INPUT_MAX) String oldPassword
) { }
