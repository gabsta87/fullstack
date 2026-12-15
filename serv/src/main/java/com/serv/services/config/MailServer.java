package com.serv.services.config;

/** An SMTP server and the address the emails are sent from. */
public record MailServer(String host, int port, String security, String username, String password, String sender) {

    /** Without the password: records print all their fields. */
    @Override
    public String toString() {
        return "MailServer[" + host + ":" + port + " " + security + "]";
    }
}
