package td.tontinecredit.api.dto.response;

import java.time.LocalDateTime;
import java.util.UUID;

public record PendingMfiResponse(UUID id, String institutionName, String licenseNumber,
                                 String contactName, String email, String phoneNumber,
                                 LocalDateTime createdAt) {}