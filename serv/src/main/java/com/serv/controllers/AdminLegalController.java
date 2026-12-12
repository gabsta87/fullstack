package com.serv.controllers;

import com.serv.common.InputLimits;
import com.serv.database.entities.Admin;
import com.serv.database.repositories.LegalTextRepository;
import com.serv.requests.admin.UpdateLegalText;
import com.serv.services.admin.LegalTextService;
import jakarta.validation.Valid;
import com.serv.dto.AdminLegalTextDTO;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Map;

/**
 * Legal texts tab: every admin reads the texts and their history; publishing a version needs the LEGAL right
 * (SecurityConfig).
 */
@RestController
@RequestMapping("/admin/legal")
@RequiredArgsConstructor
public class AdminLegalController {

    private final LegalTextRepository legalTextRepository;
    private final LegalTextService legalTextService;

    /** Publishes a new version of a text. */
    @PostMapping
    public Map<String, Object> publish(@Valid @RequestBody UpdateLegalText req, Admin admin) {
        return Map.of("success", true, "version", legalTextService.publish(req, admin));
    }

    /** The current version of every text in every language. */
    @GetMapping
    @Transactional(readOnly = true)
    public List<AdminLegalTextDTO> current() {
        return legalTextRepository.findCurrentVersions().stream().map(AdminLegalTextDTO::from).toList();
    }

    /** Every version of a text in a language, newest first (empty for a language without a translation yet). */
    @GetMapping("/{key}/{language}")
    @Transactional(readOnly = true)
    public List<AdminLegalTextDTO> history(@PathVariable String key, @PathVariable String language) {
        if (!key.matches(InputLimits.LEGAL_KEY_PATTERN) || !language.matches(InputLimits.SITE_LANGUAGE_PATTERN)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid legal text key or language.");
        }
        if (!legalTextRepository.existsByName(key)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Legal text not found");
        }
        return legalTextRepository.findByNameAndLanguageOrderByVersionDesc(key, language).stream()
                .map(AdminLegalTextDTO::from).toList();
    }
}
