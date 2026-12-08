package com.directory.repository;

import com.directory.model.PhoneEntry;
import com.directory.model.Rating;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface RatingRepository extends JpaRepository<Rating, Long> {

    Optional<Rating> findByEntryAndAuthorRef(PhoneEntry entry, String authorRef);

    List<Rating> findByEntry(PhoneEntry entry);

    long countByEntry(PhoneEntry entry);

    /** Moderation list, newest change first; each filter is optional. */
    @Query("""
            select r from Rating r
            where (:authorRef is null or r.authorRef = :authorRef)
              and (:entryId is null or r.entry.id = :entryId)
              and (:hidden is null or r.hidden = :hidden)
            order by r.updatedAt desc, r.id desc""")
    Page<Rating> search(@Param("authorRef") String authorRef, @Param("entryId") Long entryId,
                        @Param("hidden") Boolean hidden, Pageable pageable);

    /** Average score of every rating the same filters match (not only one page); null when there is none. */
    @Query("""
            select avg(r.score) from Rating r
            where (:authorRef is null or r.authorRef = :authorRef)
              and (:entryId is null or r.entry.id = :entryId)
              and (:hidden is null or r.hidden = :hidden)""")
    Double averageScore(@Param("authorRef") String authorRef, @Param("entryId") Long entryId,
                        @Param("hidden") Boolean hidden);

    /** Moderation list grouped by author: authorRef, count, hidden count, mean score, last change (newest first). */
    @Query(value = """
            select r.authorRef, count(r), sum(case when r.hidden = true then 1 else 0 end), avg(r.score), max(r.updatedAt)
            from Rating r
            where (:hidden is null or r.hidden = :hidden)
            group by r.authorRef
            order by max(r.updatedAt) desc, r.authorRef""",
            countQuery = "select count(distinct r.authorRef) from Rating r where (:hidden is null or r.hidden = :hidden)")
    Page<Object[]> groupByAuthor(@Param("hidden") Boolean hidden, Pageable pageable);

    /** Moderation list grouped by number: entry id, count, hidden count, mean score, last change (newest first). */
    @Query(value = """
            select r.entry.id, count(r), sum(case when r.hidden = true then 1 else 0 end), avg(r.score), max(r.updatedAt)
            from Rating r
            where (:hidden is null or r.hidden = :hidden)
            group by r.entry.id
            order by max(r.updatedAt) desc, r.entry.id""",
            countQuery = "select count(distinct r.entry.id) from Rating r where (:hidden is null or r.hidden = :hidden)")
    Page<Object[]> groupByNumber(@Param("hidden") Boolean hidden, Pageable pageable);
}
