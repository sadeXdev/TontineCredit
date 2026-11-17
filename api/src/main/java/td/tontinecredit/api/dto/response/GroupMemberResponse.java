package td.tontinecredit.api.dto.response;

import java.util.UUID;

public record GroupMemberResponse(UUID memberId, String fullName, String status, String role) {}