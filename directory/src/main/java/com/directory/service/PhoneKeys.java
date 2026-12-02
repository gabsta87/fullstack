package com.directory.service;

import com.directory.config.DirectoryProperties;
import org.springframework.stereotype.Component;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.HexFormat;

/**
 * Turns the phone hash sent by Venus into the stored key: HMAC-SHA256 with this service's secret.
 * The browser already hashed the number (Venus never sees it in clear); that first hash alone could be
 * reversed by trying every number, this second, keyed one cannot without the secret.
 */
@Component
public class PhoneKeys {

    private static final String ALGORITHM = "HmacSHA256";
    private final SecretKeySpec key;

    public PhoneKeys(DirectoryProperties properties) {
        this.key = new SecretKeySpec(properties.hashKey().getBytes(StandardCharsets.UTF_8), ALGORITHM);
    }

    public String keyOf(String phoneHash) {
        try {
            Mac mac = Mac.getInstance(ALGORITHM);
            mac.init(key);
            return HexFormat.of().formatHex(mac.doFinal(phoneHash.getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("HMAC-SHA256 unavailable", e);
        }
    }
}
