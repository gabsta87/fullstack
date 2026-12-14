package com.serv.services.worker;

import com.serv.common.PhoneNumbers;
import com.serv.database.entities.Worker;
import com.serv.database.repositories.WorkerRepository;
import com.serv.dto.WorkerFullProfileDTO;
import com.serv.services.AbuseProtectionService;
import com.serv.services.sms.SmsSender;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.MessageSource;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;

/**
 * The advertiser's phone number, confirmed with a 6-digit code received by SMS (required to publish the profile).
 * A new number is stored only once its code is typed: until then the current number stays. The site pays the SMS,
 * so sending is limited ({@link AbuseProtectionService#tryVerificationSms}, a minute between two codes) and only
 * mobile numbers of {@link PhoneNumbers#SMS_REGIONS} are accepted. Neither the code nor the number is logged.
 */
@Slf4j
@Service
@RequiredArgsConstructor
@Transactional
public class PhoneVerificationService {

    public static final Duration CODE_VALIDITY = Duration.ofMinutes(10);
    public static final Duration RESEND_DELAY = Duration.ofMinutes(1);
    public static final int MAX_ATTEMPTS = 5;
    private static final Set<String> LANGUAGES = Set.of("en", "fr", "de", "es", "pt", "it", "ru", "ua", "ar");

    private final WorkerAccounts accounts;
    private final WorkerRepository workerRepository;
    private final AbuseProtectionService abuseProtection;
    private final SmsSender smsSender;
    private final PasswordEncoder passwordEncoder;
    private final MessageSource messageSource;
    private final SecureRandom random = new SecureRandom();

    /** A refusal the page explains: {@code reason} is a fixed code, {@code attemptsLeft} only for a wrong code. */
    @Getter
    public static class PhoneVerificationException extends RuntimeException {
        private final HttpStatus status;
        private final String reason;
        private final Integer attemptsLeft;

        PhoneVerificationException(HttpStatus status, String reason, Integer attemptsLeft) {
            super(reason);
            this.status = status;
            this.reason = reason;
            this.attemptsLeft = attemptsLeft;
        }

        PhoneVerificationException(HttpStatus status, String reason) {
            this(status, reason, null);
        }
    }

    /** Sends a code to this number (typed form accepted, same reading as the profile and the directory). */
    public WorkerFullProfileDTO sendCode(String typed, String language, String ip, Worker user) {
        String number = PhoneNumbers.normalize(typed)
                .orElseThrow(() -> new PhoneVerificationException(HttpStatus.BAD_REQUEST, "INVALID"));
        PhoneNumbers.smsRefusal(number).ifPresent(refusal -> {
            throw new PhoneVerificationException(HttpStatus.UNPROCESSABLE_CONTENT, refusal.name());
        });
        Worker worker = accounts.load(user);
        if (worker.isPhoneVerified() && number.equals(worker.getPhone())) {
            throw new PhoneVerificationException(HttpStatus.CONFLICT, "ALREADY_VERIFIED");
        }
        Instant now = Instant.now();
        if (worker.getPhoneCodeSentAt() != null && worker.getPhoneCodeSentAt().plus(RESEND_DELAY).isAfter(now)) {
            throw new PhoneVerificationException(HttpStatus.TOO_MANY_REQUESTS, "WAIT");
        }
        if (!abuseProtection.tryVerificationSms(worker.getId(), number, ip)) {
            log.warn("SECURITY verification SMS refused for account {}: limit reached", worker.getId());
            throw new PhoneVerificationException(HttpStatus.TOO_MANY_REQUESTS, "LIMIT");
        }

        String code = String.format("%06d", random.nextInt(1_000_000));
        try {
            smsSender.send(new SmsSender.SmsMessage(number, text(code, language), worker.getId()));
        } catch (SmsSender.SmsException e) {
            log.error("Verification SMS for account {} not sent by {}", worker.getId(), smsSender.name(), e);
            throw new PhoneVerificationException(HttpStatus.SERVICE_UNAVAILABLE, "NOT_SENT");
        }
        worker.setPendingPhone(number);
        worker.setPhoneCodeHash(passwordEncoder.encode(code));
        worker.setPhoneCodeSentAt(now);
        worker.setPhoneCodeExpiresAt(now.plus(CODE_VALIDITY));
        worker.setPhoneCodeAttempts(0);
        log.info("Verification SMS sent for account {} by {}", worker.getId(), smsSender.name());
        return WorkerFullProfileDTO.from(workerRepository.save(worker));
    }

    /**
     * The code received: the waiting number becomes the profile's number, verified. A wrong code is counted even
     * though the request is refused (no rollback for these refusals).
     */
    @Transactional(noRollbackFor = PhoneVerificationException.class)
    public WorkerFullProfileDTO confirm(String code, Worker user) {
        Worker worker = accounts.loadWithPhotos(user);
        if (worker.getPendingPhone() == null || worker.getPhoneCodeHash() == null) {
            throw new PhoneVerificationException(HttpStatus.NOT_FOUND, "NO_CODE");
        }
        if (worker.getPhoneCodeExpiresAt() == null || worker.getPhoneCodeExpiresAt().isBefore(Instant.now())
                || worker.getPhoneCodeAttempts() >= MAX_ATTEMPTS) {
            throw new PhoneVerificationException(HttpStatus.GONE, "EXPIRED");
        }
        if (code == null || !passwordEncoder.matches(code.strip(), worker.getPhoneCodeHash())) {
            worker.setPhoneCodeAttempts(worker.getPhoneCodeAttempts() + 1);
            workerRepository.save(worker);
            int left = MAX_ATTEMPTS - worker.getPhoneCodeAttempts();
            if (left == 0) log.warn("SECURITY phone verification of account {}: too many wrong codes", worker.getId());
            throw new PhoneVerificationException(HttpStatus.BAD_REQUEST, left == 0 ? "EXPIRED" : "WRONG_CODE", left);
        }
        boolean changed = !Objects.equals(worker.getPhone(), worker.getPendingPhone());
        worker.setPhone(worker.getPendingPhone());
        worker.setPhoneVerifiedAt(Instant.now());
        worker.clearPendingPhone();
        accounts.refreshCompleteness(worker);
        log.info("Phone number verified for account {}{}", worker.getId(), changed ? " (new number)" : "");
        return WorkerFullProfileDTO.from(workerRepository.save(worker));
    }

    /** Gives up the number waiting for its code (the current number stays). */
    public WorkerFullProfileDTO cancel(Worker user) {
        Worker worker = accounts.load(user);
        // The delay between two codes still applies: cancelling must not allow sending at once again
        Instant sentAt = worker.getPhoneCodeSentAt();
        worker.clearPendingPhone();
        worker.setPhoneCodeSentAt(sentAt);
        return WorkerFullProfileDTO.from(workerRepository.save(worker));
    }

    private String text(String code, String language) {
        String lang = language == null || !LANGUAGES.contains(language) ? "en" : language;
        Locale locale = Locale.forLanguageTag("ua".equals(lang) ? "uk" : lang);
        return messageSource.getMessage("sms.phone_code", new Object[]{code, CODE_VALIDITY.toMinutes()}, locale);
    }
}
