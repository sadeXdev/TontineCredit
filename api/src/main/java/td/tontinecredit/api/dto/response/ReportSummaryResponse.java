package td.tontinecredit.api.dto.response;

import java.time.LocalDateTime;
import java.util.UUID;

public record ReportSummaryResponse(UUID id, LocalDateTime issuedAt, LocalDateTime expiresAt,
                                    boolean revoked, boolean expired, int printedScore,
                                    int viewCount, LocalDateTime lastViewedAt) {}