package com.serv.services.sms;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.time.Duration;
import java.util.List;
import java.util.Map;

/**
 * Real SMS through ASPSMS ({@code app.sms.provider=aspsms}, WebAPI documented on https://webapi.aspsms.com).
 * The API answers HTTP 200 even when it refuses: only {@code ErrorCode} 1 means the SMS was accepted. It takes the
 * credentials in the query string, so the address called never goes into an exception or a log. No retry: each SMS
 * is paid, and after a timeout it may already be on its way (the advertiser can ask for another code).
 */
@Slf4j
@Component
@ConditionalOnProperty(name = "app.sms.provider", havingValue = "aspsms")
public class AspsmsSmsSender implements SmsSender {

    private static final int ACCEPTED = 1;
    private static final int SENDER_MAX_LENGTH = 11;

    private final RestClient client;
    private final ObjectMapper json;
    private final String userkey;
    private final String password;
    private final String sender;

    @Autowired
    public AspsmsSmsSender(ObjectMapper json,
                           @Value("${app.sms.aspsms.url}") String url,
                           @Value("${app.sms.aspsms.userkey}") String userkey,
                           @Value("${app.sms.aspsms.password}") String password,
                           @Value("${app.sms.sender}") String sender) {
        this(RestClient.builder().requestFactory(timeouts()), json, url, userkey, password, sender);
    }

    AspsmsSmsSender(RestClient.Builder builder, ObjectMapper json, String url, String userkey, String password,
                    String sender) {
        if (userkey.isBlank() || password.isBlank()) {
            throw new IllegalStateException("app.sms.provider=aspsms needs ASPSMS_USERKEY and ASPSMS_PASSWORD");
        }
        if (sender.isBlank() || sender.length() > SENDER_MAX_LENGTH) {
            throw new IllegalStateException("app.sms.sender must have 1 to " + SENDER_MAX_LENGTH + " characters");
        }
        this.client = builder.baseUrl(url).build();
        this.json = json;
        this.userkey = userkey;
        this.password = password;
        this.sender = sender;
        log.info("SMS provider: aspsms (real SMS, sender '{}')", sender);
    }

    private static SimpleClientHttpRequestFactory timeouts() {
        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(5));
        factory.setReadTimeout(Duration.ofSeconds(10));
        return factory;
    }

    @Override
    public void send(SmsMessage message) throws SmsException {
        String body;
        try {
            body = client.post()
                    .uri("/ASPSMSSendSMS?Userkey={userkey}&Password={password}", userkey, password)
                    .contentType(MediaType.APPLICATION_JSON)
                    .accept(MediaType.APPLICATION_JSON)
                    .body(json.writeValueAsString(Map.of(
                            "Operation", "SendTextSMS",
                            "Originator", sender,
                            "MessageData", message.text(),
                            "Recipients", List.of(Map.of("PhoneNumber", message.to())))))
                    .retrieve()
                    .body(String.class);
        } catch (RestClientException e) {
            // Neither the message nor the cause: they may hold the address, with the credentials
            throw new SmsException("ASPSMS could not be reached (" + e.getClass().getSimpleName() + ")", null);
        }
        int code = errorCode(body);
        if (code != ACCEPTED) {
            // The code alone: the description comes from outside and could repeat the number
            throw new SmsException("ASPSMS refused the SMS (ErrorCode " + code + ")", null);
        }
    }

    /** The result of the API; -1 when the answer cannot be read. */
    private int errorCode(String body) {
        if (body == null) return -1;
        try {
            JsonNode node = json.readTree(body).path("ErrorCode");
            return node.isInt() ? node.intValue() : -1;
        } catch (RuntimeException e) {
            return -1;
        }
    }

    @Override
    public String name() {
        return "aspsms";
    }
}
