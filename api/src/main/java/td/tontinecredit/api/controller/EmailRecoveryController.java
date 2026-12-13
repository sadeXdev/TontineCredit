package td.tontinecredit.api.controller;

import jakarta.validation.Valid;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import td.tontinecredit.api.dto.request.RecoverEmailRequest;
import td.tontinecredit.api.dto.request.RecoverEmailResetRequest;
import td.tontinecredit.api.service.EmailRecoveryService;

@RestController
@RequestMapping("/api/v1/auth/recover")
@RequiredArgsConstructor
public class EmailRecoveryController {

    private static final String SENT = "Si cet email est enregistré, vous recevrez un lien dans quelques instants.";
    private static final String DONE = "Mot de passe modifié. Vous pouvez vous connecter.";

    private final EmailRecoveryService service;

    @PostMapping("/mfi/request-reset")
    public Map<String, String> mfiRequest(@Valid @RequestBody RecoverEmailRequest req) {
        service.requestReset("mfi", req.email());
        return Map.of("message", SENT);
    }

    @PostMapping("/mfi/reset-password")
    public Map<String, String> mfiReset(@Valid @RequestBody RecoverEmailResetRequest req) {
        service.resetPassword("mfi", req.token(), req.newPassword(), req.confirmPassword(), null);
        return Map.of("message", DONE);
    }

    @PostMapping("/admin/request-reset")
    public Map<String, String> adminRequest(@Valid @RequestBody RecoverEmailRequest req) {
        service.requestReset("admin", req.email());
        return Map.of("message", SENT);
    }

    @PostMapping("/admin/reset-password")
    public Map<String, String> adminReset(@Valid @RequestBody RecoverEmailResetRequest req) {
        service.resetPassword("admin", req.token(), req.newPassword(), req.confirmPassword(), req.twoFactorCode());
        return Map.of("message", DONE);
    }
}
