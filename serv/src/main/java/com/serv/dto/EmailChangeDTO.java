package com.serv.dto;

import com.serv.database.entities.VenusUser;
import com.serv.services.EmailChangeService;

/**
 * The account's address and, while a change waits for its code, the new address, when the code ends and when a new
 * one can be asked for.
 */
public record EmailChangeDTO(String email, String pendingEmail, String codeExpiresAt, String resendAt) {

    public static EmailChangeDTO from(VenusUser user) {
        boolean pending = user.getPendingEmail() != null;
        return new EmailChangeDTO(
                user.getEmail().getValue(),
                user.getPendingEmail(),
                pending && user.getEmailCodeExpiresAt() != null ? user.getEmailCodeExpiresAt().toString() : null,
                user.getEmailCodeSentAt() != null
                        ? user.getEmailCodeSentAt().plus(EmailChangeService.RESEND_DELAY).toString() : null);
    }
}
