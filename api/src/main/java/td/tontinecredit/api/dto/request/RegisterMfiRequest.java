package td.tontinecredit.api.dto.request;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record RegisterMfiRequest(
        @NotBlank @Size(max = 150) String institutionName,
        @NotBlank @Size(max = 80) String licenseNumber,
        @NotBlank @Size(max = 150) String contactName,
        @NotBlank @Email @Size(max = 255) String email,
        @NotBlank @Pattern(regexp = "^\\+?[0-9]{8,15}$", message = "Numéro de téléphone invalide")
        String phoneNumber,
        @NotBlank @Size(min = 10, max = 72, message = "Le mot de passe doit avoir entre 10 et 72 caractères")
        String password) {}