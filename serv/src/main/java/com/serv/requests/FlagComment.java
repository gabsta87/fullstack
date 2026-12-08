package com.serv.requests;

import com.serv.common.InputLimits;
import jakarta.validation.constraints.Size;

/** Why the advertiser flags a comment of their profile (optional). */
public record FlagComment(@Size(max = InputLimits.REASON_MAX) String reason) {
}
