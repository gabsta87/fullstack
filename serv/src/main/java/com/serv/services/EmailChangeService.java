package com.serv.services;

import com.serv.database.entities.Email;
import com.serv.database.entities.VenusUser;
import com.serv.database.repositories.UserRepository;
import com.serv.dto.EmailChangeDTO;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

/**
 * Changing the account's email address, the same way as the advertisers' phone number: the new address gets a
 * 6-digit code and replaces the current one only once the code is typed (a typo never locks the account). Asking
 * for a code needs the current password; the previous address is told once the change is done. Neither the code
 * nor an address is logged.
 */
@Slf4j
@Service
@RequiredArgsConstructor
@Transactional
public class EmailChangeService {

    public static final Duration CODE_VALIDITY = Duration.ofMinutes(30);
    public static final Duration RESEND_DELAY = Duration.ofMinutes(1);
    public static final int MAX_ATTEMPTS = 5;

    private final UserRepository userRepository;
    private final AbuseProtectionService abuseProtection;
    private final PasswordEncoder passwordEncoder;
    private final EmailTemplates emailTemplates;
    private final MailService mailService;
    private final AccountNotificationService accountNotificationService;
    private final SecureRandom random = new SecureRandom();

    /** A refusal the page explains: {@code reason} is a fixed code, {@code attemptsLeft} only for a wrong code. */
    @Getter
    public static class EmailChangeException extends RuntimeException {
        private final HttpStatus status;
        private final String reason;
        private final Integer attemptsLeft;

        EmailChangeException(HttpStatus status, String reason, Integer attemptsLeft) {
            super(reason);
            this.status = status;
            this.reason = reason;
            this.attemptsLeft = attemptsLeft;
        }

        EmailChangeException(HttpStatus status, String reason) {
            this(status, reason, null);
        }
    }

    @Transactional(readOnly = true)
    public EmailChangeDTO state(VenusUser user) {
        return EmailChangeDTO.from(load(user.getId()));
    }

    /** Sends a code to the new address; the current one stays until the code is typed. */
    public EmailChangeDTO sendCode(String typed, String oldPassword, VenusUser current) {
        VenusUser user = load(current.getId());
        if (!user.checkPassword(oldPassword)) {
            log.warn("SECURITY email change refused for account {}: wrong password", user.getId());
            throw new EmailChangeException(HttpStatus.UNAUTHORIZED, "WRONG_PASSWORD");
        }
        if (!Email.isValid(typed)) throw new EmailChangeException(HttpStatus.BAD_REQUEST, "INVALID");
        String address = Email.normalize(typed);
        if (address.equals(user.getEmail().getValue())) throw new EmailChangeException(HttpStatus.CONFLICT, "SAME");
        if (userRepository.findByEmail(address).isPresent()) throw new EmailChangeException(HttpStatus.CONFLICT, "TAKEN");
        Instant now = Instant.now();
        if (user.getEmailCodeSentAt() != null && user.getEmailCodeSentAt().plus(RESEND_DELAY).isAfter(now)) {
            throw new EmailChangeException(HttpStatus.TOO_MANY_REQUESTS, "WAIT");
        }
        if (!abuseProtection.tryEmailChangeCode(user.getId())) {
            log.warn("SECURITY email change code refused for account {}: limit reached", user.getId());
            throw new EmailChangeException(HttpStatus.TOO_MANY_REQUESTS, "LIMIT");
        }

        String code = String.format("%06d", random.nextInt(1_000_000));
        user.setPendingEmail(address);
        user.setEmailCodeHash(passwordEncoder.encode(code));
        user.setEmailCodeSentAt(now);
        user.setEmailCodeExpiresAt(now.plus(CODE_VALIDITY));
        user.setEmailCodeAttempts(0);
        VenusUser saved = userRepository.save(user);
        EmailTemplates.RenderedEmail email = emailTemplates.renderEmailCode(code, CODE_VALIDITY.toMinutes(),
                LocaleContextHolder.getLocale());
        mailService.sendHtmlMessage(new Email(address), email.subject(), email.html());
        log.info("Email change code sent for account {}", user.getId());
        return EmailChangeDTO.from(saved);
    }

    /**
     * The code received: the waiting address becomes the account's. Other sessions are closed (the caller gets a
     * new token) and the previous address is told. A wrong code is counted even though the request is refused.
     */
    @Transactional(noRollbackFor = EmailChangeException.class)
    public VenusUser confirm(String code, VenusUser current) {
        VenusUser user = load(current.getId());
        if (user.getPendingEmail() == null || user.getEmailCodeHash() == null) {
            throw new EmailChangeException(HttpStatus.NOT_FOUND, "NO_CODE");
        }
        if (user.getEmailCodeExpiresAt() == null || user.getEmailCodeExpiresAt().isBefore(Instant.now())
                || user.getEmailCodeAttempts() >= MAX_ATTEMPTS) {
            throw new EmailChangeException(HttpStatus.GONE, "EXPIRED");
        }
        if (code == null || !passwordEncoder.matches(code.strip(), user.getEmailCodeHash())) {
            user.setEmailCodeAttempts(user.getEmailCodeAttempts() + 1);
            userRepository.save(user);
            int left = MAX_ATTEMPTS - user.getEmailCodeAttempts();
            if (left == 0) log.warn("SECURITY email change of account {}: too many wrong codes", user.getId());
            throw new EmailChangeException(HttpStatus.BAD_REQUEST, left == 0 ? "EXPIRED" : "WRONG_CODE", left);
        }
        String address = user.getPendingEmail();
        if (userRepository.findByEmail(address).isPresent()) {
            // Taken by an account created meanwhile
            user.clearPendingEmail();
            userRepository.save(user);
            throw new EmailChangeException(HttpStatus.CONFLICT, "TAKEN");
        }
        Email previous = user.getEmail();
        user.setEmail(new Email(address));
        user.clearPendingEmail();
        user.revokeTokens();
        VenusUser saved = userRepository.save(user);
        accountNotificationService.emailChanged(previous);
        log.info("Email changed for account {}: confirmed by code, other sessions revoked", user.getId());
        return saved;
    }

    /** Gives up the address waiting for its code (the current one stays). */
    public EmailChangeDTO cancel(VenusUser current) {
        VenusUser user = load(current.getId());
        // The delay between two codes still applies: cancelling must not allow sending at once again
        Instant sentAt = user.getEmailCodeSentAt();
        user.clearPendingEmail();
        user.setEmailCodeSentAt(sentAt);
        return EmailChangeDTO.from(userRepository.save(user));
    }

    private VenusUser load(UUID id) {
        return userRepository.findById(id).orElseThrow(() -> new EmailChangeException(HttpStatus.NOT_FOUND, "NO_ACCOUNT"));
    }
}
