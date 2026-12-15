package com.serv.services.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.Cipher;
import javax.crypto.Mac;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.Optional;

/**
 * Encrypts the passwords kept in the database (AES-256-GCM): a copy of the database alone does not give them away.
 * The key is derived from {@code app.jwt.secret}, which stays in the server's configuration. After a change of that
 * secret the stored passwords cannot be read any more and must be typed again in the dashboard.
 */
@Component
public class SecretCipher {

    private static final int IV_BYTES = 12;
    private static final int TAG_BITS = 128;

    private final SecretKey key;
    private final SecureRandom random = new SecureRandom();

    public SecretCipher(@Value("${app.jwt.secret:}") String serverSecret) {
        if (serverSecret.isBlank()) throw new IllegalStateException("app.jwt.secret is needed to encrypt the site configuration");
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(serverSecret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            // Its own label: this key is never the one that signs the sessions
            key = new SecretKeySpec(mac.doFinal("venus/site-config/v1".getBytes(StandardCharsets.UTF_8)), "AES");
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    /** @param name what is encrypted: a value copied to another name cannot be decrypted */
    public String encrypt(String name, String plain) {
        try {
            byte[] iv = new byte[IV_BYTES];
            random.nextBytes(iv);
            byte[] sealed = cipher(Cipher.ENCRYPT_MODE, iv, name).doFinal(plain.getBytes(StandardCharsets.UTF_8));
            return Base64.getEncoder().encodeToString(ByteBuffer.allocate(iv.length + sealed.length).put(iv).put(sealed).array());
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Encryption failed", e);
        }
    }

    /** Empty when the value was changed or encrypted with another key. */
    public Optional<String> decrypt(String name, String stored) {
        try {
            ByteBuffer data = ByteBuffer.wrap(Base64.getDecoder().decode(stored));
            if (data.remaining() <= IV_BYTES) return Optional.empty();
            byte[] iv = new byte[IV_BYTES];
            data.get(iv);
            byte[] sealed = new byte[data.remaining()];
            data.get(sealed);
            return Optional.of(new String(cipher(Cipher.DECRYPT_MODE, iv, name).doFinal(sealed), StandardCharsets.UTF_8));
        } catch (GeneralSecurityException | IllegalArgumentException e) {
            return Optional.empty();
        }
    }

    private Cipher cipher(int mode, byte[] iv, String name) throws GeneralSecurityException {
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(mode, key, new GCMParameterSpec(TAG_BITS, iv));
        cipher.updateAAD(name.getBytes(StandardCharsets.UTF_8));
        return cipher;
    }
}
