package td.tontinecredit.api.dto.response;

import java.util.UUID;

public record AdminProfileResponse(UUID id, String fullName, String email, String role) {}