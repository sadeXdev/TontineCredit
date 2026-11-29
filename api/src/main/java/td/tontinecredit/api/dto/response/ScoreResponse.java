package td.tontinecredit.api.dto.response;

import java.time.LocalDateTime;
import java.util.List;
import td.tontinecredit.api.scoring.ScoreResult;
import td.tontinecredit.api.scoring.ScoreTips;

public record ScoreResponse(
        Integer score,                       // null until the first completed cycle
        String band,                         // "Provisoire" while provisional
        boolean provisional,
        String confidence,                   // none, low, medium, high
        int qualifyingCycles,
        int lenderMinCycles,
        List<ScoreResult.Factor> factors,    // the "why" panel
        List<ScoreTips.Tip> tips,
        LocalDateTime calculatedAt) {}