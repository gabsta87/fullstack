package com.serv.configuration;

import com.serv.common.CertificationStatus;
import com.serv.database.entities.AgeVerification;
import com.serv.database.entities.IdentityDocument;
import com.serv.database.entities.Worker;
import com.serv.database.repositories.AgeVerificationRepository;
import com.serv.database.repositories.IdentityDocumentRepository;
import com.serv.database.repositories.WorkerRepository;
import com.serv.services.MediaStorageService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * Test data only (dev and staging profiles, never prod): the test advertiser accounts created before identity
 * documents became mandatory get generated specimen documents (drawn shapes, no real document) and a certified age,
 * so they stay published; their phone number counts as confirmed by SMS. Accounts created after {@link #CUTOFF} go
 * through the real flow. Minors are left alone.
 * Idempotent: an account that already has documents is skipped.
 */
@Slf4j
@Component
@Profile({"dev", "staging"})
@Order // after the test data (TestDataInitializer)
@RequiredArgsConstructor
public class TestIdentityDocuments implements ApplicationRunner {

    /** Test accounts existing when the identity documents became mandatory. */
    static final Instant CUTOFF = Instant.parse("2026-12-15T00:00:00Z");
    /** Birthdate given to a test account that had none. */
    static final LocalDate DEFAULT_BIRTHDATE = LocalDate.of(1995, 6, 15);

    private final WorkerRepository workerRepository;
    private final AgeVerificationRepository ageVerificationRepository;
    private final IdentityDocumentRepository documentRepository;
    private final MediaStorageService storage;

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        int done = 0;
        for (Worker worker : workerRepository.findAll()) {
            if (worker.isClosed() || worker.getCreatedAt() == null || !worker.getCreatedAt().isBefore(CUTOFF)) continue;
            if (documentRepository.existsByWorkerId(worker.getId())) continue;
            if (worker.isMinor()) continue;
            try {
                certifyWithSpecimens(worker);
                done++;
            } catch (IOException e) {
                log.warn("Could not create the specimen identity documents of test worker {}: {}", worker.getId(), e.getMessage());
            }
        }
        if (done > 0) log.info("Test data: specimen identity documents and certified age for {} worker(s)", done);

        // The phone number confirmed by SMS became mandatory too: the numbers of these test accounts count as confirmed
        int phones = 0;
        for (Worker worker : workerRepository.findAll()) {
            if (worker.isClosed() || worker.getCreatedAt() == null || !worker.getCreatedAt().isBefore(CUTOFF)) continue;
            if (worker.getPhone() == null || worker.getPhone().isBlank() || worker.getPhoneVerifiedAt() != null) continue;
            worker.setPhoneVerifiedAt(Instant.now());
            workerRepository.save(worker);
            phones++;
        }
        if (phones > 0) log.info("Test data: phone number considered verified for {} worker(s)", phones);
    }

    /** Generated front, back and selfie, recorded as a certified sending. Also used for generated test profiles. */
    public void certifyWithSpecimens(Worker worker) throws IOException {
        if (worker.getBirthdate() == null) worker.setBirthdate(DEFAULT_BIRTHDATE);
        String front = storage.saveGeneratedAgeDocument(card(new Color(0xC8D8E8), false), worker.getId());
        String back = storage.saveGeneratedAgeDocument(card(new Color(0xD8E8C8), true), worker.getId());
        String selfie = storage.saveGeneratedAgeDocument(selfie(), worker.getId());
        LocalDateTime now = LocalDateTime.now();

        IdentityDocument document = new IdentityDocument(worker, front, back, selfie, now);
        document.setStatus(CertificationStatus.CERTIFIED);
        document.setDecidedAt(now);
        document.setSpecimen(true);
        documentRepository.save(document);

        AgeVerification v = ageVerificationRepository.findByWorkerId(worker.getId()).orElseGet(() -> new AgeVerification(worker));
        v.submit(front, back, selfie);
        v.setStatus(CertificationStatus.CERTIFIED);
        v.setProcessedAt(now);
        v.setDocumentBirthdate(worker.getBirthdate());
        ageVerificationRepository.save(v);

        worker.certifyAge(worker.getBirthdate(), now);
        workerRepository.save(worker);
    }

    /** An identity card shape: photo box and lines (no text: fonts may be missing on the server). */
    private static BufferedImage card(Color background, boolean back) {
        BufferedImage image = new BufferedImage(856, 540, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        g.setColor(background);
        g.fillRect(0, 0, 856, 540);
        g.setColor(new Color(0x8A2B2B));
        g.setStroke(new BasicStroke(14));
        g.drawLine(0, 540, 856, 0); // "specimen" diagonal
        g.setColor(new Color(0x555555));
        if (!back) g.fillRect(40, 120, 220, 290);
        for (int i = 0; i < 6; i++) g.fillRect(back ? 40 : 300, 130 + i * 50, back ? 760 : 500, 18);
        g.dispose();
        return image;
    }

    /** A head and shoulders holding a card. */
    private static BufferedImage selfie() {
        BufferedImage image = new BufferedImage(600, 800, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        g.setColor(new Color(0xE8E0D8));
        g.fillRect(0, 0, 600, 800);
        g.setColor(new Color(0x7A6A5A));
        g.fillOval(200, 120, 200, 240);
        g.fillRoundRect(110, 380, 380, 420, 120, 120);
        g.setColor(new Color(0xC8D8E8));
        g.fillRect(330, 520, 214, 135);
        g.setColor(new Color(0x8A2B2B));
        g.setStroke(new BasicStroke(10));
        g.drawLine(0, 800, 600, 0);
        g.dispose();
        return image;
    }
}
