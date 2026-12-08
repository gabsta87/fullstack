package com.serv.controllers;

import com.serv.database.entities.Client;
import com.serv.database.entities.GeographicZone;
import com.serv.services.CityAlertService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/** City alerts of the visitors: set in their account, stopped from the link of the emails without logging in. */
@RestController
@RequiredArgsConstructor
public class CityAlertController {

    private final CityAlertService cityAlertService;

    /** The alert zone (id and name, with its parent region if it is a city); zone null when no alert is set. */
    public record CityAlertDTO(ZoneDTO zone) {
        static CityAlertDTO of(GeographicZone z) {
            return new CityAlertDTO(z == null ? null : new ZoneDTO(z.getId(), z.getName(),
                    z.getParent() == null ? null : z.getParent().getId()));
        }
    }

    public record ZoneDTO(Integer id, String name, Integer parentId) {}

    /** zoneId null: no more alert. */
    public record SetCityAlert(@Positive Integer zoneId) {}

    public record Unsubscribe(@NotBlank @Size(max = 64) String token) {}

    @GetMapping("/account/client/city-alert")
    public CityAlertDTO get(Client client) {
        return CityAlertDTO.of(cityAlertService.zoneOf(client.getId()));
    }

    @PutMapping("/account/client/city-alert")
    public CityAlertDTO set(@Valid @RequestBody SetCityAlert body, Client client) {
        return CityAlertDTO.of(cityAlertService.setZone(client.getId(), body.zoneId()));
    }

    /** Public (link of the emails). Always 204: whether a token exists is never revealed. */
    @PostMapping("/auth/city-alert/unsubscribe")
    public ResponseEntity<Void> unsubscribe(@Valid @RequestBody Unsubscribe body) {
        cityAlertService.unsubscribe(body.token());
        return ResponseEntity.noContent().build();
    }
}
