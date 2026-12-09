package com.serv.common;

import org.springframework.http.HttpStatus;

/**
 * A refused request whose message is meant for the client: answered {@code {"error": message}} with the status
 * (GlobalExceptionHandler). Thrown by services; the message must never carry internal details.
 */
public class ApiException extends RuntimeException {

    private final HttpStatus status;

    public ApiException(HttpStatus status, String message) {
        super(message);
        this.status = status;
    }

    public HttpStatus getStatus() {
        return status;
    }
}
