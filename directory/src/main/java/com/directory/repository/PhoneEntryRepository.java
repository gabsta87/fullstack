package com.directory.repository;

import com.directory.model.PhoneEntry;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface PhoneEntryRepository extends JpaRepository<PhoneEntry, Long> {
    Optional<PhoneEntry> findByPhoneKey(String phoneKey);
}
