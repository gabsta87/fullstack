package com.serv.database.repositories;

import com.serv.common.TicketStatus;
import com.serv.database.entities.SupportTicket;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface SupportTicketRepository extends JpaRepository<SupportTicket, Long> {

    // ── User side ────────────────────────────────────────────────────────────

    List<SupportTicket> findByAuthorIdOrderByLastMessageAtDescIdDesc(UUID authorId);

    /** A ticket is only visible to its author: any other id gives "not found". */
    Optional<SupportTicket> findByIdAndAuthorId(Long id, UUID authorId);

    long countByAuthorIdAndStatus(UUID authorId, TicketStatus status);

    long countByAuthorIdAndUnreadByUserTrue(UUID authorId);

    List<SupportTicket> findByAuthorId(UUID authorId);

    // ── Admin side ───────────────────────────────────────────────────────────

    /** Inbox: oldest conversation first, author and last handler loaded with the ticket. */
    @EntityGraph(attributePaths = {"author", "handledBy"})
    List<SupportTicket> findByStatusInOrderByLastMessageAtAscIdAsc(Collection<TicketStatus> statuses);

    @EntityGraph(attributePaths = {"author", "handledBy"})
    List<SupportTicket> findByAuthorIdOrderByLastMessageAtAscIdAsc(UUID authorId);

    long countByStatus(TicketStatus status);

    /** Number of tickets of each author, as [authorId, count] rows. */
    @Query("select t.author.id, count(t) from SupportTicket t where t.author.id in :authorIds group by t.author.id")
    List<Object[]> countByAuthorIds(@Param("authorIds") Collection<UUID> authorIds);

    /** Deleting an admin keeps the tickets they handled, without the link to their account. */
    @Modifying
    @Query("update SupportTicket t set t.handledBy = null where t.handledBy.id = :adminId")
    void clearHandledBy(@Param("adminId") UUID adminId);
}
