package td.tontinecredit.api.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ApproveGroupRequest(
        @NotBlank @Size(min = 5, max = 500, message = "La note doit contenir 5 à 500 caractères")
        String note) {}