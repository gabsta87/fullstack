package com.directory.service;

import com.directory.config.DirectoryProperties;
import com.directory.model.Partner;
import com.directory.repository.PartnerRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HexFormat;
import java.util.Locale;

/**
 * Who may call the API: the Venus backend, recognized by its key.
 * <ul>
 *   <li>{@code DIRECTORY_API_KEY} set: that key, no pairing (manual setup).</li>
 *   <li>Otherwise the directory pairs with the first Venus that gives a one-time code. The code is only
 *       written in this service's logs and is valid for {@code directory.pairing-code-minutes}; after that,
 *       the next attempt is refused and a new code is logged (no restart needed). Venus sends its own random
 *       key with the code; only the key's SHA-256 is stored.</li>
 * </ul>
 */
@Slf4j
@Service
public class PairingService {

    /** No 0/O, 1/I/L: the code is read in a terminal and typed by hand. 12 characters: about 59 bits. */
    static final String CODE_ALPHABET = "ABCDEFGHJKMNPQRSTUVWXYZ23456789";
    static final int CODE_LENGTH = 12;
    /** Pairing attempts, all callers together: brute force is out of reach, typing mistakes are not. */
    private static final int MAX_ATTEMPTS = 10;
    private static final Duration ATTEMPTS_WINDOW = Duration.ofMinutes(10);

    private final PartnerRepository partners;
    private final byte[] environmentKey;
    private final Duration codeLifetime;
    private final Clock clock = Clock.systemUTC();
    private final SecureRandom random = new SecureRandom();
    private final RateLimiter attempts;
    /** True in the one-shot {@code reset-pairing} command: no code is announced (that process exits at once). */
    private final boolean resetCommand;

    /** SHA-256 of the paired key (null: not paired). Read on every request, hence cached. */
    private volatile byte[] partnerKeyHash;
    private String code;
    private Instant codeExpiresAt;

    public PairingService(PartnerRepository partners, DirectoryProperties properties,
                          @Value("${directory.reset-command:false}") boolean resetCommand) {
        this.partners = partners;
        this.resetCommand = resetCommand;
        String key = properties.apiKey() == null ? "" : properties.apiKey().trim();
        this.environmentKey = key.isEmpty() ? null : key.getBytes(StandardCharsets.UTF_8);
        this.codeLifetime = Duration.ofMinutes(properties.pairingCodeMinutes());
        this.attempts = new RateLimiter(MAX_ATTEMPTS, ATTEMPTS_WINDOW, clock);
        this.partnerKeyHash = partners.findById(Partner.SINGLE_ROW_ID)
                .map(p -> HexFormat.of().parseHex(p.getKeyHash())).orElse(null);
    }

    @EventListener(ApplicationReadyEvent.class)
    public void announce() {
        if (resetCommand) return;
        if (environmentKey != null) {
            log.info("PAIRING key given by DIRECTORY_API_KEY: no pairing");
        } else if (partnerKeyHash != null) {
            log.info("PAIRING paired with Venus");
        } else {
            synchronized (this) {
                newCode();
            }
        }
    }

    /** True for the key of the paired Venus (constant-time comparisons). */
    public boolean isValidKey(String given) {
        if (given == null) return false;
        byte[] givenBytes = given.getBytes(StandardCharsets.UTF_8);
        if (environmentKey != null) return MessageDigest.isEqual(environmentKey, givenBytes);
        byte[] expected = partnerKeyHash;
        return expected != null && MessageDigest.isEqual(expected, sha256(givenBytes));
    }

    /**
     * Pairs with the Venus giving the current code. 409: already paired (or key from the environment);
     * 429: too many attempts; 410: no valid code (a new one is logged); 403: wrong code.
     */
    @Transactional
    public synchronized Instant pair(String givenCode, String key) {
        if (environmentKey != null || partnerKeyHash != null) {
            log.warn("SECURITY pairing attempt while already paired");
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Already paired.");
        }
        if (!attempts.tryAcquire("pair")) {
            log.warn("SECURITY too many pairing attempts");
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "Too many attempts, wait a few minutes.");
        }
        Instant now = clock.instant();
        if (code == null || !now.isBefore(codeExpiresAt)) {
            log.warn("PAIRING attempt with an expired code");
            newCode();
            throw new ResponseStatusException(HttpStatus.GONE, "Code expired: a new one is in the directory's logs.");
        }
        if (!MessageDigest.isEqual(code.getBytes(StandardCharsets.UTF_8),
                normalize(givenCode).getBytes(StandardCharsets.UTF_8))) {
            log.warn("SECURITY wrong pairing code");
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Wrong code.");
        }
        Partner partner = new Partner();
        byte[] hash = sha256(key.getBytes(StandardCharsets.UTF_8));
        partner.setKeyHash(HexFormat.of().formatHex(hash));
        partner.setPairedAt(now.truncatedTo(ChronoUnit.MICROS));
        partner.setKeyChangedAt(partner.getPairedAt());
        partners.save(partner);
        partnerKeyHash = hash;
        code = null;
        codeExpiresAt = null;
        log.info("PAIRING done: Venus is paired");
        return partner.getPairedAt();
    }

    /** The paired Venus replaces its key (the request was authenticated with the current one). */
    @Transactional
    public synchronized void changeKey(String newKey) {
        Partner partner = partners.findById(Partner.SINGLE_ROW_ID).orElseThrow(() ->
                new ResponseStatusException(HttpStatus.CONFLICT, "The key comes from DIRECTORY_API_KEY."));
        byte[] hash = sha256(newKey.getBytes(StandardCharsets.UTF_8));
        partner.setKeyHash(HexFormat.of().formatHex(hash));
        partner.setKeyChangedAt(clock.instant().truncatedTo(ChronoUnit.MICROS));
        partners.save(partner);
        partnerKeyHash = hash;
        log.info("PAIRING key renewed by Venus");
    }

    /**
     * Forgets the paired Venus (command {@code reset-pairing}, e.g. after Venus lost its database): its key is
     * refused from now on. The running service must be restarted, it then writes a new pairing code.
     *
     * @return true if a pairing was removed
     */
    @Transactional
    public synchronized boolean reset() {
        boolean paired = partners.existsById(Partner.SINGLE_ROW_ID);
        partners.deleteById(Partner.SINGLE_ROW_ID);
        partnerKeyHash = null;
        log.warn("SECURITY pairing reset{}", paired ? ": the paired Venus is forgotten" : " (nothing was paired)");
        return paired;
    }

    /** The code is meant to be read in the logs: they are the only place it appears. */
    private void newCode() {
        StringBuilder sb = new StringBuilder(CODE_LENGTH);
        for (int i = 0; i < CODE_LENGTH; i++) sb.append(CODE_ALPHABET.charAt(random.nextInt(CODE_ALPHABET.length())));
        code = sb.toString();
        codeExpiresAt = clock.instant().plus(codeLifetime);
        log.info("PAIRING code {}-{}-{} (valid until {}): enter it with this directory's address in Venus, "
                        + "Administration tab", code.substring(0, 4), code.substring(4, 8), code.substring(8),
                codeExpiresAt.truncatedTo(ChronoUnit.MINUTES));
    }

    /** Typed by hand: case, spaces and dashes do not matter. */
    static String normalize(String given) {
        return given == null ? "" : given.toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]", "");
    }

    private static byte[] sha256(byte[] value) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(value);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }
}
