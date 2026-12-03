package com.serv.dto;

import com.serv.common.AdminRight;
import com.serv.database.entities.Admin;
import com.serv.database.entities.VenusUser;
import com.serv.database.entities.Worker;

import java.util.List;

/**
 * The signed-in account (login, session check).
 *
 * @param rights effective rights of an admin, so the dashboard shows only what they may do (null for others);
 *               the backend checks them anyway
 * @param email        the account's own address (shown on its account page)
 * @param termsDeadline while termsPending: until when the profile stays public (a new version was published),
 *                      null when it is already hidden
 * @param termsPending an advertiser who has not accepted the current worker terms (their profile is hidden
 *                     until then); null for the other accounts
 * @param pseudonymMissing an admin who has not chosen a pseudonym yet: only their account is open to them;
 *                         null for the other accounts
 */
public record VenusUserDTO(
    String id,
    String username,
    String email,
    String role,
    List<AdminRight> rights,
    Boolean termsPending,
    java.time.Instant termsDeadline,
    Boolean pseudonymMissing
) {
    public static VenusUserDTO from(VenusUser u) {
        return new VenusUserDTO(
                u.getId().toString(),
                u.getUsername(),
                u.getEmail() == null ? null : u.getEmail().getValue(),
                u.getRole().toString(),
                u instanceof Admin admin ? admin.effectiveRights().stream().sorted().toList() : null,
                u instanceof Worker worker ? !worker.isTermsAccepted() : null,
                u instanceof Worker worker && !worker.isTermsAccepted() && worker.termsAllowPublic()
                        ? worker.getTermsGraceUntil() : null,
                u instanceof Admin admin ? !admin.hasPseudonym() : null
        );
    }

}
