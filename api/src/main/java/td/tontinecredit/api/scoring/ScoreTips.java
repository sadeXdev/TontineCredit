package td.tontinecredit.api.scoring;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Improvement tips, kept in ONE place. To add a language, add one more entry in TEXTS
 * (same keys). Nothing else in the application needs to change.
 * Available: fr (default), en, ar.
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
        ),
        "en", Map.of(
            "post_pot_behavior",
                "Keep paying after you have received the pot: this is the signal lenders look at the most.",
            "payment_consistency",
                "Pay on the due date. A late payment counts for less, and a partial payment counts in proportion.",
            "participation_duration",
                "Stay in your groups: the length of your participation raises your score over time.",
            "group_quality",
                "Your score benefits from groups where every member pays well. Choose reliable groups.",
            "multi_group",
                "Taking part reliably in several groups builds trust.",
            "role_history",
                "Holding the treasurer or manager role cleanly (no disputes) adds points.",
            "provisional",
                "Your score is provisional. It becomes visible to lenders after 3 complete cycles in groups older than 3 months.",
            "no_history",
                "No completed cycle yet. Your score will appear after your first complete cycle."
        ),
        "ar", Map.of(
            "post_pot_behavior",
                "واصل دفع مساهماتك بعد استلام المبلغ المجمّع: هذه هي الإشارة التي ينظر إليها المقرضون أكثر من غيرها.",
            "payment_consistency",
                "ادفع في الموعد المحدد. الدفع المتأخر يُحتسب بقيمة أقل، والدفع الجزئي يُحتسب بالنسبة.",
            "participation_duration",
                "ابقَ في مجموعاتك: مدة المشاركة ترفع درجتك مع مرور الوقت.",
            "group_quality",
                "تستفيد درجتك من المجموعات التي يدفع فيها جميع الأعضاء بانتظام. اختر مجموعات منتظمة.",
            "multi_group",
                "المشاركة الموثوقة في عدة مجموعات تعزز الثقة.",
            "role_history",
                "أداء دور أمين الصندوق أو مدير المجموعة بشكل سليم (دون نزاعات) يضيف نقاطًا.",
            "provisional",
                "درجتك مؤقتة. تصبح مرئية للمقرضين بعد 3 دورات كاملة في مجموعات عمرها أكثر من 3 أشهر.",
            "no_history",
                "لا توجد دورة مكتملة حتى الآن. ستظهر درجتك بعد أول دورة كاملة."
        )
    );

    public record Tip(String key, String text) {}

    /** "en", "EN", "en-US" give "en". Anything unknown gives the default language. */
    public static String normalize(String lang) {
        if (lang == null || lang.isBlank()) {
            return DEFAULT_LANG;
        }
        String l = lang.trim().toLowerCase();
        if (l.length() > 2) {
            l = l.substring(0, 2);
        }
        return TEXTS.containsKey(l) ? l : DEFAULT_LANG;
    }

    /** The ?lang= parameter wins; otherwise the first language of the Accept-Language header. */
    public static String resolve(String lang, String acceptLanguage) {
        if (lang != null && !lang.isBlank()) {
            return normalize(lang);
        }
        if (acceptLanguage != null && !acceptLanguage.isBlank()) {
            return normalize(acceptLanguage.split("[,;]")[0]);
        }
        return DEFAULT_LANG;
    }

    /** The word shown instead of the band while the score is provisional. */
    public static String provisionalLabel(String lang) {
        return switch (normalize(lang)) {
            case "en" -> "Provisional";
            case "ar" -> "مؤقت";
            default -> "Provisoire";
        };
    }

    /** Used by the tests: every language must have exactly the same keys. */
    public static Map<String, Set<String>> keysByLanguage() {
        Map<String, Set<String>> out = new java.util.HashMap<>();
        TEXTS.forEach((lang, texts) -> out.put(lang, texts.keySet()));
        return out;
    }

    public static List<Tip> forResult(ScoreResult r, String lang) {
        Map<String, String> t = TEXTS.get(normalize(lang));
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