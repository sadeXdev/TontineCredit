package td.tontinecredit.api.controller;

import jakarta.validation.Valid;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import td.tontinecredit.api.dto.request.LookupRequest;
import td.tontinecredit.api.dto.request.VerifyCodeRequest;
import td.tontinecredit.api.dto.response.LookupResponse;
import td.tontinecredit.api.dto.response.MfiProfileResponse;
import td.tontinecredit.api.service.LenderLookupService;
import td.tontinecredit.api.service.MfiService;

@RestController
@RequestMapping("/api/v1/mfi")
@RequiredArgsConstructor
public class MfiController {

    private final MfiService mfiService;
    private final LenderLookupService lookupService;

    @GetMapping("/me")
    @PreAuthorize("hasRole('LENDER')")
    public MfiProfileResponse me(Authentication authentication) {
        return mfiService.profile(lenderId(authentication));
    }

    // 200 = score available now (member opted in). 202 = a code was sent to the member.
    @PostMapping("/score-lookups")
    @PreAuthorize("hasRole('LENDER')")
    public ResponseEntity<LookupResponse> lookup(Authentication authentication,
                                                 @Valid @RequestBody LookupRequest req) {
        LookupResponse r = lookupService.lookup(lenderId(authentication), req);
        return ResponseEntity.status("ready".equals(r.status()) ? HttpStatus.OK : HttpStatus.ACCEPTED)
                .body(r);
    }

    @PostMapping("/score-lookups/{lookupId}/verify")
    @PreAuthorize("hasRole('LENDER')")
    public LookupResponse verify(Authentication authentication, @PathVariable UUID lookupId,
                                 @Valid @RequestBody VerifyCodeRequest req) {
        return lookupService.verify(lenderId(authentication), lookupId, req.code());
    }

    private UUID lenderId(Authentication authentication) {
        return (UUID) authentication.getPrincipal();
    }
}