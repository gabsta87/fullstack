package com.serv.database.entities;

import com.serv.common.TableNames;
import jakarta.persistence.*;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * A service an advertiser can offer, from the list kept by the admins.
 */
@Data
@Entity
@NoArgsConstructor
@Table(name = TableNames.SERVICES)
public class Service {
    @Id
    @Basic(optional = false)
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    @Basic(optional = false)
    @Column(nullable = false)
    private String name;

    private String description;

    public Service(String name) {
        this.name = name;
    }
}
