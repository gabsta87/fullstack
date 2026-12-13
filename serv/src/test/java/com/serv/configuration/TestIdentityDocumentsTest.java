package com.serv.configuration;

import com.serv.database.entities.Worker;
import com.serv.database.repositories.AgeVerificationRepository;
import com.serv.database.repositories.IdentityDocumentRepository;
import com.serv.services.MediaStorageService;
import com.serv.support.IntegrationTest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.nio.file.Files;
import java.time.Instant;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

/** Test data (dev and staging): the test accounts existing before the cutoff get specimen documents, once. */
class TestIdentityDocumentsTest extends IntegrationTest {

    @Autowired private AgeVerificationRepository ageVerificationRepository;
    @Autowired private IdentityDocumentRepository documentRepository;
    @Autowired private MediaStorageService storage;

    private Worker workerCreated(String email, Instant createdAt, LocalDate birthdate) {
        Worker w = createVisibleWorker(email);
        w.clearAgeCertification();
        w.setBirthdate(birthdate);
        workerRepository.save(w);
        // created_at is not updatable through JPA
        jdbc.update("UPDATE users SET created_at = ? WHERE id = ?", java.sql.Timestamp.from(createdAt), w.getId());
        return w;
    }

    @Test
    @DisplayName("Old test accounts are certified with specimen documents; new accounts and minors are left alone; idempotent")
    void specimens() throws Exception {
        Instant before = TestIdentityDocuments.CUTOFF.minusSeconds(3600);
        Worker old = workerCreated("old@venus.test", before, null);
        Worker minor = workerCreated("minor@venus.test", before, LocalDate.now().minusYears(16));
        Worker recent = workerCreated("new@venus.test", TestIdentityDocuments.CUTOFF.plusSeconds(60), LocalDate.of(1990, 1, 1));
        TestIdentityDocuments runner = new TestIdentityDocuments(workerRepository, ageVerificationRepository, documentRepository, storage);

        tx.executeWithoutResult(t -> runner.run(null));
        tx.executeWithoutResult(t -> runner.run(null));

        Worker certified = reload(old);
        assertThat(certified.isAgeCertified()).isTrue();
        assertThat(certified.getBirthdate()).isEqualTo(TestIdentityDocuments.DEFAULT_BIRTHDATE);
        var documents = documentRepository.findByWorkerIdOrderBySubmittedAtDesc(old.getId());
        assertThat(documents).singleElement().matches(d -> d.isSpecimen());
        String file = documents.get(0).getFrontUrl().substring(documents.get(0).getFrontUrl().lastIndexOf('/') + 1);
        assertThat(storage.findAgeDocument(old.getId(), file)).get().matches(Files::exists);
        assertThat(reload(minor).isAgeCertified()).isFalse();
        assertThat(reload(recent).isAgeCertified()).isFalse();
        assertThat(documentRepository.count()).isEqualTo(1);
    }
}
