package com.serv.services;

import com.serv.database.entities.*;
import com.serv.database.repositories.CityAlertSentRepository;
import com.serv.database.repositories.ClientRepository;
import com.serv.database.repositories.GeographicZoneRepository;
import com.serv.database.repositories.WorkerRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.server.ResponseStatusException;

import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.Executor;

/**
 * City alerts: a visitor chooses a zone (a city, or a region and its cities) and gets an email when a profile
 * arrives there: a public profile showing up in a zone it was not announced in yet (new profile, move to another
 * city, start of a stay of the presence calendar). Checked after each change of an advertiser (see
 * CityArrivalInterceptor), after admin actions that make a profile public again, and once a day for the stays that
 * start or end (PresenceArrivalCheck, run by the first gallery visit of the day). Nothing is scheduled.
 */
@Slf4j
@Service
public class CityAlertService {

    /** No second email about the same profile to the same visitor before this (a profile going back and forth). */
    static final Duration SAME_PROFILE_PAUSE = Duration.ofDays(30);
    /** At most this many city alert emails per visitor over 24 hours (a busy city must not flood anyone). */
    static final int DAILY_MAX = 5;

    private static final SecureRandom RANDOM = new SecureRandom();

    private final ClientRepository clientRepository;
    private final WorkerRepository workerRepository;
    private final GeographicZoneRepository zoneRepository;
    private final CityAlertSentRepository sentRepository;
    private final EmailTemplates emailTemplates;
    private final MailService mailService;
    private final Executor mailExecutor;
    private final AvailabilityAlertService availabilityAlertService;

    @Value("${app.frontend-url}")
    private String frontendUrl;

    public CityAlertService(ClientRepository clientRepository, WorkerRepository workerRepository,
                            GeographicZoneRepository zoneRepository, CityAlertSentRepository sentRepository,
                            EmailTemplates emailTemplates, MailService mailService,
                            @Qualifier("mailExecutor") Executor mailExecutor,
                            AvailabilityAlertService availabilityAlertService) {
        this.clientRepository = clientRepository;
        this.workerRepository = workerRepository;
        this.zoneRepository = zoneRepository;
        this.sentRepository = sentRepository;
        this.emailTemplates = emailTemplates;
        this.mailService = mailService;
        this.mailExecutor = mailExecutor;
        this.availabilityAlertService = availabilityAlertService;
    }

    /** The visitor's alert zone, null when none. */
    @Transactional(readOnly = true)
    public GeographicZone zoneOf(UUID clientId) {
        Client client = clientRepository.findById(clientId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Account not found"));
        GeographicZone zone = client.getAlertZone();
        return zone == null ? null : zoneRepository.findById(zone.getId()).orElse(null);
    }

    /**
     * Sets (or with null, removes) the visitor's alert. The current site language is kept for the emails;
     * an unknown zone is refused (400).
     */
    @Transactional
    public GeographicZone setZone(UUID clientId, Integer zoneId) {
        Client client = clientRepository.findById(clientId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Account not found"));
        if (zoneId == null) {
            client.setAlertZone(null);
            log.info("Client {} removed their city alert", clientId);
            return null;
        }
        GeographicZone zone = zoneRepository.findById(zoneId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unknown zone."));
        client.setAlertZone(zone);
        client.setAlertLanguage(LocaleContextHolder.getLocale().toLanguageTag());
        if (client.getAlertUnsubscribeToken() == null) {
            client.setAlertUnsubscribeToken(newToken());
        }
        log.info("Client {} set a city alert on zone {}", clientId, zoneId);
        return zone;
    }

    /** Unsubscribe link of the emails: ends the alert. Unknown tokens are ignored (nothing to reveal). */
    @Transactional
    public void unsubscribe(String token) {
        if (token == null || token.isBlank() || token.length() > 64) return;
        clientRepository.findByAlertUnsubscribeToken(token).ifPresent(c -> {
            c.setAlertZone(null);
            log.info("Client {} unsubscribed from their city alert by email link", c.getId());
        });
    }

    /**
     * After a change of this advertiser (or a day passing, for the presence calendar): if the profile is public in
     * a zone where its arrival was not announced yet, or a stay of its calendar starts (even in the same city), the
     * visitors watching that zone (or its parent region) are told, once the transaction commits. At the start of a
     * stay, the visitors waiting for this profile ("notify me" alerts) are told too.
     */
    @Transactional
    public void checkArrival(UUID workerId) {
        Worker worker = workerRepository.findById(workerId).orElse(null);
        if (worker == null || !worker.isValid()) return;
        GeographicZone zone = worker.getShownZone();
        if (zone == null) return;
        PresencePeriod newStay = worker.currentStay().filter(s -> s.getAnnouncedAt() == null).orElse(null);
        if (Objects.equals(zone.getId(), worker.getAnnouncedZoneId()) && newStay == null) return;
        worker.setAnnouncedZoneId(zone.getId());
        if (newStay != null) {
            newStay.setAnnouncedAt(Instant.now());
            availabilityAlertService.onBackOnline(worker); // emails sent after the commit
        }

        List<Integer> zoneIds = new ArrayList<>(List.of(zone.getId()));
        if (zone.getParent() != null) zoneIds.add(zone.getParent().getId());
        Instant now = Instant.now();
        sentRepository.purgeBefore(now.minus(SAME_PROFILE_PAUSE));
        Set<UUID> alreadyTold = new HashSet<>(sentRepository.findClientIdsToldSince(workerId, now.minus(SAME_PROFILE_PAUSE)));

        List<Pending> pending = new ArrayList<>();
        for (Client client : clientRepository.findWithAlertOn(zoneIds)) {
            if (alreadyTold.contains(client.getId())) continue;
            if (sentRepository.countSentSince(client.getId(), now.minus(Duration.ofHours(24))) >= DAILY_MAX) continue;
            sentRepository.save(new CityAlertSent(client, worker, now));
            pending.add(new Pending(client.getEmail(), Locale.forLanguageTag(client.getAlertLanguage() == null ? "en" : client.getAlertLanguage()),
                    client.getAlertUnsubscribeToken()));
        }
        if (pending.isEmpty()) return;

        String profileUrl = frontendUrl + "/profile?id=" + worker.getId();
        String name = worker.getUsername() != null ? worker.getUsername() : "";
        String city = zone.getName();
        Runnable send = () -> mailExecutor.execute(() -> pending.forEach(p -> {
            EmailTemplates.RenderedEmail email = emailTemplates.renderCityAlert(profileUrl,
                    frontendUrl + "/city-alert/unsubscribe?token=" + p.token(), p.locale(), name, city);
            mailService.sendHtmlMessage(p.to(), email.subject(), email.html());
        }));
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() { send.run(); }
            });
        } else {
            send.run();
        }
        log.info("City alerts for worker {} in zone {}: {} email(s) queued", workerId, zone.getId(), pending.size());
    }

    private static String newToken() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private record Pending(Email to, Locale locale, String token) {}
}
