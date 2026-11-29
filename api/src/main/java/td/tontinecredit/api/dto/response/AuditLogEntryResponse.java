package td.tontinecredit.api.dto.response;

import java.time.LocalDateTime;
import java.util.UUID;

public record AuditLogEntryResponse(UUID id, UUID adminId, String action,
                                    String targetType, UUID targetId, String detail,
                                    String ipAddress, LocalDateTime performedAt) {}