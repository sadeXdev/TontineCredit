package td.tontinecredit.api.dto.request;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record CreateAdminRequest(
        @NotBlank @Size(max = 150) String fullName,
        @NotBlank @Email @Size(max = 255) String email,
        @Pattern(regexp = "^$|^\\+?[0-9]{8,15}$", message = "Numéro de téléphone invalide")
        String phoneNumber,
        @Size(max = 500) String scope) {}