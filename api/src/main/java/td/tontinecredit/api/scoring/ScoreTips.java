package td.tontinecredit.api.scoring;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/**
 * Improvement tips, kept in ONE place. To add a language, add one more entry in TEXTS
 * (same keys). Nothing else in the application needs to change.
 */
public final class ScoreTips {

    private ScoreTips() {}

    public static final String DEFAULT_LANG = "fr";

    private static final Map<String, Map<String, String>> TEXTS = Map.of(
        "fr", Map.of(
            "post_pot_behavior",
                "Continuez à cotiser après avoir reçu la cagnotte : c'est le signal que les prêteurs regardent le plus.",
            "payment_consistency",
                "Payez à la date prévue. Un paiement en retard compte moins, et un paiement partiel compte au prorata.",
            "participation_duration",
                "Restez dans vos groupes : la durée de participation fait monter votre score avec le temps.",
            "group_quality",
                "Votre score profite des groupes où tous les membres paient bien. Choisissez des groupes réguliers.",
            "multi_group",
                "Participer de façon fiable à plusieurs groupes renforce la confiance.",
            "role_history",
                "Tenir proprement le rôle de trésorier ou de gestionnaire (aucun litige) ajoute des points.",
            "provisional",
                "Votre score est provisoire. Il devient visible pour les prêteurs après 3 cycles complets dans des groupes de plus de 3 mois.",
            "no_history",
                "Aucun cycle terminé pour le moment. Votre score apparaîtra après votre premier cycle complet."
        )
    );

    public record Tip(String key, String text) {}

    public static List<Tip> forResult(ScoreResult r, String lang) {
        Map<String, String> t = TEXTS.getOrDefault(lang == null ? DEFAULT_LANG : lang, TEXTS.get(DEFAULT_LANG));
        List<Tip> tips = new ArrayList<>();
        if (r.score() == null) {
            tips.add(new Tip("no_history", t.get("no_history")));
            return tips;
        }
        if (!r.lenderVisible()) {
            tips.add(new Tip("provisional", t.get("provisional")));
        }
        // The three factors with the most room to grow: (1 - value) * weight, largest first
        r.factors().stream()
                .filter(f -> f.value() < 0.8 && f.weight() > 0)
                .sorted(Comparator.comparingDouble((ScoreResult.Factor f) -> (1 - f.value()) * f.weight()).reversed())
                .limit(3)
                .forEach(f -> tips.add(new Tip(f.key(), t.get(f.key()))));
        return tips;
    }
}