package com.serv.database.repositories;

import com.serv.database.entities.DirectoryPhoneEntry;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface DirectoryPhoneEntryRepository extends JpaRepository<DirectoryPhoneEntry, Long> {
    Optional<DirectoryPhoneEntry> findByPhone(String phone);
}
