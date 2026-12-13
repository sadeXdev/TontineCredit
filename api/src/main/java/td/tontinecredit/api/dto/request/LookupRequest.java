package td.tontinecredit.api.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record LookupRequest(
        @NotBlank @Pattern(regexp = "^\\+?[0-9]{8,15}$", message = "Numéro de téléphone invalide")
        String phoneNumber,
        @NotBlank @Pattern(regexp = "^(personal_loan|business_loan|agricultural_loan|other)$",
                message = "Motif invalide")
        String purpose,
        @NotBlank @Size(max = 60) String loanReference) {}