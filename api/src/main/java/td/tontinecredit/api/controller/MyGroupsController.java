package td.tontinecredit.api.controller;

import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import td.tontinecredit.api.dto.response.MyGroupResponse;
import td.tontinecredit.api.service.MyGroupsService;

@RestController
@RequestMapping("/api/v1/groups")
@RequiredArgsConstructor
public class MyGroupsController {

    private final MyGroupsService myGroupsService;

    @GetMapping
    public List<MyGroupResponse> mine(Authentication authentication) {
        return myGroupsService.list((UUID) authentication.getPrincipal());
    }
}