package com.serv.services;

import com.serv.common.InputLimits;
import com.serv.database.entities.Email;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Duration;
import java.util.UUID;

/**
 * Throttles sensitive authentication flows per account (email), which cannot be bypassed by
 * rotating IP addresses or spoofing proxy headers:
 * <ul>
 *   <li>login: 5 failed attempts per 15 minutes, then the account refuses logins until the window passes;</li>
 *   <li>password reset requests: 3 per hour (prevents mail bombing).</li>
 * </ul>
 * IP-based throttling (mass registration, scraping) belongs to the reverse proxy.
 */
@Service
public class AbuseProtectionService {

    public static final int MAX_LOGIN_FAILURES = 5;
    public static final Duration LOGIN_WINDOW = Duration.ofMinutes(15);
    public static final int MAX_RESET_REQUESTS = 3;
    public static final Duration RESET_WINDOW = Duration.ofHours(1);
    /** Phone directory lookups per advertiser and day, against scraping. */
    public static final int DIRECTORY_LOOKUPS_PER_DAY = 100;

    private final RateLimiter loginFailures;
    private final RateLimiter resetRequests;
    private final RateLimiter supportMessages;
    private final RateLimiter directoryLookups;
    private final RateLimiter smsPerAccount;
    private final RateLimiter smsPerNumber;
    private final RateLimiter smsPerIp;
    private final RateLimiter smsTotal;
    private final RateLimiter emailCodes;

    /** Verification SMS: per advertiser, per number and per IP address in 24 hours, and for the whole site. */
    public static final int SMS_PER_ACCOUNT_PER_DAY = 5;
    public static final int SMS_PER_NUMBER_PER_DAY = 3;
    public static final int SMS_PER_IP_PER_DAY = 10;
    public static final int SMS_TOTAL_PER_DAY = 300;
    /** Codes sent to a new email address, per account (each one also needs the password). */
    public static final int EMAIL_CODES_PER_ACCOUNT_PER_DAY = 5;

    public AbuseProtectionService() {
        this(Clock.systemUTC());
    }

    AbuseProtectionService(Clock clock) {
        this.loginFailures = new RateLimiter(MAX_LOGIN_FAILURES, LOGIN_WINDOW, clock);
        this.resetRequests = new RateLimiter(MAX_RESET_REQUESTS, RESET_WINDOW, clock);
        this.supportMessages = new RateLimiter(InputLimits.SUPPORT_MESSAGES_PER_HOUR, Duration.ofHours(1), clock);
        this.directoryLookups = new RateLimiter(DIRECTORY_LOOKUPS_PER_DAY, Duration.ofDays(1), clock);
        this.smsPerAccount = new RateLimiter(SMS_PER_ACCOUNT_PER_DAY, Duration.ofDays(1), clock);
        this.smsPerNumber = new RateLimiter(SMS_PER_NUMBER_PER_DAY, Duration.ofDays(1), clock);
        this.smsPerIp = new RateLimiter(SMS_PER_IP_PER_DAY, Duration.ofDays(1), clock);
        this.smsTotal = new RateLimiter(SMS_TOTAL_PER_DAY, Duration.ofDays(1), clock);
        this.emailCodes = new RateLimiter(EMAIL_CODES_PER_ACCOUNT_PER_DAY, Duration.ofDays(1), clock);
    }

    /**
     * Counts a verification SMS against every limit, only if none is reached (a refused one counts nowhere).
     * @return false when one of the limits is reached
     */
    public synchronized boolean tryVerificationSms(UUID workerId, String number, String ip) {
        String ipKey = ip == null ? "" : ip;
        if (!smsPerAccount.isAllowed(workerId.toString()) || !smsPerNumber.isAllowed(number)
                || !smsPerIp.isAllowed(ipKey) || !smsTotal.isAllowed("all")) {
            return false;
        }
        smsPerAccount.record(workerId.toString());
        smsPerNumber.record(number);
        smsPerIp.record(ipKey);
        smsTotal.record("all");
        return true;
    }

    /** @return false if this account asked for too many email-change codes in the last 24 hours */
    public boolean tryEmailChangeCode(UUID userId) {
        return emailCodes.tryAcquire(userId.toString());
    }

    public boolean isLoginBlocked(String email) {
        return !loginFailures.isAllowed(key(email));
    }

    public void recordLoginFailure(String email) {
        loginFailures.record(key(email));
    }

    public void recordLoginSuccess(String email) {
        loginFailures.reset(key(email));
    }

    /** @return false if too many reset emails were requested for this address recently */
    public boolean tryPasswordResetRequest(String email) {
        return resetRequests.tryAcquire(key(email));
    }

    /** @return false if this account sent too many support messages (new tickets included) in the last hour */
    public boolean trySupportMessage(UUID userId) {
        return supportMessages.tryAcquire(userId.toString());
    }

    /** @return false if this advertiser looked up too many numbers in the last 24 hours */
    public boolean tryDirectoryLookup(UUID workerId) {
        return directoryLookups.tryAcquire(workerId.toString());
    }

    public void clearAll() {
        loginFailures.clear();
        resetRequests.clear();
        supportMessages.clear();
        directoryLookups.clear();
        smsPerAccount.clear();
        smsPerNumber.clear();
        smsPerIp.clear();
        smsTotal.clear();
        emailCodes.clear();
    }

    @Scheduled(fixedRate = 10 * 60 * 1000L)
    public void evictExpired() {
        loginFailures.evictExpired();
        resetRequests.evictExpired();
        supportMessages.evictExpired();
        directoryLookups.evictExpired();
        smsPerAccount.evictExpired();
        smsPerNumber.evictExpired();
        smsPerIp.evictExpired();
        smsTotal.evictExpired();
        emailCodes.evictExpired();
    }

    private static String key(String email) {
        String normalized = Email.normalize(email);
        return normalized == null ? "" : normalized;
    }
}
