package td.tontinecredit.api.scoring;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class ScoreTipsTest {

    @Test
    void everyLanguageHasExactlyTheSameKeys() {
        Map<String, Set<String>> keys = ScoreTips.keysByLanguage();
        assertEquals(Set.of("fr", "en", "ar"), keys.keySet());
        keys.forEach((lang, k) -> assertEquals(keys.get("fr"), k, "keys of " + lang));
    }

    @Test
    void everyLanguageGivesTheNoHistoryTip() {
        for (String lang : List.of("fr", "en", "ar")) {
            List<ScoreTips.Tip> tips = ScoreTips.forResult(ScoreResult.noHistory(), lang);
            assertEquals(1, tips.size());
            assertFalse(tips.get(0).text().isBlank(), lang);
        }
    }

    @Test
    void languageIsChosenFromTheParameterThenTheHeader() {
        assertEquals("en", ScoreTips.normalize("EN-us"));
        assertEquals("fr", ScoreTips.normalize("de"));
        assertEquals("fr", ScoreTips.normalize(null));
        assertEquals("ar", ScoreTips.resolve(null, "ar-TD,fr;q=0.8"));
        assertEquals("en", ScoreTips.resolve("en", "ar"));
        assertEquals("fr", ScoreTips.resolve("", ""));
    }

    @Test
    void provisionalLabelFollowsTheLanguage() {
        assertEquals("Provisoire", ScoreTips.provisionalLabel("fr"));
        assertEquals("Provisional", ScoreTips.provisionalLabel("en"));
        assertTrue(ScoreTips.provisionalLabel("ar").length() > 0);
    }
}