package com.serv.services.config;

import lombok.Getter;
import org.springframework.http.HttpStatus;

/** A refusal the dashboard explains: {@code reason} is a fixed code, {@code field} the value concerned, if any. */
@Getter
public class ConfigRefusedException extends RuntimeException {

    private final HttpStatus status;
    private final String reason;
    private final String field;

    public ConfigRefusedException(HttpStatus status, String reason, String field) {
        super(reason);
        this.status = status;
        this.reason = reason;
        this.field = field;
    }

    public ConfigRefusedException(HttpStatus status, String reason) {
        this(status, reason, null);
    }
}
