package com.serv.services.sms;

import com.serv.services.config.SmsAccount;
import com.serv.services.sms.SmsSender.SmsException;
import com.serv.services.sms.SmsSender.SmsMessage;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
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
 * The ASPSMS WebAPI (https://webapi.aspsms.com). It answers HTTP 200 even when it refuses: only {@code ErrorCode} 1
 * means accepted. It takes the credentials in the query string, so the address called never goes into an exception
 * or a log. No retry: each SMS is paid, and after a timeout it may already be on its way (the advertiser can ask for
 * another code).
 */
@Component
public class AspsmsClient {

    private static final int ACCEPTED = 1;
    private static final int WRONG_CREDENTIALS = 3;
    private static final String CREDENTIALS = "?Userkey={userkey}&Password={password}";

    private final RestClient client;
    private final ObjectMapper json;

    @Autowired
    public AspsmsClient(ObjectMapper json, @Value("${app.sms.aspsms.url}") String url) {
        this(RestClient.builder().requestFactory(timeouts()), json, url);
    }

    AspsmsClient(RestClient.Builder builder, ObjectMapper json, String url) {
        this.client = builder.baseUrl(url).build();
        this.json = json;
    }

    private static SimpleClientHttpRequestFactory timeouts() {
        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(5));
        factory.setReadTimeout(Duration.ofSeconds(10));
        return factory;
    }

    public void send(SmsAccount account, SmsMessage message) throws SmsException {
        int code = errorCode(client.post()
                .uri("/ASPSMSSendSMS" + CREDENTIALS, account.userkey(), account.password())
                .contentType(MediaType.APPLICATION_JSON)
                .body(json.writeValueAsString(Map.of(
                        "Operation", "SendTextSMS",
                        "Originator", account.sender(),
                        "MessageData", message.text(),
                        "Recipients", List.of(Map.of("PhoneNumber", message.to()))))));
        // The code alone: the description comes from outside and could repeat the number
        if (code != ACCEPTED) throw new SmsException("ASPSMS refused the SMS (ErrorCode " + code + ")", null);
    }

    /** True if ASPSMS knows these credentials (free, nothing is sent). */
    public boolean accepts(SmsAccount account) throws SmsException {
        int code = errorCode(client.get().uri("/CheckUserCredentials" + CREDENTIALS, account.userkey(), account.password()));
        if (code != ACCEPTED && code != WRONG_CREDENTIALS) {
            throw new SmsException("ASPSMS could not check the credentials (ErrorCode " + code + ")", null);
        }
        return code == ACCEPTED;
    }

    /** The result of the call; -1 when the answer cannot be read. */
    private int errorCode(RestClient.RequestHeadersSpec<?> request) throws SmsException {
        String body;
        try {
            body = request.accept(MediaType.APPLICATION_JSON).retrieve().body(String.class);
        } catch (RestClientException e) {
            // Neither the message nor the cause: they may hold the address, with the credentials
            throw new SmsException("ASPSMS could not be reached (" + e.getClass().getSimpleName() + ")", null);
        }
        if (body == null) return -1;
        try {
            JsonNode node = json.readTree(body).path("ErrorCode");
            return node.isInt() ? node.intValue() : -1;
        } catch (RuntimeException e) {
            return -1;
        }
    }
}
