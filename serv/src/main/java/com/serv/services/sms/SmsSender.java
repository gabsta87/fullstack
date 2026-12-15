package com.serv.services.sms;

import java.util.UUID;

/**
 * Sends a text message. One implementation is active, chosen by {@code app.sms.provider} ({@code none} by default):
 * changing provider means adding an implementation, nothing else.
 */
public interface SmsSender {

    /** A message to one number (E.164), sent for the account {@code accountId} (for the logs, never the number). */
    record SmsMessage(String to, String text, UUID accountId) {}

    /** @throws SmsException the provider refused or could not be reached: nothing was sent */
    void send(SmsMessage message) throws SmsException;

    /** Provider name, for the logs. */
    String name();

    class SmsException extends Exception {
        public SmsException(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
