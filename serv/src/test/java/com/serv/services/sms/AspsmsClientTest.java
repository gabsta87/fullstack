package com.serv.services.sms;

import com.serv.services.config.SmsAccount;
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
class AspsmsClientTest {

    private static final String URL = "https://sms.test";
    private static final String PASSWORD = "p+w&d=1";
    private static final SmsSender.SmsMessage MESSAGE =
            new SmsSender.SmsMessage("+41791234567", "Venus : votre code de vérification est 123456.", UUID.randomUUID());

    private static final SmsAccount ACCOUNT = new SmsAccount("aspsms", "KEY", PASSWORD, "Venus");

    private final RestClient.Builder builder = RestClient.builder();
    private MockRestServiceServer server;
    private AspsmsClient aspsms;

    @BeforeEach
    void setUp() {
        server = MockRestServiceServer.bindTo(builder).build();
        aspsms = new AspsmsClient(builder, new ObjectMapper(), URL);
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

        assertThatCode(() -> aspsms.send(ACCOUNT, MESSAGE)).doesNotThrowAnyException();
        server.verify();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{\"ErrorCode\":3,\"ErrorDescription\":\"Authorization failed\"}", // answered with HTTP 200
            "{\"ErrorCode\":\"1\"}", "{}", "[]", "0", "", "<html>maintenance</html>"})
    @DisplayName("HTTP 200 without ErrorCode 1 is a refusal, even when the answer cannot be read")
    void refusedWithHttp200(String answer) {
        server.expect(method(HttpMethod.POST)).andRespond(withSuccess(answer, MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> aspsms.send(ACCOUNT, MESSAGE)).isInstanceOf(SmsSender.SmsException.class)
                .hasMessageContaining("refused");
    }

    @Test
    @DisplayName("Server error or network failure: refused, without the credentials, the number or the code in the error")
    void unreachable() {
        server.expect(method(HttpMethod.POST)).andRespond(withServerError());
        assertNothingSecret(catchThrowable(() -> aspsms.send(ACCOUNT, MESSAGE)));

        server.reset();
        server.expect(method(HttpMethod.POST))
                .andRespond(withException(new IOException(URL + "?Userkey=KEY&Password=" + PASSWORD)));
        assertNothingSecret(catchThrowable(() -> aspsms.send(ACCOUNT, MESSAGE)));
    }

    private static void assertNothingSecret(Throwable error) {
        assertThat(error).isInstanceOf(SmsSender.SmsException.class).hasNoCause();
        assertThat(error.getMessage()).doesNotContain("KEY", PASSWORD, "Password=", "791234567", "123456");
    }

    @Test
    @DisplayName("Credentials check: known, unknown, or no answer to trust")
    void accepts() throws Exception {
        String check = URL + "/CheckUserCredentials?Userkey=KEY&Password=p%2Bw%26d%3D1";
        server.expect(requestTo(check)).andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess("{\"ErrorCode\":1}", MediaType.APPLICATION_JSON));
        server.expect(requestTo(check)).andRespond(withSuccess("{\"ErrorCode\":3}", MediaType.APPLICATION_JSON));
        server.expect(requestTo(check)).andRespond(withSuccess("<html>", MediaType.TEXT_HTML));
        assertThat(aspsms.accepts(ACCOUNT)).isTrue();
        assertThat(aspsms.accepts(ACCOUNT)).isFalse();
        assertNothingSecret(catchThrowable(() -> aspsms.accepts(ACCOUNT)));
    }
}
