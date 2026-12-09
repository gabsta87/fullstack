package com.serv.dto;

import java.util.ArrayList;
import java.util.List;

public record ClientDTO(
        String id,
        String username,
        String role,
        String email,
        List<WorkerMinimalProfileDTO> favorites,
        GeographicZoneWithChildrenDTO geographicZone,
        List<CommentDTO> reviews
) {
    public static ClientDTO from(com.serv.database.entities.Client c) {
        return new ClientDTO(
                c.getId().toString(),
                c.getUsername(),
                c.getRole().toString(),
                c.getEmail().toString(),
                // Only the favorites that are public right now, as in the gallery (hidden, banned, locked, minor,
                // incomplete, terms not accepted: left out, kept in the list in case they come back)
                c.getFavorites() != null ?
                        c.getFavorites().stream()
                            .filter(com.serv.database.entities.Worker::isValid)
                            .map(WorkerMinimalProfileDTO::from)
                            .toList() :
                        new ArrayList<>(),
                c.getGeographicZone() != null ?
                        GeographicZoneWithChildrenDTO.from(c.getGeographicZone()) :
                        null,
                c.getComments() != null ?
                        c.getComments().stream()
                        .map(CommentDTO::from)
                        .toList() :
                        new ArrayList<>()
        );
    }
}
