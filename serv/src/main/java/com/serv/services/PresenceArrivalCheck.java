package com.serv.services;

import com.serv.common.PresenceCalendar;
import com.serv.database.repositories.PresencePeriodRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Once a day, announces the stays of the presence calendar that start (and the returns of those that ended):
 * city alerts and "notify me" alerts, through {@link CityAlertService#checkArrival}. Nothing is scheduled: the first
 * gallery visit of the day runs it (a site without visitors has no one to email either). A stay starting today and
 * saved today is announced at once by the save itself. Running it twice is harmless (each arrival is announced once).
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class PresenceArrivalCheck {

    /** Days back covered, in case the site had no visit for a while (returns from stays ended meanwhile). */
    static final int CATCH_UP_DAYS = 7;

    private final PresencePeriodRepository presencePeriodRepository;
    private final CityAlertService cityAlertService;
    private final org.springframework.transaction.PlatformTransactionManager transactionManager;
    private final AtomicReference<LocalDate> checkedDay = new AtomicReference<>();

    public void runOnceToday() {
        LocalDate today = PresenceCalendar.today();
        LocalDate last = checkedDay.get();
        if (today.equals(last) || !checkedDay.compareAndSet(last, today)) return;
        try {
            // Each advertiser in its own transaction (the gallery itself runs in a read-only one)
            var tx = new org.springframework.transaction.support.TransactionTemplate(transactionManager);
            tx.setPropagationBehavior(org.springframework.transaction.TransactionDefinition.PROPAGATION_REQUIRES_NEW);
            List<UUID> workers = tx.execute(s -> presencePeriodRepository.findWorkersWithStaysAround(today, today.minusDays(CATCH_UP_DAYS)));
            for (UUID id : workers) {
                try {
                    tx.executeWithoutResult(s -> cityAlertService.checkArrival(id));
                } catch (RuntimeException e) {
                    log.error("Presence arrival check failed for worker {}", id, e);
                }
            }
            log.info("Presence calendar: arrivals of {} checked for {} advertiser(s)", today, workers.size());
        } catch (RuntimeException e) {
            log.error("Presence arrival check failed", e);
        }
    }

    /** Lets the next gallery visit run the check again (tests: as on another day). */
    public void forget() {
        checkedDay.set(null);
    }
}
