package com.serv.services.sms;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

/** Against a fake server: the tests never call ASPSMS. */
class AspsmsSmsSenderTest {

    private static final String URL = "https://sms.test";
    private static final String PASSWORD = "p+w&d=1";
    private static final SmsSender.SmsMessage MESSAGE =
            new SmsSender.SmsMessage("+41791234567", "Venus : votre code de vérification est 123456.", UUID.randomUUID());

    private final RestClient.Builder builder = RestClient.builder();
    private MockRestServiceServer server;
    private AspsmsSmsSender sender;

    @BeforeEach
    void setUp() {
        server = MockRestServiceServer.bindTo(builder).build();
        sender = new AspsmsSmsSender(builder, new ObjectMapper(), URL, "KEY", PASSWORD, "Venus");
    }

    @Test
    @DisplayName("The SMS is sent once, with the E.164 number, the sender name and encoded credentials")
    void sends() {
        server.expect(requestTo(URL + "/ASPSMSSendSMS?Userkey=KEY&Password=p%2Bw%26d%3D1"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(content().json("""
                        {"Operation":"SendTextSMS","Originator":"Venus",
                         "MessageData":"Venus : votre code de vérification est 123456.",
                         "Recipients":[{"PhoneNumber":"+41791234567"}]}"""))
                .andRespond(withSuccess("{\"ErrorCode\":1,\"ErrorDescription\":\"OK\"}", MediaType.APPLICATION_JSON));

        assertThatCode(() -> sender.send(MESSAGE)).doesNotThrowAnyException();
        server.verify();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{\"ErrorCode\":3,\"ErrorDescription\":\"Authorization failed\"}", // answered with HTTP 200
            "{\"ErrorCode\":\"1\"}", "{}", "[]", "0", "", "<html>maintenance</html>"})
    @DisplayName("HTTP 200 without ErrorCode 1 is a refusal, even when the answer cannot be read")
    void refusedWithHttp200(String answer) {
        server.expect(method(HttpMethod.POST)).andRespond(withSuccess(answer, MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> sender.send(MESSAGE)).isInstanceOf(SmsSender.SmsException.class)
                .hasMessageContaining("refused");
    }

    @Test
    @DisplayName("Server error or network failure: refused, without the credentials, the number or the code in the error")
    void unreachable() {
        server.expect(method(HttpMethod.POST)).andRespond(withServerError());
        assertNothingSecret(catchThrowable(() -> sender.send(MESSAGE)));

        server.reset();
        server.expect(method(HttpMethod.POST))
                .andRespond(withException(new IOException(URL + "?Userkey=KEY&Password=" + PASSWORD)));
        assertNothingSecret(catchThrowable(() -> sender.send(MESSAGE)));
    }

    private static void assertNothingSecret(Throwable error) {
        assertThat(error).isInstanceOf(SmsSender.SmsException.class).hasNoCause();
        assertThat(error.getMessage()).doesNotContain("KEY", PASSWORD, "Password=", "791234567", "123456");
    }

    @Test
    @DisplayName("Missing credentials or a sender name over 11 characters stop the startup")
    void configuration() {
        var json = new ObjectMapper();
        assertThatThrownBy(() -> new AspsmsSmsSender(json, URL, "", PASSWORD, "Venus"))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("ASPSMS_USERKEY");
        assertThatThrownBy(() -> new AspsmsSmsSender(json, URL, "KEY", " ", "Venus"))
                .isInstanceOf(IllegalStateException.class).hasMessageNotContaining("KEY,");
        assertThatThrownBy(() -> new AspsmsSmsSender(json, URL, "KEY", PASSWORD, "TwelveLetter"))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("11");
    }
}
