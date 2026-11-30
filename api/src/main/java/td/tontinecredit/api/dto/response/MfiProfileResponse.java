package td.tontinecredit.api.dto.response;

import java.util.UUID;

public record MfiProfileResponse(UUID id, String institutionName, String licenseNumber,
                                 String contactName, String email, String status) {}