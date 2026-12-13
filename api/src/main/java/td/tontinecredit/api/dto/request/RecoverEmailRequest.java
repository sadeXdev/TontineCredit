package td.tontinecredit.api.dto.request;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record RecoverEmailRequest(@NotBlank @Email @Size(max = 255) String email) {}
