package com.serv.database.repositories;

import com.serv.database.entities.AdminConversation;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

@Repository
public interface AdminConversationRepository extends JpaRepository<AdminConversation, Long> {

    /** The admin's conversations, the latest message first. */
    @Query("SELECT c FROM AdminConversation c WHERE c.starter.id = :adminId OR c.recipient.id = :adminId "
            + "ORDER BY c.lastMessageAt DESC, c.id DESC")
    List<AdminConversation> findMine(@Param("adminId") UUID adminId);

    /** The thread of two admins, the latest first (an older one is full). */
    @Query("SELECT c FROM AdminConversation c WHERE (c.starter.id = :a AND c.recipient.id = :b) "
            + "OR (c.starter.id = :b AND c.recipient.id = :a) ORDER BY c.lastMessageAt DESC, c.id DESC")
    List<AdminConversation> findBetween(@Param("a") UUID a, @Param("b") UUID b);

    @Query("SELECT COUNT(c) FROM AdminConversation c WHERE (c.starter.id = :adminId AND c.unreadByStarter = true) "
            + "OR (c.recipient.id = :adminId AND c.unreadByRecipient = true)")
    long countUnread(@Param("adminId") UUID adminId);

    /** An admin's account is deleted: their conversations stay for the other admin, without the link. */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("UPDATE AdminConversation c SET c.starter = null, c.starterName = :name WHERE c.starter.id = :adminId")
    void clearStarter(@Param("adminId") UUID adminId, @Param("name") String name);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("UPDATE AdminConversation c SET c.recipient = null, c.recipientName = :name WHERE c.recipient.id = :adminId")
    void clearRecipient(@Param("adminId") UUID adminId, @Param("name") String name);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("UPDATE AdminConversationMessage m SET m.author = null, m.authorName = :name WHERE m.author.id = :adminId")
    void clearMessageAuthor(@Param("adminId") UUID adminId, @Param("name") String name);

    /** Conversations nobody can read any more (both admins deleted). */
    @Query("SELECT c FROM AdminConversation c WHERE c.starter IS NULL AND c.recipient IS NULL")
    List<AdminConversation> findOrphans();
}
