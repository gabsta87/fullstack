package com.serv.services;

import com.serv.database.entities.Worker;
import com.serv.database.repositories.WorkerRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * Idempotent, at startup: profiles already public before city alerts existed count as announced in their zone,
 * so that their next unrelated change does not send "new profile" emails about them.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class CityArrivalMigration implements ApplicationRunner {

    private final WorkerRepository workerRepository;

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        List<Worker> pending = workerRepository.findByAnnouncedZoneIdIsNullAndGeographicZoneIsNotNull().stream()
                .filter(Worker::isValid)
                .toList();
        pending.forEach(w -> w.setAnnouncedZoneId(w.getGeographicZone().getId()));
        if (!pending.isEmpty()) {
            log.info("Marked {} public profile(s) as already announced in their zone", pending.size());
        }
    }
}
