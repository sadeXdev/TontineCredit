package td.tontinecredit.api.dto.response;

import java.util.UUID;

/** status "ready": the score view is in "score". status "code_sent": use lookupId with the code. */
public record LookupResponse(String status, UUID lookupId, Integer expiresInSeconds,
                             LenderScoreView score) {}