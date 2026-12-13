package td.tontinecredit.api.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

public record RecoverVerifyRequest(
        @NotBlank @Pattern(regexp = "^\\+235[0-9]{8}$", message = "Format attendu : +235XXXXXXXX")
        String phoneNumber,
        @NotBlank @Pattern(regexp = "^[0-9]{6}$", message = "Code à 6 chiffres")
        String otp) {}
