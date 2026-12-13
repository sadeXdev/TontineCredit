package td.tontinecredit.api.controller;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import td.tontinecredit.api.dto.response.PendingPhoneInvitationResponse;
import td.tontinecredit.api.service.PhoneInvitationService;

@RestController
@RequestMapping("/api/v1/groups/{groupId}/invitations/pending")
@RequiredArgsConstructor
@PreAuthorize("hasRole('MEMBER')")
public class PhoneInvitationController {

    private final PhoneInvitationService phoneInvitationService;

    @GetMapping
    public List<PendingPhoneInvitationResponse> list(Authentication authentication,
                                                     @PathVariable UUID groupId) {
        return phoneInvitationService.listWaiting((UUID) authentication.getPrincipal(), groupId);
    }

    @DeleteMapping("/{invitationId}")
    public Map<String, String> cancel(Authentication authentication, @PathVariable UUID groupId,
                                      @PathVariable UUID invitationId) {
        phoneInvitationService.cancel((UUID) authentication.getPrincipal(), groupId, invitationId);
        return Map.of("message", "Invitation annulée.");
    }
}