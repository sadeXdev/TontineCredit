package td.tontinecredit.api.dto.response;

import java.time.LocalDateTime;

/** What a lender sees after scanning the QR: the live score next to the printed one. */
public record PublicReportResponse(
        String holderName,
        Integer liveScore,            // null if the live score is no longer available
        String liveBand,              // code: poor, fair, good, excellent
        String liveBandLabel,         // French wording
        String liveConfidenceLabel,
        int qualifyingCycles,
        LocalDateTime checkedAt,
        int printedScore,
        String printedBand,
        LocalDateTime issuedAt,
        LocalDateTime expiresAt) {}