package com.serv.services;

import com.serv.common.*;
import com.serv.database.entities.PresencePeriod;
import com.serv.database.entities.Worker;
import com.serv.database.repositories.WorkerRepository;
import com.serv.database.repositories.filters.WorkerSpecifications;
import com.serv.dto.WorkerMinimalProfileDTO;
import jakarta.persistence.criteria.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.util.*;

/**
 * The public gallery: pages of the visible advertisers with the visitor's filters, ordered by gallery position.
 */
@Slf4j
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class WorkerService {

    private final WorkerRepository workerRepository;

    public static final int PAGE_SIZE          = 24;

    public List<WorkerMinimalProfileDTO> getGalleryPage(int page, Map<String, Object> filters) {

        if(page < 0){
            page = 0;
        }

        // 1. Only publicly visible profiles + the dynamic filters
        Specification<Worker> spec = WorkerSpecifications.isValidProfile()
                .and(buildDynamicFilters(filters));

        // 2. Sorting: available now first (the advertiser's own choice AND refreshed within Worker.INACTIVE_AFTER),
        // then the latest refreshed (galleryPositionPriority descending), then a stable order
        Specification<Worker> sorted = spec.and((root, query, cb) -> {
            if (query.getResultType() != Long.class && query.getResultType() != long.class) {
                Expression<Integer> availableNow = cb.<Integer>selectCase()
                        .when(cb.and(cb.isTrue(root.get("isAvailable")),
                                cb.greaterThan(root.<Instant>get("lastRefreshed"), Instant.now().minus(Worker.INACTIVE_AFTER))), 1)
                        .otherwise(0);
                query.orderBy(cb.desc(availableNow), cb.desc(root.get("galleryPositionPriority")), cb.asc(root.get("id")));
            }
            return cb.conjunction();
        });

        // 3. A single query, paginated in SQL (the order comes from the specification above)
        List<Worker> workers = workerRepository.findAll(sorted, PageRequest.of(page, PAGE_SIZE)).getContent();

        if (workers.isEmpty()) return List.of();

        // 4. Map to DTOs (keeps the database order)
        return workers.stream()
                .map(WorkerMinimalProfileDTO::from)
                .toList();
    }

    private Specification<Worker> buildDynamicFilters(Map<String, Object> filters) {
        return (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();

            // 1. Particular case: Geographic filtering
            if (filters.containsKey("zoneId") && filters.get("zoneId") != null) {
                try {
                    Integer zoneId = Integer.parseInt(filters.get("zoneId").toString().trim());
                    var zoneJoin = root.join("geographicZone", JoinType.LEFT);
                    var parentJoin = zoneJoin.join("parent", JoinType.LEFT);
                    Predicate isDirectlyInZone = cb.equal(zoneJoin.get("id"), zoneId);
                    Predicate isInSubZone = cb.equal(parentJoin.get("id"), zoneId);
                    // Presence calendar: during a stay, the advertiser is shown in the stay's city instead of the
                    // profile's zone (same rule as Worker.getShownZone)
                    LocalDate today = com.serv.common.PresenceCalendar.today();
                    Subquery<Integer> stayHere = query.subquery(Integer.class);
                    Root<PresencePeriod> here = stayHere.from(PresencePeriod.class);
                    var hereZone = here.join("zone");
                    var hereParent = hereZone.join("parent", JoinType.LEFT);
                    stayHere.select(cb.literal(1)).where(
                            cb.equal(here.get("worker"), root),
                            cb.lessThanOrEqualTo(here.get("startDate"), today),
                            cb.greaterThanOrEqualTo(here.get("endDate"), today),
                            cb.or(cb.equal(hereZone.get("id"), zoneId), cb.equal(hereParent.get("id"), zoneId)));
                    Subquery<Integer> anyStay = query.subquery(Integer.class);
                    Root<PresencePeriod> any = anyStay.from(PresencePeriod.class);
                    anyStay.select(cb.literal(1)).where(
                            cb.equal(any.get("worker"), root),
                            cb.lessThanOrEqualTo(any.get("startDate"), today),
                            cb.greaterThanOrEqualTo(any.get("endDate"), today));
                    predicates.add(cb.or(
                            cb.exists(stayHere),
                            cb.and(cb.not(cb.exists(anyStay)), cb.or(isDirectlyInZone, isInSubZone))));
                } catch (NumberFormatException ignored) {}
            }

            // 2. Enum filters
            addEqualPredicate(filters, "bodyType", "bodyType", predicates, root, cb, v -> BodyType.valueOf(v.toUpperCase()));
            addEqualPredicate(filters, "eyeColor", "eyeColor", predicates, root, cb, v -> EyeColor.valueOf(v.toUpperCase()));
            addEqualPredicate(filters, "hairColor", "hairColor", predicates, root, cb, v -> HairColor.valueOf(v.toUpperCase()));
            addEqualPredicate(filters, "gender", "gender", predicates, root, cb, v -> Gender.valueOf(v.toUpperCase()));

            addAgePredicate(filters, "minAge", predicates, root, cb, true);
            addAgePredicate(filters, "maxAge", predicates, root, cb, false);

            if (filters.containsKey("username") && filters.get("username") != null) {
                String searchName = filters.get("username").toString().toLowerCase().trim();
                if (!searchName.isEmpty()) {
                    predicates.add(cb.like(cb.lower(root.get("username")), "%" + searchName + "%"));
                }
            }

            // 5. Collections: services and languages
            // Services filter
            if (filters.containsKey("services")) {
                List<?> services = (List<?>) filters.get("services");
                if (services != null && !services.isEmpty()) {
                    Subquery<Integer> sub = query.subquery(Integer.class);
                    Root<Worker> same = sub.correlate(root);
                    sub.select(cb.literal(1)).where(same.join("services").get("name").in(services));
                    predicates.add(cb.exists(sub));
                }
            }

            // Languages filter
            if (filters.containsKey("languages")) {
                List<?> languages = (List<?>) filters.get("languages");
                if (languages != null && !languages.isEmpty()) {

                    // 1. Convert the received strings to valid Language enums
                    List<Language> enumLanguages = languages.stream()
                            .map(obj -> Language.fromRepositoryOrString(obj.toString()))
                            .filter(Optional::isPresent)
                            .map(Optional::get)
                            .toList();

                    if (!enumLanguages.isEmpty()) {
                        // 2. Speaks one of them: EXISTS on the embedded 'spokenLanguages' collection
                        Subquery<Integer> sub = query.subquery(Integer.class);
                        Root<Worker> same = sub.correlate(root);
                        sub.select(cb.literal(1)).where(same.join("spokenLanguages").get("language").in(enumLanguages));
                        predicates.add(cb.exists(sub));
                    }
                }
            }

            return cb.and(predicates.toArray(new Predicate[0]));
        };
    }

    private <T> void addEqualPredicate(Map<String, Object> filters, String paramName, String dbAttributeName,
                                       List<Predicate> predicates, Root<Worker> root,
                                       CriteriaBuilder cb, java.util.function.Function<String, T> converter) {
        if (filters.containsKey(paramName) && filters.get(paramName) != null) {
            String rawValue = filters.get(paramName).toString().trim();
            if (!rawValue.isEmpty()) {
                try {
                    T convertedValue = converter.apply(rawValue);
                    predicates.add(cb.equal(root.get(dbAttributeName), convertedValue));
                } catch (Exception ignored) {}
            }
        }
    }

    private void addAgePredicate(Map<String, Object> filters, String paramName, List<Predicate> predicates,
                                 jakarta.persistence.criteria.Root<Worker> root, jakarta.persistence.criteria.CriteriaBuilder cb, boolean isMin) {
        if (filters.containsKey(paramName) && filters.get(paramName) != null) {
            try {
                String rawValue = filters.get(paramName).toString().trim();
                if (rawValue.isEmpty()) return;

                if (rawValue.contains(".")) {
                    rawValue = rawValue.split("\\.")[0];
                }

                int ageVal = Integer.parseInt(rawValue);
                LocalDate today = LocalDate.now();

                // On the age the profile shows: the real one, or the chosen one; a hidden age matches no age filter
                Path<LocalDate> birthDateAttribute = root.get("birthdate");
                Path<Integer> chosenAge = root.get("chosenAge");
                Path<Object> display = root.get("ageDisplay");
                Predicate real = isMin
                        ? cb.lessThanOrEqualTo(birthDateAttribute, today.minusYears(ageVal))
                        : cb.greaterThan(birthDateAttribute, today.minusYears(ageVal + 1));
                Predicate chosen = isMin ? cb.greaterThanOrEqualTo(chosenAge, ageVal) : cb.lessThanOrEqualTo(chosenAge, ageVal);
                predicates.add(cb.or(
                        cb.and(cb.equal(display, com.serv.common.AgeDisplay.REAL), real),
                        cb.and(cb.equal(display, com.serv.common.AgeDisplay.CHOSEN), chosen)));

            } catch (Exception e) {
                // Invalid age filter from the query string: ignored, the gallery is returned unfiltered.
                log.debug("Ignored invalid age filter {}", paramName);
            }
        }
    }

    @Transactional(readOnly = true)
    public List<WorkerMinimalProfileDTO> getGalleryByIds(List<UUID> ids) {
        if (ids == null || ids.isEmpty()) return List.of();

        // 1. Filter in the database with the specification
        // Only the requested ids that are publicly visible (age, ban, hidden...)
        Specification<Worker> requestedIds = (root, query, cb) -> root.get("id").in(ids);
        Specification<Worker> spec = requestedIds.and(WorkerSpecifications.isValidProfile());

        List<Worker> validWorkers = workerRepository.findAll(spec);
        if (validWorkers.isEmpty()) return List.of();

        // 3. Map and sort
        return validWorkers.stream()
                .map(WorkerMinimalProfileDTO::from)
                .sorted()
                .toList();
    }
}