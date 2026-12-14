package com.serv.controllers;

import com.serv.database.entities.VenusUser;
import com.serv.dto.EmailChangeDTO;
import com.serv.requests.ConfirmEmailCode;
import com.serv.requests.SendEmailCode;
import com.serv.configuration.JwtProvider;
import com.serv.services.EmailChangeService;
import com.serv.services.EmailChangeService.EmailChangeException;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The account's email address, changed with a code sent to the new address ({@code /account/email}, every role).
 * Refusals answer {@code {"error", "reason", "attemptsLeft"}}, like the phone number's: the page explains each reason.
 */
@RestController
@RequestMapping("/account/email")
@RequiredArgsConstructor
public class EmailChangeController {

    private final EmailChangeService emailChanges;
    private final JwtProvider jwtProvider;

    @GetMapping
    public EmailChangeDTO state(VenusUser user) {
        return emailChanges.state(user);
    }

    /** Sends a code to the new address (current password required). */
    @PostMapping("/code")
    public EmailChangeDTO sendCode(@Valid @RequestBody SendEmailCode req, VenusUser user) {
        return emailChanges.sendCode(req.email(), req.oldPassword(), user);
    }

    /** The code received: the address changes and the caller gets a new token (other sessions are closed). */
    @PostMapping("/verify")
    public ResponseEntity<EmailChangeDTO> verify(@Valid @RequestBody ConfirmEmailCode req, VenusUser user) {
        VenusUser changed = emailChanges.confirm(req.code(), user);
        return ResponseEntity.ok()
                .header(AccountController.NEW_TOKEN_HEADER, jwtProvider.generateToken(changed))
                .body(EmailChangeDTO.from(changed));
    }

    /** Gives up the address waiting for its code. */
    @DeleteMapping("/code")
    public EmailChangeDTO cancel(VenusUser user) {
        return emailChanges.cancel(user);
    }

    @ExceptionHandler(EmailChangeException.class)
    public ResponseEntity<Map<String, Object>> refused(EmailChangeException e) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("error", "Email change refused.");
        body.put("reason", e.getReason());
        if (e.getAttemptsLeft() != null) body.put("attemptsLeft", e.getAttemptsLeft());
        return ResponseEntity.status(e.getStatus()).body(body);
    }
}
