package td.tontinecredit.api.dto.response;

import java.time.LocalDateTime;
import java.util.UUID;

public record FlagResponse(UUID id, String kind, String subjectType, UUID subjectId,
                           String subjectLabel, String reason, String status,
                           LocalDateTime createdAt, LocalDateTime reviewedAt, String reviewNote) {}