package td.tontinecredit.api.controller;

import jakarta.validation.Valid;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import td.tontinecredit.api.dto.request.PostAnnouncementRequest;
import td.tontinecredit.api.dto.response.AnnouncementResponse;
import td.tontinecredit.api.dto.response.PagedResponse;
import td.tontinecredit.api.service.AnnouncementService;

@RestController
@RequestMapping("/api/v1/groups/{groupId}/announcements")
@RequiredArgsConstructor
public class AnnouncementController {

    private final AnnouncementService announcementService;

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public AnnouncementResponse post(Authentication authentication, @PathVariable UUID groupId,
                                     @Valid @RequestBody PostAnnouncementRequest req) {
        return announcementService.post((UUID) authentication.getPrincipal(), groupId, req);
    }

    @GetMapping
    public PagedResponse<AnnouncementResponse> list(Authentication authentication,
                                                    @PathVariable UUID groupId,
                                                    @RequestParam(defaultValue = "0") int page,
                                                    @RequestParam(defaultValue = "20") int pageSize) {
        return announcementService.list((UUID) authentication.getPrincipal(), groupId, page, pageSize);
    }

    @PostMapping("/{announcementId}/retract")
    public AnnouncementResponse retract(Authentication authentication, @PathVariable UUID groupId,
                                        @PathVariable UUID announcementId) {
        return announcementService.retract((UUID) authentication.getPrincipal(), groupId, announcementId);
    }
}