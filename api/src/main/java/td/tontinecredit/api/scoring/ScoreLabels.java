package td.tontinecredit.api.scoring;

/** French wording for the codes the engine returns. */
public final class ScoreLabels {

    private ScoreLabels() {}

    public static String band(String band) {
        if (band == null) return "—";
        return switch (band.toLowerCase()) {
            case "poor" -> "Faible";
            case "fair" -> "Moyen";
            case "good" -> "Bon";
            case "excellent" -> "Excellent";
            default -> band;
        };
    }

    public static String risk(String risk) {
        if (risk == null) return "—";
        return switch (risk.toLowerCase()) {
            case "low" -> "Faible";
            case "medium" -> "Modéré";
            case "high" -> "Élevé";
            default -> risk;
        };
    }

    public static String confidence(String confidence) {
        if (confidence == null) return "—";
        return switch (confidence.toLowerCase()) {
            case "low" -> "Faible";
            case "medium" -> "Moyenne";
            case "high" -> "Élevée";
            default -> "—";
        };
    }
}