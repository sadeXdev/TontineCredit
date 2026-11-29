package td.tontinecredit.api.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record ResolveDisputeRequest(
        @NotBlank
        @Pattern(regexp = "^(treasurer_error|treasurer_fraud|recipient_fraud|unresolved)$",
                 message = "Valeurs permises : treasurer_error, treasurer_fraud, recipient_fraud, unresolved")
        String resolutionType,

        @NotBlank @Size(min = 10, max = 1000, message = "La note doit contenir 10 à 1000 caractères")
        String note) {}