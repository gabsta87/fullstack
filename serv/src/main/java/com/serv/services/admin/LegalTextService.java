package com.serv.services.admin;

import com.serv.common.ApiException;
import com.serv.common.SettingKey;
import com.serv.database.entities.Admin;
import com.serv.database.entities.LegalText;
import com.serv.database.repositories.LegalTextRepository;
import com.serv.database.repositories.WorkerRepository;
import com.serv.requests.admin.UpdateLegalText;
import com.serv.services.AdminAuditService;
import com.serv.services.SettingsService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;

/**
 * Publication of the legal texts (LEGAL right). Each change is a new version: earlier ones stay, as proof of what
 * each user accepted. A new version of the advertisers' terms must be accepted again (unless marked minor): the
 * advertisers keep a public profile for the days set in the settings to do it.
 */
@Service
@RequiredArgsConstructor
public class LegalTextService {

    private final LegalTextRepository legalTextRepository;
    private final WorkerRepository workerRepository;
    private final SettingsService settingsService;
    private final AdminAuditService audit;

    /** @return the number of the new version */
    @Transactional
    public int publish(UpdateLegalText req, Admin admin) {
        var current = legalTextRepository.findFirstByNameAndLanguageOrderByVersionDesc(req.key(), req.language());
        if (current.isPresent() && current.get().getContent().equals(req.content())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Same text as the current version.");
        }
        int previous = current.map(LegalText::getVersion).orElse(0);
        boolean minor = previous > 0 && Boolean.TRUE.equals(req.minorChange());
        LegalText legal = new LegalText();
        legal.setName(req.key());
        legal.setLanguage(req.language());
        legal.setContent(req.content());
        legal.setVersion(previous + 1);
        legal.setLastUpdate(LocalDateTime.now());
        legal.setAuthor(admin);
        legal.setMinorChange(minor);
        legalTextRepository.save(legal);

        String details = "Legal text updated: " + req.key() + " (" + req.language() + ") v" + legal.getVersion();
        if (minor) {
            details += ", minor change: earlier acceptances kept";
        } else if (LegalText.WORKER_TERMS.equals(req.key())) {
            int days = settingsService.get(SettingKey.TERMS_ACCEPTANCE_DAYS);
            Instant graceUntil = days > 0 ? Instant.now().plus(Duration.ofDays(days)) : null;
            int advertisers = workerRepository.clearTermsAcceptance(req.language(), graceUntil);
            details += ", " + advertisers + " advertiser(s) must accept it again within " + days + " day(s)";
        }
        audit.log(admin, "UPDATE_LEGAL_TEXT", legal, details, null);
        return legal.getVersion();
    }
}
