package com.serv.controllers;

import com.serv.database.entities.Admin;
import com.serv.dto.GeographicZoneWithChildrenDTO;
import com.serv.dto.GeographicZoneWithParentDTO;
import com.serv.dto.ServiceDTO;
import com.serv.requests.admin.UpdateRegion;
import com.serv.requests.admin.UpdateService;
import com.serv.services.admin.CatalogService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** Services and zones tabs: each change answers with the whole updated list. */
@RestController
@RequiredArgsConstructor
@RequestMapping("/admin")
@PreAuthorize("hasAnyRole('ADMIN', 'SUPER_ADMIN')")
public class AdminCatalogController {

    private final CatalogService catalog;

    /** Creates (no id) or updates a service. */
    @PostMapping("/service")
    public List<ServiceDTO> saveService(@Valid @RequestBody UpdateService req, Admin admin) {
        return catalog.saveService(req, admin);
    }

    @DeleteMapping("/services/{id}")
    public List<ServiceDTO> deleteService(@PathVariable int id, Admin admin) {
        return catalog.deleteService(id, admin);
    }

    @GetMapping("/regions-flat")
    public List<GeographicZoneWithParentDTO> zones() {
        return catalog.zones();
    }

    /** Creates (no id) or renames / moves a zone. */
    @PostMapping("/region")
    public List<GeographicZoneWithParentDTO> saveZone(@Valid @RequestBody UpdateRegion req, Admin admin) {
        return catalog.saveZone(req, admin);
    }

    @DeleteMapping("/regions/{id}")
    public List<GeographicZoneWithChildrenDTO> deleteZone(@PathVariable int id, Admin admin) {
        return catalog.deleteZone(id, admin);
    }
}
