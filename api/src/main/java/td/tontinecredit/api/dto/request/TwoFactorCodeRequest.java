package td.tontinecredit.api.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** "code" is the 6 digits from the app, or a recovery code. */
public record TwoFactorCodeRequest(
        @NotBlank @Size(max = 64) String challengeId,
        @NotBlank @Size(max = 20) String code) {}