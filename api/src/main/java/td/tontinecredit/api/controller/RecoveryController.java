package td.tontinecredit.api.controller;

import jakarta.validation.Valid;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import td.tontinecredit.api.dto.request.RecoverRequestOtpRequest;
import td.tontinecredit.api.dto.request.RecoverResetRequest;
import td.tontinecredit.api.dto.request.RecoverVerifyRequest;
import td.tontinecredit.api.service.RecoveryService;

@RestController
@RequestMapping("/api/v1/auth/recover")
@RequiredArgsConstructor
public class RecoveryController {

    private final RecoveryService recoveryService;

    @PostMapping("/request-otp")
    public Map<String, String> requestOtp(@Valid @RequestBody RecoverRequestOtpRequest req) {
        recoveryService.requestOtp(req.phoneNumber().trim());
        return Map.of("message", "Si ce numéro est enregistré, vous recevrez un code dans quelques instants.");
    }

    @PostMapping("/verify-otp")
    public Map<String, String> verifyOtp(@Valid @RequestBody RecoverVerifyRequest req) {
        return Map.of("resetToken", recoveryService.verifyOtp(req.phoneNumber().trim(), req.otp()));
    }

    @PostMapping("/reset-password")
    public Map<String, String> resetPassword(@Valid @RequestBody RecoverResetRequest req) {
        recoveryService.resetPassword(req.resetToken(), req.newPassword(), req.confirmPassword());
        return Map.of("message", "Mot de passe modifié. Vous pouvez vous connecter.");
    }
}
