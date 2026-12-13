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
import td.tontinecredit.api.dto.request.MfiDecisionRequest;
import td.tontinecredit.api.dto.response.PagedResponse;
import td.tontinecredit.api.dto.response.PendingMfiResponse;
import td.tontinecredit.api.service.MfiAdminService;

@RestController
@RequestMapping("/api/v1/admin/mfis")
@RequiredArgsConstructor
public class MfiAdminController {

    private final MfiAdminService mfiAdminService;

    @GetMapping("/pending")
    @PreAuthorize("hasAnyRole('ADMIN','SUPER_ADMIN')")
    public PagedResponse<PendingMfiResponse> pending(@RequestParam(defaultValue = "1") int page,
                                                     @RequestParam(defaultValue = "20") int size) {
        return mfiAdminService.listPending(page, size);
    }

    @PostMapping("/{mfiId}/approve")
    @PreAuthorize("hasAnyRole('ADMIN','SUPER_ADMIN')")
    public Map<String, String> approve(Authentication authentication, @PathVariable UUID mfiId,
                                       @Valid @RequestBody MfiDecisionRequest req) {
        mfiAdminService.approve((UUID) authentication.getPrincipal(), mfiId, req.note());
        return Map.of("message", "Institution approuvée.");
    }

    @PostMapping("/{mfiId}/reject")
    @PreAuthorize("hasAnyRole('ADMIN','SUPER_ADMIN')")
    public Map<String, String> reject(Authentication authentication, @PathVariable UUID mfiId,
                                      @Valid @RequestBody MfiDecisionRequest req) {
        mfiAdminService.reject((UUID) authentication.getPrincipal(), mfiId, req.note());
        return Map.of("message", "Demande refusée.");
    }

    @PostMapping("/{mfiId}/suspend")
    @PreAuthorize("hasAnyRole('ADMIN','SUPER_ADMIN')")
    public Map<String, String> suspend(Authentication authentication, @PathVariable UUID mfiId,
                                       @Valid @RequestBody MfiDecisionRequest req) {
        mfiAdminService.suspend((UUID) authentication.getPrincipal(), mfiId, req.note());
        return Map.of("message", "Institution suspendue.");
    }
}