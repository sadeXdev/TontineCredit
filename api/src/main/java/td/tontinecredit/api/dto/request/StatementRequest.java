package td.tontinecredit.api.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record StatementRequest(
        @NotBlank @Size(min = 10, max = 2000, message = "La déclaration doit contenir 10 à 2000 caractères")
        String statement) {}