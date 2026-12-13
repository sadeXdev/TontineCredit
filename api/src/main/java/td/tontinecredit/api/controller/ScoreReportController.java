package td.tontinecredit.api.controller;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import td.tontinecredit.api.dto.response.ReportSummaryResponse;
import td.tontinecredit.api.service.ScoreReportService;

@RestController
@RequestMapping("/api/v1/members/me/score-reports")
@RequiredArgsConstructor
@PreAuthorize("hasRole('MEMBER')")
public class ScoreReportController {

    private final ScoreReportService reportService;

    // Creates a new report and returns the PDF itself. The secret link exists only in this PDF.
    @PostMapping
    public ResponseEntity<byte[]> create(Authentication authentication) {
        ScoreReportService.Created c = reportService.create(memberId(authentication));
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                        .filename("tontinecredit-score.pdf").build().toString())
                .header("X-Report-Id", c.reportId().toString())
                .cacheControl(CacheControl.noStore())
                .body(c.pdf());
    }

    @GetMapping
    public List<ReportSummaryResponse> list(Authentication authentication) {
        return reportService.list(memberId(authentication));
    }

    @DeleteMapping("/{reportId}")
    public Map<String, String> revoke(Authentication authentication, @PathVariable UUID reportId) {
        reportService.revoke(memberId(authentication), reportId);
        return Map.of("message", "Rapport révoqué. Le code QR ne fonctionne plus.");
    }

    private UUID memberId(Authentication authentication) {
        return (UUID) authentication.getPrincipal();
    }
}