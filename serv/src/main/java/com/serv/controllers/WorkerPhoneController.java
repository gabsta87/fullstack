package com.serv.controllers;

import com.serv.configuration.RequestLoggingFilter;
import com.serv.database.entities.Worker;
import com.serv.dto.WorkerFullProfileDTO;
import com.serv.requests.ConfirmPhoneCode;
import com.serv.requests.SendPhoneCode;
import com.serv.services.worker.PhoneVerificationService;
import com.serv.services.worker.PhoneVerificationService.PhoneVerificationException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The advertiser's phone number, confirmed by a code received by SMS ({@code /account/worker/phone}). Refusals
 * answer {@code {"error", "reason", "attemptsLeft"}}: the page explains each reason.
 */
@RestController
@RequestMapping("/account/worker/phone")
@PreAuthorize("hasRole('WORKER')")
@RequiredArgsConstructor
public class WorkerPhoneController {

    private final PhoneVerificationService phones;

    /** Sends a code to the number; it replaces the current one only once the code is confirmed. */
    @PostMapping("/code")
    public WorkerFullProfileDTO sendCode(@Valid @RequestBody SendPhoneCode req, HttpServletRequest request, Worker worker) {
        return phones.sendCode(req.phone(), req.language(), RequestLoggingFilter.clientIp(request), worker);
    }

    @PostMapping("/verify")
    public WorkerFullProfileDTO verify(@Valid @RequestBody ConfirmPhoneCode req, Worker worker) {
        return phones.confirm(req.code(), worker);
    }

    /** Gives up the number waiting for its code. */
    @DeleteMapping("/code")
    public WorkerFullProfileDTO cancel(Worker worker) {
        return phones.cancel(worker);
    }

    @ExceptionHandler(PhoneVerificationException.class)
    public ResponseEntity<Map<String, Object>> refused(PhoneVerificationException e) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("error", "Phone verification refused.");
        body.put("reason", e.getReason());
        if (e.getAttemptsLeft() != null) body.put("attemptsLeft", e.getAttemptsLeft());
        return ResponseEntity.status(e.getStatus()).body(body);
    }
}
