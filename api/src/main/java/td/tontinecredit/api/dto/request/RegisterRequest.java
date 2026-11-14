package td.tontinecredit.api.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Past;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;

public record RegisterRequest(
        @NotBlank @Size(min = 2, max = 150)
        String fullName,

        @NotBlank @Size(min = 6, max = 30)
        @Pattern(regexp = "^[A-Za-z0-9\\- ]+$", message = "Caractères invalides")
        String nationalId,

        @NotBlank
        @Pattern(regexp = "^\\+235[0-9]{8}$", message = "Format attendu : +235XXXXXXXX")
        String phoneNumber,

        @NotBlank
        @Pattern(regexp = "^[0-9]{6}$", message = "Code à 6 chiffres")
        String otp,

        @NotBlank
        @Pattern(regexp = "^(?=.*[0-9])(?=.*[^A-Za-z0-9]).{8,72}$",
                 message = "8 à 72 caractères, au moins un chiffre et un caractère spécial")
        String password,

        @NotNull @Past
        LocalDate dateOfBirth,

        @Size(max = 100)
        String region,

        @Size(max = 128)
        String deviceFingerprint) {}