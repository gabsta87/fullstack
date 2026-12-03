package com.directory.api;

import com.directory.api.Requests.KeyRequest;
import com.directory.api.Requests.PairRequest;
import com.directory.service.PairingService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.util.Map;

/** Pairing with the Venus backend (see PairingService). */
@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class PairingController {

    private final PairingService pairing;

    /** No key needed: the one-time code from the logs stands for it. */
    @PostMapping("/pair")
    public Map<String, Instant> pair(@Valid @RequestBody PairRequest body) {
        return Map.of("pairedAt", pairing.pair(body.code(), body.key()));
    }

    /** With the current key: Venus replaces it by a new one. */
    @PutMapping("/partner/key")
    public ResponseEntity<Void> changeKey(@Valid @RequestBody KeyRequest body) {
        pairing.changeKey(body.key());
        return ResponseEntity.noContent().build();
    }
}
