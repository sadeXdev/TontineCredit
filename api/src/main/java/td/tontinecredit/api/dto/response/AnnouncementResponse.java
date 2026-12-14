package td.tontinecredit.api.dto.response;

import java.time.LocalDateTime;
import java.util.UUID;

/** For a retracted post, title stays visible and body is null. */
public record AnnouncementResponse(UUID id, String title, String body, String authorName,
                                   String authorRole, LocalDateTime createdAt, boolean retracted,
                                   LocalDateTime retractedAt) {}