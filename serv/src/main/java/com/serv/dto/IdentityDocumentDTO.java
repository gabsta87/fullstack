package com.serv.dto;

import com.serv.database.entities.IdentityDocument;

/** One sending of identity documents, for the admins (private image URLs, served to admins only). */
public record IdentityDocumentDTO(Long id, String frontUrl, String backUrl, String selfieUrl, String submittedAt,
                                  String status, String decidedAt, boolean specimen) {
    public static IdentityDocumentDTO from(IdentityDocument d) {
        return new IdentityDocumentDTO(d.getId(), d.getFrontUrl(), d.getBackUrl(), d.getSelfieUrl(),
                d.getSubmittedAt().toString(), d.getStatus().name(),
                d.getDecidedAt() != null ? d.getDecidedAt().toString() : null, d.isSpecimen());
    }
}
