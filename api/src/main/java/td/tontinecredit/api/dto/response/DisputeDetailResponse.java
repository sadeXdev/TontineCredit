package td.tontinecredit.api.dto.response;

import java.time.LocalDateTime;
import java.util.List;

public record DisputeDetailResponse(DisputeSummaryResponse summary, String recipientComment,
                                    List<WitnessDispute> witnessDisputes,
                                    List<StatementResponse> statements,
                                    String resolutionNote, LocalDateTime resolvedAt) {

    public record WitnessDispute(String memberName, String comment) {}

    public record StatementResponse(String memberName, String statement, LocalDateTime submittedAt) {}
}