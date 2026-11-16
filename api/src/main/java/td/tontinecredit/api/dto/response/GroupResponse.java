package td.tontinecredit.api.dto.response;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;

public record GroupResponse(UUID id, String name, BigDecimal contributionAmount,
                            String frequency, int maxMembers, String status,
                            UUID managerId, UUID treasurerId, UUID secretaryId,
                            String whatsappLink, LocalDateTime createdAt) {}