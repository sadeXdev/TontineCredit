package td.tontinecredit.api.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record LoginRequest(
        @NotBlank
        @Pattern(regexp = "^\\+235[0-9]{8}$", message = "Format attendu : +235XXXXXXXX")
        String phoneNumber,

        @NotBlank @Size(max = 72)
        String password) {}