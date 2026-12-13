package td.tontinecredit.api.dto.response;

import java.time.LocalDateTime;
import java.util.UUID;

public record AdminSummaryResponse(UUID id, String fullName, String email, String role,
                                   String scope, boolean active, boolean mustChangePassword,
                                   LocalDateTime createdAt, LocalDateTime lastLoginAt) {}