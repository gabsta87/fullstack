package com.serv.services;

import com.serv.database.entities.Worker;
import com.serv.database.repositories.WorkerRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;

/**
 * At startup (no scheduled job): advertiser accounts closed more than {@link Worker#IDENTITY_RETENTION} ago are
 * deleted for good, with their identity documents. The period is long, so checking at each deployment is enough.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class IdentityRetentionCleanup implements ApplicationRunner {

    private final WorkerRepository workerRepository;
    private final UserCleanupService cleanup;

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        purge(Instant.now());
    }

    /** Deletes the accounts whose retention period ended before {@code now}; returns how many. */
    @Transactional
    public int purge(Instant now) {
        Instant limit = now.atZone(ZoneOffset.UTC).minus(Worker.IDENTITY_RETENTION).toInstant();
        List<Worker> expired = workerRepository.findByClosedAtBefore(limit);
        for (Worker worker : expired) {
            cleanup.deleteUserCompletely(worker);
            log.info("Closed worker account {} deleted with its identity documents (retention period over)", worker.getId());
        }
        return expired.size();
    }
}
