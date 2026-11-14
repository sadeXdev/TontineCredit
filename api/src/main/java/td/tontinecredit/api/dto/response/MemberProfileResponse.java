package td.tontinecredit.api.dto.response;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;

public record MemberProfileResponse(UUID id, String fullName, String region,
                                    BigDecimal creditScore, LocalDateTime createdAt) {}