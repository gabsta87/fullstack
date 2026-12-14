package com.serv.services.worker;

import com.serv.common.PresenceCalendar;
import com.serv.database.entities.GeographicZone;
import com.serv.database.entities.PresencePeriod;
import com.serv.database.entities.Worker;
import com.serv.database.repositories.GeographicZoneRepository;
import com.serv.database.repositories.WorkerRepository;
import com.serv.dto.PresencePeriodDTO;
import com.serv.requests.UpdatePresence;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * The advertisers' presence calendar: the days they expect to be in a city. A forecast shown on the profile, never
 * a booking (the site manages no appointment). Saved whole at each change; past days are dropped.
 */
@Slf4j
@Service
@RequiredArgsConstructor
@Transactional
public class WorkerPresenceService {

    private final WorkerAccounts accounts;
    private final WorkerRepository workerRepository;
    private final GeographicZoneRepository zoneRepository;

    /**
     * Replaces the calendar. Stays already over are ignored (a page left open past midnight), a stay under way is
     * kept from today on. 400: unreadable date, end before start, end beyond {@link PresenceCalendar#HORIZON_DAYS},
     * overlapping stays, unknown zone.
     */
    public List<PresencePeriodDTO> replace(UpdatePresence req, Worker user) {
        LocalDate today = PresenceCalendar.today();
        LocalDate horizon = today.plusDays(PresenceCalendar.HORIZON_DAYS);

        record Stay(LocalDate start, LocalDate end, int zoneId) {}
        List<Stay> stays = new ArrayList<>();
        for (UpdatePresence.Stay s : req.periods()) {
            LocalDate start = parse(s.start());
            LocalDate end = parse(s.end());
            if (end.isBefore(start)) throw bad("A stay ends before it starts.");
            if (end.isAfter(horizon)) throw bad("A stay may end at most " + PresenceCalendar.HORIZON_DAYS + " days ahead.");
            if (end.isBefore(today)) continue;
            stays.add(new Stay(start.isBefore(today) ? today : start, end, s.zoneId()));
        }
        stays.sort(Comparator.comparing(Stay::start));
        for (int i = 1; i < stays.size(); i++) {
            if (!stays.get(i).start().isAfter(stays.get(i - 1).end())) throw bad("Two stays overlap.");
        }

        var zoneIds = new HashSet<Integer>();
        stays.forEach(s -> zoneIds.add(s.zoneId()));
        Map<Integer, GeographicZone> zones = zoneRepository.findAllById(zoneIds).stream()
                .collect(Collectors.toMap(GeographicZone::getId, Function.identity()));
        if (zones.size() != zoneIds.size()) throw bad("Unknown zone.");

        Worker worker = accounts.load(user);
        // The stay under way was already announced to the visitors: saving the calendar again must not announce it
        // twice (the stays are recreated), as long as it is still under way in the same city
        var announced = worker.currentStay().filter(p -> p.getAnnouncedAt() != null);
        worker.getPresencePeriods().clear();
        stays.forEach(s -> {
            PresencePeriod period = new PresencePeriod(worker, s.start(), s.end(), zones.get(s.zoneId()));
            announced.filter(a -> period.includes(today) && a.getZone().getId().equals(s.zoneId()))
                    .ifPresent(a -> period.setAnnouncedAt(a.getAnnouncedAt()));
            worker.getPresencePeriods().add(period);
        });
        workerRepository.save(worker);
        log.info("Presence calendar of account {} saved: {} stay(s)", worker.getId(), stays.size());
        return PresencePeriodDTO.upcoming(worker);
    }

    private static LocalDate parse(String day) {
        try {
            return LocalDate.parse(day);
        } catch (DateTimeParseException e) {
            throw bad("Invalid date.");
        }
    }

    private static ResponseStatusException bad(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }
}
