package td.tontinecredit.api.dto.response;

import java.time.LocalDateTime;
import java.util.UUID;

/** myBallot is null if the viewer has not voted. */
public record TreasurerVoteResponse(UUID id, String status, UUID newTreasurerId, String newTreasurerName,
                                    UUID oldTreasurerId, String reason, int approvals, int rejections,
                                    int voters, int needed, LocalDateTime createdAt, LocalDateTime closesAt,
                                    LocalDateTime resolvedAt, Boolean myBallot, boolean canVote) {}
