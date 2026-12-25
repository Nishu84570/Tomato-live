package Tomato_live.rewards;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

class AiQuizGeneratorCoverageTest {

    private final AiQuizGenerator generator =
            new AiQuizGenerator();

    private final LocalDate day =
            LocalDate.of(2026, 12, 23);

    @ParameterizedTest
    @EnumSource(QuizDifficulty.class)
    void shouldGenerateTwentyFiveQuestions(
            QuizDifficulty difficulty
    ) {

        var quiz = generator.generate(day, difficulty);

        assertEquals("LOCAL_VERIFIED", quiz.source());

        assertEquals(25, quiz.questions().size());
    }

    @ParameterizedTest
    @EnumSource(QuizDifficulty.class)
    void shouldGenerateUniqueQuestions(
            QuizDifficulty difficulty
    ) {

        var quiz = generator.generate(day, difficulty);

        Set<String> questions = quiz.questions()
                .stream()
                .map(QuizQuestion::question)
                .collect(Collectors.toSet());

        assertEquals(25, questions.size());
    }

    @ParameterizedTest
    @EnumSource(QuizDifficulty.class)
    void shouldGenerateUniqueQuestionIds(
            QuizDifficulty difficulty
    ) {

        var quiz = generator.generate(day, difficulty);

        Set<UUID> ids = quiz.questions()
                .stream()
                .map(QuizQuestion::id)
                .collect(Collectors.toSet());

        assertEquals(25, ids.size());
    }

    @ParameterizedTest
    @EnumSource(QuizDifficulty.class)
    void shouldGenerateFourDistinctOptions(
            QuizDifficulty difficulty
    ) {

        var quiz = generator.generate(day, difficulty);

        for (QuizQuestion question : quiz.questions()) {

            assertEquals(4, question.options().size());

            assertEquals(
                    4,
                    new HashSet<>(question.options()).size()
            );

            assertTrue(question.correctIndex() >= 0);

            assertTrue(question.correctIndex() < 4);

            assertFalse(question.question().isBlank());

            for (String option : question.options()) {

                assertFalse(option.isBlank());
            }
        }
    }

    @ParameterizedTest
    @EnumSource(QuizDifficulty.class)
    void shouldGenerateSequentialPositions(
            QuizDifficulty difficulty
    ) {

        var quiz = generator.generate(day, difficulty);

        for (int i = 0; i < 25; i++) {

            assertEquals(
                    i + 1,
                    quiz.questions().get(i).position()
            );
        }
    }

    @ParameterizedTest
    @EnumSource(QuizDifficulty.class)
    void shouldGenerateArithmeticAndGeneralKnowledge(
            QuizDifficulty difficulty
    ) {

        var quiz = generator.generate(day, difficulty);

        long arithmeticCount = quiz.questions()
                .stream()
                .filter(q -> q.question().endsWith("= ?"))
                .count();

        assertEquals(20, arithmeticCount);

        assertEquals(
                5,
                quiz.questions().size() - arithmeticCount
        );
    }

    @ParameterizedTest
    @EnumSource(QuizDifficulty.class)
    void shouldExcludePreviousQuizQuestions(
            QuizDifficulty difficulty
    ) {

        var previous = generator.generate(
                day.minusDays(1),
                difficulty
        );

        Set<String> previousQuestions =
                previous.questions()
                        .stream()
                        .map(QuizQuestion::question)
                        .collect(Collectors.toSet());

        var current = generator.generate(
                day,
                difficulty,
                previousQuestions
        );

        assertEquals(25, current.questions().size());

        for (QuizQuestion question : current.questions()) {

            assertFalse(
                    previousQuestions.contains(
                            question.question()
                    )
            );
        }
    }

    @ParameterizedTest
    @EnumSource(QuizDifficulty.class)
    void shouldGenerateCorrectArithmeticAnswers(
            QuizDifficulty difficulty
    ) {

        for (int dayOffset = 0; dayOffset < 10; dayOffset++) {

            var quiz = generator.generate(
                    day.plusDays(dayOffset),
                    difficulty
            );

            for (QuizQuestion question : quiz.questions()) {

                if (!question.question().endsWith("= ?")) {

                    continue;
                }

                int expected = calculate(
                        question.question()
                );

                String actual = question.options()
                        .get(question.correctIndex());

                assertEquals(
                        String.valueOf(expected),
                        actual,
                        question.question()
                );
            }
        }
    }

    @Test
    void shouldRejectNullDate() {

        assertThrows(
                NullPointerException.class,
                () -> generator.generate(
                        null,
                        QuizDifficulty.EASY
                )
        );
    }

    @Test
    void shouldRejectNullDifficulty() {

        assertThrows(
                NullPointerException.class,
                () -> generator.generate(day, null)
        );
    }

    @Test
    void shouldReturnImmutableQuestionList() {

        var quiz = generator.generate(
                day,
                QuizDifficulty.EASY
        );

        assertThrows(
                UnsupportedOperationException.class,
                () -> quiz.questions().clear()
        );
    }

    @Test
    void shouldRejectExhaustedGeneralKnowledgePool() {

        Set<String> excluded = new HashSet<>();

        for (int i = 0; i < 3; i++) {

            var quiz = generator.generate(
                    day.plusDays(i),
                    QuizDifficulty.EASY
            );

            quiz.questions()
                    .stream()
                    .filter(q ->
                            !q.question().endsWith("= ?")
                    )
                    .map(QuizQuestion::question)
                    .forEach(excluded::add);
        }

        assertEquals(15, excluded.size());

        assertThrows(
                IllegalStateException.class,
                () -> generator.generate(
                        day,
                        QuizDifficulty.EASY,
                        excluded
                )
        );
    }

    private int calculate(String question) {

        String expression = question
                .replace(" = ?", "")
                .trim();

        // Example: 25% of 800 + 20

        if (expression.contains("% of ")) {

            String[] parts =
                    expression.split("% of ");

            int percentage =
                    Integer.parseInt(parts[0]);

            String[] values =
                    parts[1].split(" \\+ ");

            int result =
                    percentage
                            * Integer.parseInt(values[0])
                            / 100;

            if (values.length == 2) {

                result += Integer.parseInt(values[1]);
            }

            return result;
        }

        // Example: (45 + 20) * 5

        if (expression.startsWith("(")) {

            String[] parts =
                    expression.split("\\) \\* ");

            String[] sum = parts[0]
                    .substring(1)
                    .split(" \\+ ");

            return (
                    Integer.parseInt(sum[0])
                            + Integer.parseInt(sum[1])
            ) * Integer.parseInt(parts[1]);
        }

        // Example: 45 * 20 - 5

        if (
                expression.contains(" * ")
                        && expression.contains(" - ")
        ) {

            String[] parts =
                    expression.split(" - ");

            String[] product =
                    parts[0].split(" \\* ");

            return Integer.parseInt(product[0])
                    * Integer.parseInt(product[1])
                    - Integer.parseInt(parts[1]);
        }

        String[] parts = expression.split(" ");

        int a = Integer.parseInt(parts[0]);

        int b = Integer.parseInt(parts[2]);

        return switch (parts[1]) {

            case "+" -> a + b;

            case "-" -> a - b;

            case "*" -> a * b;

            case "/" -> a / b;

            default -> throw new IllegalArgumentException(
                    "Unsupported expression: " + question
            );
        };
    }
}