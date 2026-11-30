package td.tontinecredit.api.controller;

import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import td.tontinecredit.api.dto.response.MfiProfileResponse;
import td.tontinecredit.api.service.MfiService;

@RestController
@RequestMapping("/api/v1/mfi")
@RequiredArgsConstructor
public class MfiController {

    private final MfiService mfiService;

    @GetMapping("/me")
    @PreAuthorize("hasRole('LENDER')")
    public MfiProfileResponse me(Authentication authentication) {
        return mfiService.profile((UUID) authentication.getPrincipal());
    }
}