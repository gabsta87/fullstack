package com.serv.database.repositories;

import com.serv.database.entities.Service;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface ServiceRepository extends JpaRepository<Service, Integer> {

    Optional<Service> findByName(String serviceName);

    /** Names are unique whatever the case ("Fetish" and "fetish" are the same service). */
    List<Service> findByNameIgnoreCase(String serviceName);
}
