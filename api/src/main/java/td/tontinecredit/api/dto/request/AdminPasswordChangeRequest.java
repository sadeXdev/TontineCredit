package td.tontinecredit.api.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record AdminPasswordChangeRequest(
        @NotBlank @Size(max = 64) String challengeId,
        @NotBlank @Size(max = 72) String newPassword) {}