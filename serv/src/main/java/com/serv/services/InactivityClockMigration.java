package com.serv.services;

import com.serv.database.repositories.WorkerRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;

/**
 * Idempotent, at startup: profiles never refreshed before the inactivity rule (Worker.INACTIVE_AFTER) get a full
 * period from now instead of turning unavailable at once.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class InactivityClockMigration implements ApplicationRunner {

    private final WorkerRepository workerRepository;

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        int started = workerRepository.startInactivityClock(Instant.now());
        if (started > 0) {
            log.info("Started the inactivity clock of {} profile(s) never refreshed", started);
        }
    }
}
