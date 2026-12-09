package com.serv.services.admin;

import com.serv.common.ReportStatus;
import com.serv.database.entities.Admin;
import com.serv.database.entities.Report;
import com.serv.database.entities.Worker;
import com.serv.database.repositories.ReportRepository;
import com.serv.dto.AdminWorkerReportDTO;
import com.serv.services.AdminAuditService;
import com.serv.services.SseStreamService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import static com.serv.services.AdminAuditService.excerpt;

/**
 * Reports of advertisers by visitors (reports tab): grouped per advertiser, and dismissed by an admin when not
 * justified (kept, so that the "all reports" view and the audit log still show them).
 */
@Service
@RequiredArgsConstructor
public class ReportModerationService {

    private final ReportRepository reportRepository;
    private final SseStreamService sse;
    private final AdminAuditService audit;

    /** Every reported advertiser with all their reports (newest first), the most pending reports first. */
    @Transactional(readOnly = true)
    public List<AdminWorkerReportDTO> summary() {
        Map<Worker, List<Report>> byWorker = reportRepository.findAll().stream().collect(Collectors.groupingBy(Report::getWorker));
        return byWorker.entrySet().stream()
                .map(entry -> {
                    Worker worker = entry.getKey();
                    List<Report> reports = entry.getValue();
                    long pending = reports.stream().filter(r -> r.getStatus() == ReportStatus.PENDING).count();
                    List<AdminWorkerReportDTO.ReportDetailDTO> details = reports.stream()
                            .map(AdminWorkerReportDTO.ReportDetailDTO::from)
                            .sorted(Comparator.comparing(AdminWorkerReportDTO.ReportDetailDTO::createdAt).reversed())
                            .toList();
                    return new AdminWorkerReportDTO(worker.getId(), worker.getUsername(), worker.getEmail().getValue(),
                            worker.isBanned(), worker.isLocked(), pending, details);
                })
                // Profiles whose reports are all dismissed are kept: the "all reports" view still shows them
                .sorted(Comparator.comparingLong(AdminWorkerReportDTO::reportCount).reversed())
                .toList();
    }

    @Transactional
    public AdminWorkerReportDTO.ReportDetailDTO dismiss(Long reportId, Admin admin) {
        Report report = reportRepository.findById(reportId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Report not found"));
        report.setStatus(ReportStatus.DISMISSED);
        reportRepository.save(report);

        // The reported profile is the target; the report itself (id, text) is kept with it, so the log shows what was dismissed
        String reason = excerpt(report.getReason());
        audit.log(admin, "DISMISS_REPORT", report.getWorker(), "Report #" + report.getId() + " dismissed: " + reason,
                Map.of("reportId", report.getId(), "reason", reason));
        sse.broadcastAdminEvent("REPORT_UPDATED", report.getId());
        return AdminWorkerReportDTO.ReportDetailDTO.from(report);
    }
}
