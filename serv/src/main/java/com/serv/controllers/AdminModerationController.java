package com.serv.controllers;

import com.serv.database.entities.Admin;
import com.serv.dto.AdminWorkerReportDTO;
import com.serv.dto.CommentDTO;
import com.serv.dto.FlaggedCommentDTO;
import com.serv.services.admin.CommentModerationService;
import com.serv.services.admin.ReportModerationService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** Reports tab: the visitors' reports on advertisers and the comments flagged by the advertisers. */
@RestController
@RequiredArgsConstructor
@RequestMapping("/admin")
@PreAuthorize("hasAnyRole('ADMIN', 'SUPER_ADMIN')")
public class AdminModerationController {

    private final CommentModerationService comments;
    private final ReportModerationService reports;

    @GetMapping("/comments/flagged")
    public List<FlaggedCommentDTO> flaggedComments() {
        return comments.flagged();
    }

    /** The advertiser's remaining comments back. */
    @DeleteMapping("/comments/{id}")
    public List<CommentDTO> deleteComment(@PathVariable Long id, Admin admin) {
        return comments.delete(id, admin);
    }

    /** The body is the new text, as is. */
    @PatchMapping("/comments/{id}")
    public CommentDTO editComment(@PathVariable Long id, @RequestBody String content, Admin admin) {
        return comments.edit(id, content, admin);
    }

    @PostMapping("/comments/{id}/restore")
    public CommentDTO restoreComment(@PathVariable Long id, Admin admin) {
        return comments.restore(id, admin);
    }

    @PostMapping("/comments/{id}/reject")
    public CommentDTO rejectComment(@PathVariable Long id, Admin admin) {
        return comments.reject(id, admin);
    }

    @GetMapping("/reports-summary")
    public List<AdminWorkerReportDTO> reportsSummary() {
        return reports.summary();
    }

    @PostMapping("/reports/{reportId}/dismiss")
    public AdminWorkerReportDTO.ReportDetailDTO dismissReport(@PathVariable Long reportId, Admin admin) {
        return reports.dismiss(reportId, admin);
    }
}
