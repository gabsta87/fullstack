package com.serv.dto;

import com.serv.common.AdminRight;
import com.serv.database.entities.Admin;

import java.util.List;

/**
 * An admin as seen by the team (Administration tab) and by themselves.
 *
 * @param rights effective rights (every right for a super admin)
 */
public record AdminDTO(String id, String username, String email, String role, List<AdminRight> rights,
                       boolean locked, boolean banned) {

    public static AdminDTO from(Admin admin) {
        return new AdminDTO(
                admin.getId().toString(),
                admin.getUsername(),
                admin.getEmail().toString(),
                admin.getRole().toString(),
                admin.effectiveRights().stream().sorted().toList(),
                admin.isLocked(),
                admin.isBanned()
        );
    }
}
