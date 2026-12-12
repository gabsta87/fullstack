package com.serv.database.repositories;

import com.serv.database.entities.DirectoryPhoneEntry;
import com.serv.database.entities.DirectoryRating;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Ratings of the phone directory. The moderation queries share their filters, each optional: some authors
 * ({@code anyAuthor} false: only {@code authorIds}), one number ({@code entryId}), hidden or not.
 */
public interface DirectoryRatingRepository extends JpaRepository<DirectoryRating, Long> {

    Optional<DirectoryRating> findByEntryAndAuthorId(DirectoryPhoneEntry entry, UUID authorId);

    List<DirectoryRating> findByEntry(DirectoryPhoneEntry entry);

    long countByEntry(DirectoryPhoneEntry entry);

    /** The account is deleted: its ratings stay, without an author. */
    @Modifying
    @Query("update DirectoryRating r set r.author = null where r.author.id = :authorId")
    int clearAuthor(@Param("authorId") UUID authorId);

    /** Moderation list, newest change first. */
    @Query("""
            select r from DirectoryRating r
            where (:anyAuthor = true or r.author.id in :authorIds)
              and (:entryId is null or r.entry.id = :entryId)
              and (:hidden is null or r.hidden = :hidden)
            order by r.updatedAt desc, r.id desc""")
    Page<DirectoryRating> search(@Param("anyAuthor") boolean anyAuthor, @Param("authorIds") Collection<UUID> authorIds,
                                 @Param("entryId") Long entryId, @Param("hidden") Boolean hidden, Pageable pageable);

    /** Average score of every rating the same filters match (not only one page); null when there is none. */
    @Query("""
            select avg(r.score) from DirectoryRating r
            where (:anyAuthor = true or r.author.id in :authorIds)
              and (:entryId is null or r.entry.id = :entryId)
              and (:hidden is null or r.hidden = :hidden)""")
    Double averageScore(@Param("anyAuthor") boolean anyAuthor, @Param("authorIds") Collection<UUID> authorIds,
                        @Param("entryId") Long entryId, @Param("hidden") Boolean hidden);

    /**
     * Grouped by author: author id (null: deleted account), count, hidden count, mean score, last change.
     * The order comes with the Pageable (see DirectoryService.groups).
     */
    @Query(value = """
            select r.author.id, count(r), sum(case when r.hidden = true then 1 else 0 end), avg(r.score), max(r.updatedAt)
            from DirectoryRating r
            where (:anyAuthor = true or r.author.id in :authorIds)
              and (:entryId is null or r.entry.id = :entryId)
              and (:hidden is null or r.hidden = :hidden)
            group by r.author.id""",
            countQuery = """
            select count(distinct r.author.id) from DirectoryRating r
            where (:anyAuthor = true or r.author.id in :authorIds)
              and (:entryId is null or r.entry.id = :entryId)
              and (:hidden is null or r.hidden = :hidden)""")
    Page<Object[]> groupByAuthor(@Param("anyAuthor") boolean anyAuthor, @Param("authorIds") Collection<UUID> authorIds,
                                 @Param("entryId") Long entryId, @Param("hidden") Boolean hidden, Pageable pageable);

    /** Grouped by number: entry id, number, count, hidden count, mean score, last change. */
    @Query(value = """
            select r.entry.id, r.entry.phone, count(r), sum(case when r.hidden = true then 1 else 0 end), avg(r.score),
                   max(r.updatedAt)
            from DirectoryRating r
            where (:anyAuthor = true or r.author.id in :authorIds)
              and (:entryId is null or r.entry.id = :entryId)
              and (:hidden is null or r.hidden = :hidden)
            group by r.entry.id, r.entry.phone""",
            countQuery = """
            select count(distinct r.entry.id) from DirectoryRating r
            where (:anyAuthor = true or r.author.id in :authorIds)
              and (:entryId is null or r.entry.id = :entryId)
              and (:hidden is null or r.hidden = :hidden)""")
    Page<Object[]> groupByNumber(@Param("anyAuthor") boolean anyAuthor, @Param("authorIds") Collection<UUID> authorIds,
                                 @Param("entryId") Long entryId, @Param("hidden") Boolean hidden, Pageable pageable);
}
