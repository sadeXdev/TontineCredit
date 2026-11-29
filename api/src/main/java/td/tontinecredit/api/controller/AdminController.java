package td.tontinecredit.api.controller;

import jakarta.validation.Valid;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import td.tontinecredit.api.dto.request.ApproveGroupRequest;
import td.tontinecredit.api.dto.response.AdminProfileResponse;
import td.tontinecredit.api.dto.response.AuditLogEntryResponse;
import td.tontinecredit.api.dto.response.PagedResponse;
import td.tontinecredit.api.dto.response.PendingGroupResponse;
import td.tontinecredit.api.service.AdminService;
import td.tontinecredit.api.dto.request.ResolveDisputeRequest;
import td.tontinecredit.api.dto.response.DisputeDetailResponse;
import td.tontinecredit.api.dto.response.DisputeSummaryResponse;
import td.tontinecredit.api.service.DisputeService;

@RestController
@RequestMapping("/api/v1/admin")
@RequiredArgsConstructor
public class AdminController {

    private final AdminService adminService;
    private final DisputeService disputeService;

    @GetMapping("/me")
    @PreAuthorize("hasAnyRole('ADMIN','SUPER_ADMIN')")
    public AdminProfileResponse me(Authentication authentication) {
        return adminService.getProfile((UUID) authentication.getPrincipal());
    }

    @GetMapping("/audit-log")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public PagedResponse<AuditLogEntryResponse> auditLog(
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size) {
        return adminService.getAuditLog(page, size);
    }

    @GetMapping("/groups/pending")
    @PreAuthorize("hasAnyRole('ADMIN','SUPER_ADMIN')")
    public PagedResponse<PendingGroupResponse> pendingGroups(
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size) {
        return adminService.listPendingGroups(page, size);
    }

    @PostMapping("/groups/{groupId}/approve")
    @PreAuthorize("hasAnyRole('ADMIN','SUPER_ADMIN')")
    public Map<String, String> approve(Authentication authentication,
                                       @PathVariable UUID groupId,
                                       @Valid @RequestBody ApproveGroupRequest req) {
        adminService.approveGroup((UUID) authentication.getPrincipal(), groupId, req.note());
        return Map.of("message", "Groupe approuvé.");
    }

    @GetMapping("/disputes")
    @PreAuthorize("hasAnyRole('ADMIN','SUPER_ADMIN')")
    public PagedResponse<DisputeSummaryResponse> disputes(
            @RequestParam(defaultValue = "open") String status,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size) {
        return disputeService.list(status, page, size);
    }

    @GetMapping("/disputes/{disputeId}")
    @PreAuthorize("hasAnyRole('ADMIN','SUPER_ADMIN')")
    public DisputeDetailResponse dispute(@PathVariable UUID disputeId) {
        return disputeService.get(disputeId);
    }

    @PostMapping("/disputes/{disputeId}/resolve")
    @PreAuthorize("hasAnyRole('ADMIN','SUPER_ADMIN')")
    public DisputeDetailResponse resolve(Authentication authentication,
                                         @PathVariable UUID disputeId,
                                         @Valid @RequestBody ResolveDisputeRequest req) {
        return disputeService.resolve((UUID) authentication.getPrincipal(), disputeId,
                req.resolutionType(), req.note());
    }
}