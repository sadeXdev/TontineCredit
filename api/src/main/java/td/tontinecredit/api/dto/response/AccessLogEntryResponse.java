package td.tontinecredit.api.dto.response;

import java.time.LocalDateTime;

public record AccessLogEntryResponse(String institutionName, String purpose, String loanReference,
                                     String accessPath, boolean scoreVisible, LocalDateTime viewedAt) {}