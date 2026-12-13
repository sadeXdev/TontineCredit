package td.tontinecredit.api.controller;

import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import td.tontinecredit.api.service.TwoFactorService;

@RestController
@RequestMapping("/api/v1/admin/admins")
@RequiredArgsConstructor
public class AdminSecurityController {

    private final TwoFactorService twoFactorService;

    @PostMapping("/{adminId}/reset-2fa")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public Map<String, String> reset(Authentication authentication, @PathVariable UUID adminId) {
        twoFactorService.resetFor((UUID) authentication.getPrincipal(), adminId);
        return Map.of("message", "Double authentification réinitialisée. "
                + "L'administrateur la configurera à sa prochaine connexion.");
    }
}