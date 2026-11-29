package td.tontinecredit.api.controller;

import jakarta.validation.Valid;
import java.util.List;
import java.util.Map;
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
import td.tontinecredit.api.dto.request.CreateGroupRequest;
import td.tontinecredit.api.dto.request.InviteMemberRequest;
import td.tontinecredit.api.dto.response.GroupResponse;
import td.tontinecredit.api.dto.response.InvitationResponse;
import td.tontinecredit.api.service.GroupService;
import org.springframework.web.bind.annotation.PutMapping;
import td.tontinecredit.api.dto.request.AssignRolesRequest;
import td.tontinecredit.api.dto.response.GroupMemberResponse;
import td.tontinecredit.api.dto.request.SetRotationRequest;
import td.tontinecredit.api.dto.response.RotationResponse;
import td.tontinecredit.api.dto.request.ActivateGroupRequest;
import td.tontinecredit.api.dto.response.CycleResponse;

@RestController
@RequestMapping("/api/v1/groups")
@RequiredArgsConstructor
public class GroupController {

    private final GroupService groupService;

    @PostMapping
    public ResponseEntity<GroupResponse> create(Authentication authentication,
                                                @Valid @RequestBody CreateGroupRequest req) {
        UUID creatorId = (UUID) authentication.getPrincipal();
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(groupService.createGroup(creatorId, req));
    }

    // The manager invites someone
    @PostMapping("/{groupId}/invitations")
    public ResponseEntity<Map<String, String>> invite(Authentication authentication,
                                                      @PathVariable UUID groupId,
                                                      @Valid @RequestBody InviteMemberRequest req) {
        UUID callerId = (UUID) authentication.getPrincipal();
        groupService.invite(callerId, groupId, req.phoneNumber());
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(Map.of("message",
                "Invitation envoyée si le numéro est inscrit sur TontineCredit."));
    }

    // My pending invitations
    @GetMapping("/invitations")
    public List<InvitationResponse> myInvitations(Authentication authentication) {
        return groupService.listInvitations((UUID) authentication.getPrincipal());
    }

    @PostMapping("/{groupId}/invitations/accept")
    public Map<String, String> accept(Authentication authentication, @PathVariable UUID groupId) {
        groupService.respondToInvitation((UUID) authentication.getPrincipal(), groupId, true);
        return Map.of("message", "Invitation acceptée.");
    }

    @PostMapping("/{groupId}/invitations/decline")
    public Map<String, String> decline(Authentication authentication, @PathVariable UUID groupId) {
        groupService.respondToInvitation((UUID) authentication.getPrincipal(), groupId, false);
        return Map.of("message", "Invitation refusée.");
    }

        @GetMapping("/{groupId}/members")
    public List<GroupMemberResponse> members(Authentication authentication,
                                             @PathVariable UUID groupId) {
        return groupService.listMembers((UUID) authentication.getPrincipal(), groupId);
    }

    @PutMapping("/{groupId}/roles")
    public GroupResponse assignRoles(Authentication authentication,
                                     @PathVariable UUID groupId,
                                     @RequestBody AssignRolesRequest req) {
        return groupService.assignRoles((UUID) authentication.getPrincipal(), groupId, req);
    }

    @PostMapping("/{groupId}/activate")
    public GroupResponse activate(Authentication authentication,
                                  @PathVariable UUID groupId,
                                  @Valid @RequestBody ActivateGroupRequest req) {
        return groupService.activate((UUID) authentication.getPrincipal(), groupId, req);
    }

    @GetMapping("/{groupId}/cycles")
    public List<CycleResponse> cycles(Authentication authentication, @PathVariable UUID groupId) {
        return groupService.listCycles((UUID) authentication.getPrincipal(), groupId);
    }

    @GetMapping("/{groupId}/rotation")
    public RotationResponse rotation(Authentication authentication, @PathVariable UUID groupId) {
        return groupService.getRotation((UUID) authentication.getPrincipal(), groupId);
    }

    @PutMapping("/{groupId}/rotation")
    public RotationResponse setRotation(Authentication authentication,
                                        @PathVariable UUID groupId,
                                        @RequestBody SetRotationRequest req) {
        return groupService.setRotation((UUID) authentication.getPrincipal(), groupId, req);
    }
}