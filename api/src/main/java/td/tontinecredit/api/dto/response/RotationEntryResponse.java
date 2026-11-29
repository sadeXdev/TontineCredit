package td.tontinecredit.api.dto.response;

import java.util.UUID;

public record RotationEntryResponse(int position, UUID memberId, String fullName, String role) {}