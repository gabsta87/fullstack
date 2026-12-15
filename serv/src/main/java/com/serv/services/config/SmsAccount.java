package com.serv.services.config;

/** The SMS provider in use ("none" or "aspsms"), its credentials and the sender name. */
public record SmsAccount(String provider, String userkey, String password, String sender) {

    /** True when real SMS can be sent with it. */
    public boolean usable() {
        return "aspsms".equals(provider) && !userkey.isBlank() && !password.isBlank();
    }

    /** Without the credentials: records print all their fields. */
    @Override
    public String toString() {
        return "SmsAccount[" + provider + "]";
    }
}
