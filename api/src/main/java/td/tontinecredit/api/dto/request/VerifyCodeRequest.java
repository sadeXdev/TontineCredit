package td.tontinecredit.api.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

public record VerifyCodeRequest(
        @NotBlank @Pattern(regexp = "^[0-9]{6}$", message = "Le code a 6 chiffres") String code) {}