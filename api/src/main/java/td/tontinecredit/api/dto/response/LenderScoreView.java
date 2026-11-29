package td.tontinecredit.api.dto.response;

public record LenderScoreView(
        boolean visible,
        Integer score,          // null while hidden
        String band,            // null while hidden
        String risk,            // "low", "medium" or "high"; null while hidden
        String confidence,
        int qualifyingCycles,
        int requiredCycles,
        String message) {}