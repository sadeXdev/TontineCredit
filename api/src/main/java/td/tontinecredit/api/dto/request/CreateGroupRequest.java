package td.tontinecredit.api.dto.request;

import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;

public record CreateGroupRequest(
        @NotBlank @Size(min = 2, max = 100)
        String name,

        @NotNull @Positive @Digits(integer = 10, fraction = 2)
        BigDecimal contributionAmount,

        @NotBlank
        @Pattern(regexp = "^(weekly|biweekly|monthly)$",
                 message = "Valeurs permises : weekly, biweekly, monthly")
        String frequency,

        @Min(3) @Max(50)
        int maxMembers,

        // Optional. If present, it must look like a WhatsApp group link
        @Pattern(regexp = "^https://chat\\.whatsapp\\.com/[A-Za-z0-9]+$",
                 message = "Lien de groupe WhatsApp invalide")
        String whatsappLink) {}