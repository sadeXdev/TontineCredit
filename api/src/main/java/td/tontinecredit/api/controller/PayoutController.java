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
import td.tontinecredit.api.dto.request.RecordPayoutRequest;
import td.tontinecredit.api.dto.request.RespondRequest;
import td.tontinecredit.api.dto.response.PayoutResponse;
import td.tontinecredit.api.dto.response.PayoutTaskResponse;
import td.tontinecredit.api.service.PayoutService;
import java.util.Map;
import td.tontinecredit.api.dto.request.StatementRequest;
import td.tontinecredit.api.service.DisputeService;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class PayoutController {

    private final PayoutService payoutService;
    private final DisputeService disputeService;

    @PostMapping("/groups/{groupId}/cycles/{cycleNumber}/payout")
    public ResponseEntity<PayoutResponse> record(Authentication authentication,
                                                 @PathVariable UUID groupId,
                                                 @PathVariable int cycleNumber,
                                                 @Valid @RequestBody RecordPayoutRequest req) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(payoutService.record(me(authentication), groupId, cycleNumber, req));
    }

    @GetMapping("/groups/{groupId}/cycles/{cycleNumber}/payout")
    public PayoutResponse get(Authentication authentication,
                              @PathVariable UUID groupId, @PathVariable int cycleNumber) {
        return payoutService.get(me(authentication), groupId, cycleNumber);
    }

    @PostMapping("/groups/{groupId}/cycles/{cycleNumber}/payout/recipient-response")
    public PayoutResponse recipient(Authentication authentication,
                                    @PathVariable UUID groupId, @PathVariable int cycleNumber,
                                    @Valid @RequestBody RespondRequest req) {
        return payoutService.respondAsRecipient(me(authentication), groupId, cycleNumber, req);
    }

    @PostMapping("/groups/{groupId}/cycles/{cycleNumber}/payout/witness-response")
    public PayoutResponse witness(Authentication authentication,
                                  @PathVariable UUID groupId, @PathVariable int cycleNumber,
                                  @Valid @RequestBody RespondRequest req) {
        return payoutService.respondAsWitness(me(authentication), groupId, cycleNumber, req);
    }

    @GetMapping("/payouts/awaiting-my-response")
    public List<PayoutTaskResponse> myTasks(Authentication authentication) {
        return payoutService.myTasks(me(authentication));
    }

    @PostMapping("/groups/{groupId}/cycles/{cycleNumber}/payout/dispute/statement")
    public ResponseEntity<Map<String, String>> statement(Authentication authentication,
                                                         @PathVariable UUID groupId,
                                                         @PathVariable int cycleNumber,
                                                         @Valid @RequestBody StatementRequest req) {
        disputeService.addStatement(me(authentication), groupId, cycleNumber, req.statement());
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(Map.of("message", "Déclaration enregistrée."));
    }

    private UUID me(Authentication authentication) {
        return (UUID) authentication.getPrincipal();
    }
}