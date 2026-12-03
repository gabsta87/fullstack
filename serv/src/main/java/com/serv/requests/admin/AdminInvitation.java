package com.serv.requests.admin;

import com.serv.common.AdminRight;
import com.serv.common.InputLimits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.util.Set;

/**
 * Invitation of a new admin.
 *
 * @param rights     rights of the new admin (null: AdminRight#defaults; empty: refused, an admin needs at least one right)
 * @param superAdmin true: the new account is a super admin (every right; only a super admin may invite one)
 */
public record AdminInvitation(@NotBlank @Size(max = InputLimits.EMAIL_MAX) String email,
                              @Size(max = 4) Set<AdminRight> rights,
                              Boolean superAdmin) {

    public boolean asSuperAdmin() {
        return Boolean.TRUE.equals(superAdmin);
    }
}
