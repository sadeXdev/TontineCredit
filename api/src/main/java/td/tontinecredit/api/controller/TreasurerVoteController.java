package td.tontinecredit.api.controller;

import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import td.tontinecredit.api.dto.request.BallotRequest;
import td.tontinecredit.api.dto.request.ProposeTreasurerRequest;
import td.tontinecredit.api.dto.response.TreasurerVoteResponse;
import td.tontinecredit.api.service.TreasurerVoteService;

@RestController
@RequestMapping("/api/v1/groups/{groupId}/treasurer-votes")
@RequiredArgsConstructor
public class TreasurerVoteController {

    private final TreasurerVoteService service;

    @PostMapping
    public ResponseEntity<TreasurerVoteResponse> propose(Authentication authentication, @PathVariable UUID groupId,
                                                         @Valid @RequestBody ProposeTreasurerRequest req) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.propose(memberId(authentication), groupId, req));
    }

    @GetMapping
    public List<TreasurerVoteResponse> list(Authentication authentication, @PathVariable UUID groupId) {
        return service.list(memberId(authentication), groupId);
    }

    @PostMapping("/{voteId}/ballot")
    public TreasurerVoteResponse ballot(Authentication authentication, @PathVariable UUID groupId,
                                        @PathVariable UUID voteId, @Valid @RequestBody BallotRequest req) {
        return service.ballot(memberId(authentication), groupId, voteId, req.approve());
    }

    @PostMapping("/{voteId}/cancel")
    public TreasurerVoteResponse cancel(Authentication authentication, @PathVariable UUID groupId,
                                        @PathVariable UUID voteId) {
        return service.cancel(memberId(authentication), groupId, voteId);
    }

    private UUID memberId(Authentication authentication) {
        return (UUID) authentication.getPrincipal();
    }
}
