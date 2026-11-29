package td.tontinecredit.api.controller;

import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import td.tontinecredit.api.dto.request.RecordContributionRequest;
import td.tontinecredit.api.dto.response.AwaitingConfirmationResponse;
import td.tontinecredit.api.dto.response.ContributionResponse;
import td.tontinecredit.api.service.ContributionService;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class ContributionController {

    private final ContributionService contributionService;

    @PostMapping("/groups/{groupId}/cycles/{cycleNumber}/contributions")
    public ResponseEntity<ContributionResponse> record(Authentication authentication,
                                                       @PathVariable UUID groupId,
                                                       @PathVariable int cycleNumber,
                                                       @Valid @RequestBody RecordContributionRequest req) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(contributionService.record(me(authentication), groupId, cycleNumber, req));
    }

    @GetMapping("/groups/{groupId}/cycles/{cycleNumber}/contributions")
    public List<ContributionResponse> list(Authentication authentication,
                                           @PathVariable UUID groupId,
                                           @PathVariable int cycleNumber) {
        return contributionService.listForCycle(me(authentication), groupId, cycleNumber);
    }

    @PostMapping("/groups/{groupId}/cycles/{cycleNumber}/payments/{paymentId}/confirm")
    public ContributionResponse confirm(Authentication authentication,
                                        @PathVariable UUID groupId,
                                        @PathVariable int cycleNumber,
                                        @PathVariable UUID paymentId) {
        return contributionService.confirm(me(authentication), groupId, cycleNumber, paymentId);
    }

    @PostMapping("/groups/{groupId}/cycles/{cycleNumber}/payments/{paymentId}/void")
    public ContributionResponse voidPayment(Authentication authentication,
                                            @PathVariable UUID groupId,
                                            @PathVariable int cycleNumber,
                                            @PathVariable UUID paymentId) {
        return contributionService.voidPayment(me(authentication), groupId, cycleNumber, paymentId);
    }

    @GetMapping("/contributions/awaiting-my-confirmation")
    public List<AwaitingConfirmationResponse> awaiting(Authentication authentication) {
        return contributionService.awaitingMyConfirmation(me(authentication));
    }

    private UUID me(Authentication authentication) {
        return (UUID) authentication.getPrincipal();
    }
}