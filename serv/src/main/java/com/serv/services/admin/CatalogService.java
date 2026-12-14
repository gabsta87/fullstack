package com.serv.services.admin;

import com.serv.common.ApiException;
import com.serv.database.entities.Admin;
import com.serv.database.entities.GeographicZone;
import com.serv.database.entities.Service;
import com.serv.database.repositories.ClientRepository;
import com.serv.database.repositories.GeographicZoneRepository;
import com.serv.database.repositories.ServiceRepository;
import com.serv.database.repositories.WorkerRepository;
import com.serv.dto.GeographicZoneWithChildrenDTO;
import com.serv.dto.GeographicZoneWithParentDTO;
import com.serv.dto.ServiceDTO;
import com.serv.requests.admin.UpdateRegion;
import com.serv.requests.admin.UpdateService;
import com.serv.services.AdminAuditService;
import com.serv.services.SseStreamService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * What the advertisers choose from, edited by the admins with the SITE right (services and zones tabs): the services
 * offered and the zones (regions and their cities, two levels). Names are unique, whatever the case (a zone's name
 * under the same parent only). Each change is in the audit log and the new list goes live to the other admins.
 */
@org.springframework.stereotype.Service
@RequiredArgsConstructor
public class CatalogService {

    private final ServiceRepository serviceRepository;
    private final GeographicZoneRepository zoneRepository;
    private final WorkerRepository workerRepository;
    private final com.serv.database.repositories.PresencePeriodRepository presencePeriodRepository;
    private final ClientRepository clientRepository;
    private final SseStreamService sse;
    private final AdminAuditService audit;

    // ── Services ──

    /** Creates a service (no id) or renames / describes one; the whole list back. */
    @Transactional
    public List<ServiceDTO> saveService(UpdateService req, Admin admin) {
        String name = req.name().trim();
        if (req.id() != null) {
            Service existing = serviceRepository.findById(req.id())
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Service not found"));
            if (serviceNameTaken(name, existing.getId())) throw new ApiException(HttpStatus.CONFLICT, "Service already exists");
            String oldName = existing.getName();
            existing.setName(name);
            if (req.description() != null) existing.setDescription(req.description());
            serviceRepository.save(existing);
            audit.log(admin, "UPDATE_SERVICE", existing, String.format("Service %s renamed to %s", oldName, existing.getName()), null);
        } else {
            if (serviceNameTaken(name, null)) throw new ApiException(HttpStatus.CONFLICT, "Service already exists");
            Service created = new Service();
            created.setName(name);
            if (req.description() != null) created.setDescription(req.description());
            serviceRepository.save(created);
            audit.log(admin, "CREATE_SERVICE", created, "Service created: " + created.getName(), null);
        }
        return broadcastServices();
    }

    @Transactional
    public List<ServiceDTO> deleteService(int id, Admin admin) {
        Service service = serviceRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Service not found"));
        String name = service.getName();
        serviceRepository.delete(service);
        audit.log(admin, "DELETE_SERVICE", Map.of("id", id, "name", name), "Service deleted: " + name, null);
        return broadcastServices();
    }

    private List<ServiceDTO> broadcastServices() {
        List<ServiceDTO> services = serviceRepository.findAll().stream().map(ServiceDTO::from).toList();
        sse.broadcastAdminEvent("SERVICES_UPDATED", services);
        return services;
    }

    /** Another service has this name, whatever the case. */
    private boolean serviceNameTaken(String name, Integer exceptId) {
        return serviceRepository.findByNameIgnoreCase(name).stream().anyMatch(s -> !s.getId().equals(exceptId));
    }

    // ── Zones ──

    @Transactional(readOnly = true)
    public List<GeographicZoneWithParentDTO> zones() {
        return zoneRepository.findAll().stream().map(GeographicZoneWithParentDTO::from).toList();
    }

