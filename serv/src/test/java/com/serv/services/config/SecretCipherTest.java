package com.serv.services.config;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SecretCipherTest {

    private final SecretCipher cipher = new SecretCipher("a-server-secret");

    @Test
    @DisplayName("Round trip; the same secret never gives the same text twice")
    void roundTrip() {
        String a = cipher.encrypt("MAIL_PASSWORD", "pässword");
        assertThat(a).doesNotContain("pässword").isNotEqualTo(cipher.encrypt("MAIL_PASSWORD", "pässword"));
        assertThat(cipher.decrypt("MAIL_PASSWORD", a)).contains("pässword");
    }

    @Test
    @DisplayName("Another key, another name, a changed or unreadable text: nothing, and no exception")
    void refused() {
        String a = cipher.encrypt("MAIL_PASSWORD", "secret");
        assertThat(new SecretCipher("another-secret").decrypt("MAIL_PASSWORD", a)).isEmpty();
        assertThat(cipher.decrypt("ASPSMS_PASSWORD", a)).isEmpty();
        assertThat(cipher.decrypt("MAIL_PASSWORD", (a.charAt(0) == 'A' ? "B" : "A") + a.substring(1))).isEmpty();
        assertThat(cipher.decrypt("MAIL_PASSWORD", "not base64 !")).isEmpty();
        assertThat(cipher.decrypt("MAIL_PASSWORD", "")).isEmpty();
        assertThatThrownBy(() -> new SecretCipher(" ")).isInstanceOf(IllegalStateException.class);
    }
}
