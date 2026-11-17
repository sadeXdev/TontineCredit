package td.tontinecredit.api.dto.request;

import java.util.UUID;

public record AssignRolesRequest(UUID treasurerId, UUID secretaryId) {}