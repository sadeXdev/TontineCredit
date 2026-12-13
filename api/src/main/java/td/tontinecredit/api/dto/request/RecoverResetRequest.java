package td.tontinecredit.api.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record RecoverResetRequest(
        @NotBlank @Size(max = 64) String resetToken,
        @NotBlank
        @Pattern(regexp = "^(?=.*[0-9])(?=.*[^A-Za-z0-9]).{8,72}$",
                 message = "8 à 72 caractères, au moins un chiffre et un caractère spécial")
        String newPassword,
        @NotBlank @Size(max = 72) String confirmPassword) {}
