package com.serv.database.repositories;

import com.serv.database.entities.SupportMessage;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

public interface SupportMessageRepository extends JpaRepository<SupportMessage, Long> {

    /** Number of messages of each ticket, as [ticketId, count] rows. */
    @Query("select m.ticket.id, count(m) from SupportMessage m where m.ticket.id in :ticketIds group by m.ticket.id")
    List<Object[]> countByTicketIds(@Param("ticketIds") Collection<Long> ticketIds);

    long countByTicketId(Long ticketId);

    /** Tickets where this admin wrote at least one message (inbox filter "written by"). */
    @Query("select distinct m.ticket.id from SupportMessage m where m.fromAdmin = true and m.author.id = :adminId")
    List<Long> findTicketIdsWrittenBy(@Param("adminId") UUID adminId);

    /** Deleting an admin keeps their replies ({@code fromAdmin} stays true), without the link to their account. */
    @Modifying
    @Query("update SupportMessage m set m.author = null where m.author.id = :adminId")
    void clearAuthor(@Param("adminId") UUID adminId);
}
