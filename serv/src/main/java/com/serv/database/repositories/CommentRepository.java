package com.serv.database.repositories;

import com.serv.database.entities.Client;
import com.serv.database.entities.Comment;
import com.serv.database.entities.Worker;
import lombok.NonNull;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface CommentRepository  extends JpaRepository<Comment, Long> {

    @NonNull
    Optional<Comment> findById(@NonNull Long id);

    Optional<Comment> findByAuthorAndWorker(Client c, Worker w);

    /** Waiting for an admin (flagged, not rejected yet), oldest flag first. */
    @org.springframework.data.jpa.repository.Query("SELECT c FROM Comment c JOIN FETCH c.author JOIN FETCH c.worker "
            + "WHERE c.flaggedAt IS NOT NULL AND c.rejected = false ORDER BY c.flaggedAt")
    java.util.List<Comment> findFlagged();

    long countByFlaggedAtIsNotNullAndRejectedFalse();
}
