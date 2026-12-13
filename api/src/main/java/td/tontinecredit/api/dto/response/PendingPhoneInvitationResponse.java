package td.tontinecredit.api.dto.response;

import java.time.LocalDateTime;
import java.util.UUID;

/** The manager sees only the last 3 digits of the number. */
public record PendingPhoneInvitationResponse(UUID id, String maskedPhone,
                                             LocalDateTime sentAt, LocalDateTime expiresAt) {}