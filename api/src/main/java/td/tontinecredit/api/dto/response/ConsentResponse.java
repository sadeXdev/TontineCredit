package td.tontinecredit.api.dto.response;

import java.time.LocalDateTime;

public record ConsentResponse(boolean enabled, LocalDateTime changedAt) {}