package td.tontinecredit.api.controller;

import jakarta.validation.Valid;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import td.tontinecredit.api.dto.request.ConsentRequest;
import td.tontinecredit.api.dto.response.AccessLogEntryResponse;
import td.tontinecredit.api.dto.response.ConsentResponse;
import td.tontinecredit.api.dto.response.PagedResponse;
import td.tontinecredit.api.service.MemberConsentService;

@RestController
@RequestMapping("/api/v1/members/me")
@RequiredArgsConstructor
@PreAuthorize("hasRole('MEMBER')")
public class LenderConsentController {

    private final MemberConsentService consentService;

    @GetMapping("/lender-consent")
    public ConsentResponse get(Authentication authentication) {
        return consentService.get((UUID) authentication.getPrincipal());
    }

    @PutMapping("/lender-consent")
    public ConsentResponse set(Authentication authentication, @Valid @RequestBody ConsentRequest req) {
        return consentService.set((UUID) authentication.getPrincipal(), req.enabled());
    }

    @GetMapping("/lender-access-log")
    public PagedResponse<AccessLogEntryResponse> accessLog(Authentication authentication,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size) {
        return consentService.accessLog((UUID) authentication.getPrincipal(), page, size);
    }
}