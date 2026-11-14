package td.tontinecredit.api.dto.response;

import java.time.Instant;

public record ErrorResponse(int status, String error, String message,
                            Instant timestamp, String path) {}