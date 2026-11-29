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
import td.tontinecredit.api.dto.request.CreateSwapRequest;
import td.tontinecredit.api.dto.response.SwapResponse;
import td.tontinecredit.api.service.SwapService;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class SwapController {

    private final SwapService swapService;

    @PostMapping("/groups/{groupId}/swaps")
    public ResponseEntity<SwapResponse> request(Authentication authentication,
                                                @PathVariable UUID groupId,
                                                @Valid @RequestBody CreateSwapRequest req) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(swapService.requestSwap(me(authentication), groupId, req));
    }

    @GetMapping("/groups/{groupId}/swaps")
    public List<SwapResponse> history(Authentication authentication, @PathVariable UUID groupId) {
        return swapService.listForGroup(me(authentication), groupId);
    }

    @PostMapping("/groups/{groupId}/swaps/{swapId}/accept")
    public SwapResponse accept(Authentication authentication,
                               @PathVariable UUID groupId, @PathVariable UUID swapId) {
        return swapService.respond(me(authentication), groupId, swapId, true);
    }

    @PostMapping("/groups/{groupId}/swaps/{swapId}/decline")
    public SwapResponse decline(Authentication authentication,
                                @PathVariable UUID groupId, @PathVariable UUID swapId) {
        return swapService.respond(me(authentication), groupId, swapId, false);
    }

    @PostMapping("/groups/{groupId}/swaps/{swapId}/cancel")
    public SwapResponse cancel(Authentication authentication,
                               @PathVariable UUID groupId, @PathVariable UUID swapId) {
        return swapService.cancel(me(authentication), groupId, swapId);
    }

    @GetMapping("/swaps/awaiting-my-response")
    public List<SwapResponse> awaitingMe(Authentication authentication) {
        return swapService.listAwaitingMyResponse(me(authentication));
    }

    private UUID me(Authentication authentication) {
        return (UUID) authentication.getPrincipal();
    }
}