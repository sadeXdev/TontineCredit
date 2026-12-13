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
import td.tontinecredit.api.dto.request.ReviewNoteRequest;
import td.tontinecredit.api.dto.response.FlagResponse;
import td.tontinecredit.api.dto.response.PagedResponse;
import td.tontinecredit.api.service.AnomalyService;

@RestController
@RequestMapping("/api/v1/admin/flags")
@RequiredArgsConstructor
@PreAuthorize("hasAnyRole('ADMIN','SUPER_ADMIN')")
public class AnomalyController {

    private final AnomalyService anomalyService;

    @GetMapping
    public PagedResponse<FlagResponse> list(@RequestParam(defaultValue = "open") String status,
                                            @RequestParam(required = false) String kind,
                                            @RequestParam(defaultValue = "1") int page,
                                            @RequestParam(defaultValue = "20") int size) {
        return anomalyService.list(status, kind, page, size);
    }

    @PostMapping("/{flagId}/confirm")
    public FlagResponse confirm(Authentication authentication, @PathVariable UUID flagId,
                                @Valid @RequestBody ReviewNoteRequest req) {
        return anomalyService.review(adminId(authentication), flagId, true, req.note());
    }

    @PostMapping("/{flagId}/dismiss")
    public FlagResponse dismiss(Authentication authentication, @PathVariable UUID flagId,
                                @Valid @RequestBody ReviewNoteRequest req) {
        return anomalyService.review(adminId(authentication), flagId, false, req.note());
    }

    // Runs the detectors now instead of waiting for the hourly job
    @PostMapping("/scan")
    public Map<String, Integer> scan() {
        return anomalyService.scan();
    }

    private UUID adminId(Authentication authentication) {
        return (UUID) authentication.getPrincipal();
    }
}