    /**
     * Creates a zone (no id) or renames / moves one (a null parent makes it a region); the whole list back.
     * 404 for an unknown zone or parent, 409 for a name already used under the same parent.
     */
    @Transactional
    public List<GeographicZoneWithParentDTO> saveZone(UpdateRegion req, Admin admin) {
        String name = req.name().trim();
        GeographicZone parent = req.parentId() == null ? null : zoneRepository.findById(req.parentId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Region not found"));
        if (req.id() == null) {
            if (zoneNameTaken(name, parent, null)) throw new ResponseStatusException(HttpStatus.CONFLICT, "Region already exists.");
            GeographicZone zone = new GeographicZone();
            zone.setName(name);
            zone.setParent(parent);
            GeographicZone saved = zoneRepository.save(zone);
            audit.log(admin, "ZONE_CREATED", saved,
                    "Zone " + req.name() + " with " + (parent != null ? parent.getName() : "no parent") + " created", null);
        } else {
            GeographicZone zone = zoneRepository.findById(req.id())
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Region not found"));
            String oldName = zone.getName();
            String oldParentName = zone.getParent() != null ? zone.getParent().getName() : "Aucun";
            if (parent != null && createsCycle(zone, parent)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A region cannot be its own ancestor.");
            }
            zone.setParent(parent);
            if (zoneNameTaken(name, parent, zone.getId())) throw new ResponseStatusException(HttpStatus.CONFLICT, "Region already exists.");
            zone.setName(name);
            zoneRepository.save(zone);
            String newParentName = parent != null ? parent.getName() : "Aucun";
            audit.log(admin, "ZONE_MODIFIED", zone, "Zone " + oldName + " with parent " + oldParentName
                    + " modified to " + zone.getName() + " with parent " + newParentName, null);
        }
        List<GeographicZoneWithParentDTO> zones = zones();
        sse.broadcastAdminEvent("REGIONS_UPDATED", zones);
        return zones;
    }

    /**
     * Deletes a zone and its cities (cascade), refused (409) while an advertiser is attached to one of them;
     * the visitors' city alerts on them end, and so do the advertisers' planned stays there (a forecast only).
     */
    @Transactional
    public List<GeographicZoneWithChildrenDTO> deleteZone(int id, Admin admin) {
        GeographicZone zone = zoneRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Region not found"));
        List<Integer> ids = new ArrayList<>();
        ids.add(zone.getId());
        zoneRepository.findByParentId(id).forEach(child -> ids.add(child.getId()));

        long advertisers = workerRepository.countByGeographicZoneIdIn(ids);
        if (advertisers > 0) {
            throw new ApiException(HttpStatus.CONFLICT, "This region (or one of its sub-regions) cannot be deleted: "
                    + advertisers + " advertiser(s) are attached to it.");
        }
        String name = zone.getName();
        clientRepository.clearAlertsOn(ids);
        presencePeriodRepository.deleteByZoneIds(ids);
        zoneRepository.delete(zone);
        audit.log(admin, "DELETE_REGION", Map.of("id", id, "name", name), "Region deleted: " + name, null);

        List<GeographicZoneWithChildrenDTO> zones = zoneRepository.findAll().stream().map(GeographicZoneWithChildrenDTO::from).toList();
        sse.broadcastAdminEvent("REGIONS_UPDATED", zones);
        return zones;
    }

    /**
     * Another zone has this name (whatever the case) under the same parent. The same name under two different
     * parents stays possible (e.g. "Centre" in two cities).
     */
    private boolean zoneNameTaken(String name, GeographicZone parent, Integer exceptId) {
        Integer parentId = parent == null ? null : parent.getId();
        return zoneRepository.findByNameIgnoreCase(name).stream()
                .anyMatch(z -> !z.getId().equals(exceptId)
                        && Objects.equals(z.getParent() == null ? null : z.getParent().getId(), parentId));
    }

    /** True if making {@code newParent} the parent of {@code zone} would create a loop. */
    private static boolean createsCycle(GeographicZone zone, GeographicZone newParent) {
        GeographicZone current = newParent;
        int depth = 0;
        while (current != null && depth++ < 100) {
            if (current.getId() != null && current.getId().equals(zone.getId())) return true;
            current = current.getParent();
        }
        return current != null;
    }
}
