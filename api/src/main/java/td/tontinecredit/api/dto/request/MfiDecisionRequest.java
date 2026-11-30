package td.tontinecredit.api.dto.request;

import jakarta.validation.constraints.Size;

/** The note is optional when approving and required when rejecting. */
public record MfiDecisionRequest(@Size(max = 1000) String note) {}