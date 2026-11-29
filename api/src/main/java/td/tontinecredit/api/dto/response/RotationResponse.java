package td.tontinecredit.api.dto.response;

import java.util.List;

public record RotationResponse(String groupStatus, boolean complete,
                               List<RotationEntryResponse> order) {}