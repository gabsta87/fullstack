package com.serv.database.repositories;

import com.serv.database.entities.LegalText;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface LegalTextRepository extends JpaRepository<LegalText, Long> {

    /** Current version of a legal text in a language. */
    Optional<LegalText> findFirstByNameAndLanguageOrderByVersionDesc(String name, String language);

    /** The last version that asks again for an acceptance (corrections excluded). */
    Optional<LegalText> findFirstByNameAndLanguageAndMinorChangeFalseOrderByVersionDesc(String name, String language);

    /** Every version of a text in a language, newest first (history shown to the admins). */
    List<LegalText> findByNameAndLanguageOrderByVersionDesc(String name, String language);

    /** The current version of every text in every language. */
    @Query("SELECT t FROM LegalText t WHERE t.version = (SELECT MAX(o.version) FROM LegalText o "
            + "WHERE o.name = t.name AND o.language = t.language) ORDER BY t.name, t.language")
    List<LegalText> findCurrentVersions();

    boolean existsByName(String name);

    /** The texts an admin published stay; who published them stays in the logs (their account is being deleted). */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("UPDATE LegalText t SET t.author = null WHERE t.author.id = :adminId")
    void clearAuthor(@Param("adminId") UUID adminId);
}
