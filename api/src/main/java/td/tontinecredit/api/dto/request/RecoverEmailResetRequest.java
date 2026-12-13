package td.tontinecredit.api.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** twoFactorCode is only needed for admins who have 2FA (the 6 digits, or a recovery code). */
public record RecoverEmailResetRequest(
        @NotBlank @Size(max = 64) String token,
        @NotBlank @Size(max = 72) String newPassword,
        @NotBlank @Size(max = 72) String confirmPassword,
        @Size(max = 20) String twoFactorCode) {}
