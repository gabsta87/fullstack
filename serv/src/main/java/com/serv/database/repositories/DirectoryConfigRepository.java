package com.serv.database.repositories;

import com.serv.database.entities.DirectoryConfig;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DirectoryConfigRepository extends JpaRepository<DirectoryConfig, Integer> {
}
