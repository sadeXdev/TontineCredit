package td.tontinecredit.api.dto.response;

import java.time.LocalDateTime;
import java.util.UUID;

public record SwapResponse(UUID id, int cycleNumberA, String memberAName,
                           int cycleNumberB, String memberBName,
                           String requestedByName, String reason,
                           String memberAResponse, String memberBResponse,
                           String status, LocalDateTime createdAt, LocalDateTime resolvedAt) {}