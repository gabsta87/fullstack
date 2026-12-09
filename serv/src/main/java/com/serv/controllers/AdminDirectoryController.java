package com.serv.controllers;

import com.serv.database.entities.Admin;
import com.serv.dto.DirectoryDTO.AdminRating;
import com.serv.dto.DirectoryDTO.AdminRatingGroup;
import com.serv.dto.DirectoryDTO.GroupBy;
import com.serv.dto.DirectoryDTO.GroupSort;
import com.serv.dto.DirectoryDTO.Config;
import com.serv.dto.DirectoryDTO.Page;
import com.serv.requests.DirectoryRequests;
import com.serv.services.directory.DirectoryService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

/**
 * Phone directory moderation: ratings with their author's account, hide / show / delete (all in the
 * admin log), and the directory's address with its pairing. A new address drops the paired key, so the
 * key never follows it to another server (see DirectoryService.updateConfig).
 */
@RestController
@RequestMapping("/admin/directory")
@RequiredArgsConstructor
public class AdminDirectoryController {

    private final DirectoryService directoryService;

    @GetMapping("/ratings")
    public Page<AdminRating> ratings(@RequestParam(required = false) UUID workerId,
                                     @RequestParam(required = false) Long entryId,
                                     @RequestParam(required = false) Boolean hidden,
                                     @RequestParam(required = false) String q,
                                     @RequestParam(defaultValue = "0") int page,
                                     @RequestParam(defaultValue = "50") int size) {
        return directoryService.search(workerId, entryId, hidden, q, page, size);
    }

    /**
     * The same ratings grouped by author or by number (by=AUTHOR|NUMBER), searched (q: "#12", or a pseudo / e-mail)
     * and sorted on one column (sort=LAST|RATINGS|HIDDEN|AVERAGE, highest first unless desc=false).
     */
    @GetMapping("/ratings/groups")
    public Page<AdminRatingGroup> groups(@RequestParam GroupBy by,
                                         @RequestParam(required = false) Boolean hidden,
                                         @RequestParam(required = false) String q,
                                         @RequestParam(defaultValue = "LAST") GroupSort sort,
                                         @RequestParam(defaultValue = "true") boolean desc,
                                         @RequestParam(defaultValue = "0") int page,
                                         @RequestParam(defaultValue = "50") int size) {
        return directoryService.groups(by, hidden, q, sort, desc, page, size);
    }

    @PostMapping("/ratings/{ratingId}/hide")
    public AdminRating hide(@PathVariable long ratingId, @Valid @RequestBody(required = false) DirectoryRequests.Hide body,
                            Admin admin) {
        return directoryService.hide(admin, ratingId, body == null ? null : body.reason());
    }

    @PostMapping("/ratings/{ratingId}/unhide")
    public AdminRating unhide(@PathVariable long ratingId, Admin admin) {
        return directoryService.unhide(admin, ratingId);
    }

    @DeleteMapping("/ratings/{ratingId}")
    public ResponseEntity<Void> delete(@PathVariable long ratingId, Admin admin) {
        directoryService.delete(admin, ratingId);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/config")
    public Config config() {
        return directoryService.config();
    }

    @PutMapping("/config")
    public Config updateConfig(@Valid @RequestBody DirectoryRequests.Config body, Admin admin) {
        return directoryService.updateConfig(admin, body.url());
    }

    /** Pairs with the directory at this address, with the code of its logs. */
    @PostMapping("/pair")
    public Config pair(@Valid @RequestBody DirectoryRequests.Pair body, Admin admin) {
        return directoryService.pair(admin, body.url(), body.code());
    }

    /** Replaces the paired key by a new one. */
    @PostMapping("/renew-key")
    public Config renewKey(Admin admin) {
        return directoryService.renewKey(admin);
    }
}
