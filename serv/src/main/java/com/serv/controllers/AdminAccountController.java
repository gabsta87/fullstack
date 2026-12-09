package com.serv.controllers;

import com.serv.database.entities.Admin;
import com.serv.dto.AdminDTO;
import com.serv.dto.AdminUserDTO;
import com.serv.dto.WorkerFullProfileDTO;
import com.serv.requests.admin.AdminInvitation;
import com.serv.requests.admin.UpdateWorkerDays;
import com.serv.requests.admin.UpdateWorkerStatus;
import com.serv.services.admin.AdminAccountService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Users tab: the accounts, their status (ban, lock), deletion, the advertisers' days, admin invitations. */
@RestController
@RequiredArgsConstructor
@RequestMapping("/admin")
@PreAuthorize("hasAnyRole('ADMIN', 'SUPER_ADMIN')")
public class AdminAccountController {

    private final AdminAccountService accounts;

    @GetMapping("/users")
    public List<AdminUserDTO> getAllUsers() {
        return accounts.users();
    }

    @DeleteMapping("/users/{id}")
    public Map<String, String> deleteUser(@PathVariable UUID id, Admin admin) {
        accounts.delete(id, admin);
        return Map.of("message", "User deleted successfully");
    }

    @GetMapping("/workers/{workerId}")
    public WorkerFullProfileDTO getWorkerProfile(@PathVariable UUID workerId) {
        return accounts.workerProfile(workerId);
    }

    @PostMapping("/profiles/{id}/status")
    public AdminUserDTO updateStatus(@PathVariable UUID id, @RequestBody UpdateWorkerStatus req, Admin admin) {
        return accounts.updateStatus(id, req, admin);
    }

    @PostMapping("/profiles/update-days")
    public WorkerFullProfileDTO updateDays(@Valid @RequestBody UpdateWorkerDays req, Admin admin) {
        return accounts.updateDays(req, admin);
    }

    @PostMapping("/invite")
    public AdminDTO invite(@Valid @RequestBody AdminInvitation req, Admin admin) {
        return accounts.invite(req, admin);
    }
}
