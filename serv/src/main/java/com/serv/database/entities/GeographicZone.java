package com.serv.database.entities;

import com.serv.common.TableNames;
import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.*;
import lombok.Data;
import lombok.ToString;

import java.util.ArrayList;
import java.util.Collection;

/**
 * A zone of the site: a region (no parent) or a city inside a region.
 */
@Data
@Entity
@Table(name = TableNames.GEOGRAPHIC_ZONES)
public class GeographicZone {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    @Column(nullable = false)
    private String name;

    // Parent zone (e.g. the canton of a municipality, or the region of a department)
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "parent_id")
    @ToString.Exclude
    @JsonIgnore
    private GeographicZone parent;

    // Child zones
    @OneToMany(mappedBy = "parent", cascade = CascadeType.ALL, fetch = FetchType.LAZY)
    private Collection<GeographicZone> subZones = new ArrayList<>();

    public GeographicZone(String name, GeographicZone parent) {
        this.name = name;
        this.parent = parent;
    }

    public GeographicZone() {}
}