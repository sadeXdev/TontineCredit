package td.tontinecredit.api.dto.response;

import java.time.LocalDateTime;
import java.util.UUID;

/** status is "none" when the group never had a request. */
public record VouchStatusResponse(String status, UUID requestId, UUID voucherId, String voucherName,
                                  String groupVouching, LocalDateTime createdAt,
                                  LocalDateTime decidedAt) {}
