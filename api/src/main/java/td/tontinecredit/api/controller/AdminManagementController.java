package td.tontinecredit.api.controller;

import jakarta.validation.Valid;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import td.tontinecredit.api.dto.request.CreateAdminRequest;
import td.tontinecredit.api.dto.response.AdminSummaryResponse;
import td.tontinecredit.api.dto.response.CreatedAdminResponse;
import td.tontinecredit.api.dto.response.PagedResponse;
import td.tontinecredit.api.service.AdminManagementService;

@RestController
@RequestMapping("/api/v1/admin/admins")
@RequiredArgsConstructor
@PreAuthorize("hasRole('SUPER_ADMIN')")
public class AdminManagementController {

    private final AdminManagementService service;

    @PostMapping
    public ResponseEntity<CreatedAdminResponse> create(Authentication authentication,
                                                       @Valid @RequestBody CreateAdminRequest req) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.create(adminId(authentication), req));
    }

    @GetMapping
    public PagedResponse<AdminSummaryResponse> list(@RequestParam(defaultValue = "1") int page,
                                                    @RequestParam(defaultValue = "20") int size) {
        return service.list(page, size);
    }

    @PostMapping("/{adminId}/deactivate")
    public AdminSummaryResponse deactivate(Authentication authentication, @PathVariable UUID adminId) {
        return service.setActive(adminId(authentication), adminId, false);
    }

    @PostMapping("/{adminId}/reactivate")
    public AdminSummaryResponse reactivate(Authentication authentication, @PathVariable UUID adminId) {
        return service.setActive(adminId(authentication), adminId, true);
    }

    private UUID adminId(Authentication authentication) {
        return (UUID) authentication.getPrincipal();
    }
}