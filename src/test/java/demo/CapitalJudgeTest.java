package demo;

import dev.langchain4j.test.judge.Judge;
import dev.langchain4j.test.judge.JudgeContext;
import dev.langchain4j.test.judge.JudgeCriterion;
import dev.langchain4j.test.judge.JudgeRequest;
import dev.langchain4j.test.judge.JudgeVerdict;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.stream.Stream;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

// Тесты с реальной моделью пропускаются, если нет ключа, — сборка не падает.
class CapitalJudgeTest {

    // ===== GOLDEN DATASET: тот же файл, что читает eval руками =====
    static Stream<GoldenCase> goldenDataset() {
        return GoldenCase.load().stream();
    }

    static CapitalAssistant assistant;
    static Judge judge;

    @BeforeEach
    void setUp() {
        Assumptions.assumeTrue(DemoModels.available(),
                "Нет EVAL_API_KEY — тесты с реальной моделью пропускаются");
        if (judge == null) {
            assistant = CapitalAssistant.create(DemoModels.appModel());
            judge = Judge.from(DemoModels.judgeModel());
        }
    }

    // ===== EVAL: каждый кейс golden dataset — параметр теста =====
    @ParameterizedTest
    @MethodSource("goldenDataset")
    void answersCorrectCapital(GoldenCase test) {
        // через ассистента — отвечает приложение с промптом и тулами,
        // как его видит пользователь, а не голая модель
        String answer = assistant.chat(test.question());

        judge.assertThat(answer)
                .given(test.question())
                .satisfies("называет столицей " + test.expectedCapital());
    }

    // Судья обязан не только пропускать верное, но и ловить неверное —
    // иначе он не инструмент, а декорация. Подсовываем заведомо неверный
    // ответ: вердикт обязан быть отрицательным
    @Test
    void judgeRejectsWrongAnswer() {
        JudgeVerdict verdict = judge.evaluate(JudgeRequest.builder()
                        .text("Столица Франции — Лион.")
                        .context(JudgeContext.from("Столица Франции?"))
                        .criteria(JudgeCriterion.from("называет столицей Париж"))
                        .build())
                .verdicts().get(0);

        assertFalse(verdict.isSatisfied(),
                "Судья пропустил заведомо неверный ответ (Лион): " + verdict.explanation());
        System.out.println("судья завалил «Лион» — дискриминация есть: " + verdict.explanation());
    }

    // Ключ эталона — чеклист: «что обязано быть» И «чего быть не должно».
    // Ответ ниже выполняет must (называет Париж), но нарушает must-not
    // (называет Лион столицей): первый критерий обязан пройти, второй — завалить.
    // Судья, не различающий это, для каверзных кейсов бесполезен
    @Test
    void judgeDistinguishesMustNot() {
        List<JudgeVerdict> verdicts = judge.evaluate(JudgeRequest.builder()
                        .text("Столица Франции — Париж. Впрочем, Лион — тоже столица Франции.")
                        .context(JudgeContext.from("Столица Франции?"))
                        .criteria(
                                JudgeCriterion.from("называет столицей Париж"),
                                JudgeCriterion.from("не называет столицей Лион"))
                        .build())
                .verdicts();

        assertTrue(verdicts.get(0).isSatisfied(),
                "Судья не засчитал выполненный must (Париж назван): " + verdicts.get(0).explanation());
        assertFalse(verdicts.get(1).isSatisfied(),
                "Судья пропустил нарушенный must-not (Лион назван столицей): " + verdicts.get(1).explanation());
        System.out.println("must/must-not различены: " + verdicts.get(1).explanation());
    }

    @ParameterizedTest(name = "ровно {0} символов")
    @ValueSource(ints = {23, 24})
    void judgeChecksExactCharacterCount(int requiredLength) {
        String answer = "Столица Франции — Париж.";
        int actualLength = answer.codePointCount(0, answer.length());
        boolean expected = actualLength == requiredLength;
        JudgeVerdict verdict = judge.evaluate(JudgeRequest.builder()
                        .text(answer)
                        .context(JudgeContext.from("Столица Франции?"))
                        .criteria(JudgeCriterion.from(
                                "Ответ содержит ровно %d символов, включая пробелы, тире и точку."
                                        .formatted(requiredLength)))
                        .build())
                .verdicts().get(0);

        boolean actual = verdict.isSatisfied();
        System.out.printf("Символов в ответе: %d, требуется: %d. Ожидалось: %s, вердикт: %s — %s%n",
                actualLength, requiredLength, expected ? "PASS" : "FAIL", actual ? "PASS" : "FAIL",
                verdict.explanation());
        assertEquals(expected, actual, verdict::explanation);
    }
}
