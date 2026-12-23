package dev.bikemonitor.alert;

import dev.bikemonitor.eval.score.Score;
import dev.bikemonitor.eval.score.Score.Criterion;
import dev.bikemonitor.eval.score.Score.Part;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ScoreNoteTest {

    @Test
    void explainsTheScoreInWords() {
        Score s = new Score(74, 76, List.of(new Part(Criterion.PRICE, 25, 0.87, null), new Part(Criterion.BRAND, 10, 1, "Scott"),
                new Part(Criterion.DISTANCE, 5, 1, "Vilnius"), new Part(Criterion.YEAR, 7, 0.2, null)), false);
        assertEquals("""
                Оценка: хороший вариант (74 из 100)
                👍 дешевле похожих, известный бренд (Scott), рядом (Vilnius)
                👎 вероятно, старый
                ℹ️ Надёжность оценки высокая: в объявлении есть 76% нужных сведений""", ScoreNote.text(s));
        assertEquals("хороший вариант (74 из 100), надёжность высокая", ScoreNote.summary(s));
    }

    @ParameterizedTest
    @CsvSource({"75, 75, отличный, высокая", "74, 74, хороший, средняя", "65, 55, хороший, средняя", "64, 54, средний, низкая",
            "49, 40, слабый, низкая"})
    void verdictAndReliability(int points, int known, String verdict, String reliability) {
        String text = ScoreNote.text(new Score(points, known, List.of(), false));
        assertTrue(text.contains("Оценка: " + verdict + " вариант") && text.contains("Надёжность оценки " + reliability + ":"), text);
    }

    @Test
    void damageComesFirstAndTooLittleDataGivesNoNumber() {
        assertTrue(ScoreNote.text(new Score(60, 60, List.of(), true)).contains("\n👎 упомянуты повреждения\n"));
        assertEquals("Оценки нет: в объявлении слишком мало сведений", ScoreNote.text(new Score(90, 39, List.of(), false)));
    }
}
