package Tomato_live.rewards;

import Tomato_live.wallet.WalletService;
import Tomato_live.wallet.WalletTransactionReason;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.junit.jupiter.api.extension.ExtendWith;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import org.springframework.http.HttpStatus;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.*;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class QuizServiceCoverageTest {

    @Mock
    private QuizRepository repository;

    @Mock
    private AiQuizGenerator generator;

    @Mock
    private WalletService walletService;

    @Mock
    private PlatformTransactionManager transactionManager;

    private QuizService service;

    private UUID customerId;

    private UUID quizId;

    private UUID attemptId;

    private LocalDate day;

    private Instant startedAt;

    private Instant expiresAt;

    private List<QuizQuestion> questions;

    @BeforeEach
    void setUp() {

        service = new QuizService(
                repository,
                generator,
                walletService,
                transactionManager
        );

        customerId = UUID.randomUUID();

        quizId = UUID.randomUUID();

        attemptId = UUID.randomUUID();

        day = LocalDate.now(
                ZoneId.of("Asia/Kolkata")
        );

        startedAt = Instant.now();

        expiresAt = startedAt.plusSeconds(900);

        questions = IntStream.rangeClosed(1, 25)
                .mapToObj(i -> new QuizQuestion(
                        UUID.randomUUID(),
                        i,
                        i + " + 1 = ?",
                        List.of(
                                String.valueOf(i + 1),
                                String.valueOf(i + 2),
                                String.valueOf(i + 3),
                                String.valueOf(i + 4)
                        ),
                        0
                ))
                .toList();
    }

    private void activeCustomer() {

        when(repository.isActiveCustomer(customerId))
                .thenReturn(true);
    }

    private void enableTransaction() {

        when(transactionManager.getTransaction(any()))
                .thenReturn(new SimpleTransactionStatus());
    }

    private QuizRepository.QuizAttempt openAttempt(
            QuizDifficulty difficulty
    ) {

        return new QuizRepository.QuizAttempt(
                attemptId,
                customerId,
                quizId,
                day,
                difficulty,
                "LOCAL_VERIFIED",
                "OPEN",
                startedAt,
                expiresAt,
                null,
                null,
                null
        );
    }

    private QuizRepository.QuizAttempt submittedAttempt(
            int score
    ) {

        return new QuizRepository.QuizAttempt(
                attemptId,
                customerId,
                quizId,
                day,
                QuizDifficulty.EASY,
                "LOCAL_VERIFIED",
                "SUBMITTED",
                startedAt,
                expiresAt,
                Instant.now(),
                score,
                BigDecimal.valueOf(score).setScale(2)
        );
    }

    private void prepareSubmission() {

        activeCustomer();

        when(repository.findAttemptForUpdate(
                attemptId,
                customerId
        )).thenReturn(
                Optional.of(openAttempt(
                        QuizDifficulty.EASY
                ))
        );

        when(repository.findQuestions(quizId))
                .thenReturn(questions);
    }

    private Map<UUID, Integer> correctAnswers(int count) {

        Map<UUID, Integer> answers = new HashMap<>();

        for (int i = 0; i < count; i++) {

            QuizQuestion question = questions.get(i);

            answers.put(
                    question.id(),
                    question.correctIndex()
            );
        }

        return answers;
    }

    private void assertStatus(
            HttpStatus status,
            Runnable action
    ) {

        var exception = assertThrows(
                ResponseStatusException.class,
                action::run
        );

        assertEquals(
                status,
                exception.getStatusCode()
        );
    }

    // =============================================
    // AUTHORIZATION
    // =============================================

    @Test
    void shouldRejectInactiveCustomer() {

        when(repository.isActiveCustomer(customerId))
                .thenReturn(false);

        assertStatus(
                HttpStatus.FORBIDDEN,
                () -> service.startQuiz(
                        customerId,
                        QuizDifficulty.EASY
                )
        );

        verifyNoInteractions(walletService);
    }

    @Test
    void shouldRejectMissingDifficulty() {

        activeCustomer();

        assertStatus(
                HttpStatus.BAD_REQUEST,
                () -> service.startQuiz(
                        customerId,
                        null
                )
        );
    }

    @Test
    void shouldRejectUnknownOrForeignAttempt() {

        activeCustomer();

        when(repository.findAttemptForUpdate(
                attemptId,
                customerId
        )).thenReturn(Optional.empty());

        assertStatus(
                HttpStatus.NOT_FOUND,
                () -> service.submitQuiz(
                        customerId,
                        attemptId,
                        Map.of()
                )
        );

        verifyNoInteractions(walletService);
    }

    // =============================================
    // START AND RESUME
    // =============================================

    @ParameterizedTest
    @EnumSource(QuizDifficulty.class)
    void shouldResumeExistingLevel(
            QuizDifficulty difficulty
    ) {

        activeCustomer();

        enableTransaction();

        when(repository.findDailyAttempt(
                customerId,
                day,
                difficulty
        )).thenReturn(
                Optional.of(openAttempt(difficulty))
        );

        when(repository.findQuestions(quizId))
                .thenReturn(questions);

        var result = service.startQuiz(
                customerId,
                difficulty
        );

        assertEquals(attemptId, result.attemptId());

        assertEquals(difficulty, result.difficulty());

        assertEquals(expiresAt, result.expiresAt());

        assertEquals("OPEN", result.status());

        assertEquals(25, result.questions().size());

        assertEquals(
                new BigDecimal("25.00"),
                result.maximumReward()
        );

        verify(repository, never())
                .createAttemptIfAbsent(
                        any(),
                        any(),
                        any(),
                        anyInt()
                );

        verifyNoInteractions(generator);
    }

    @ParameterizedTest
    @EnumSource(QuizDifficulty.class)
    void shouldCreateAttemptWithCorrectDuration(
            QuizDifficulty difficulty
    ) {

        activeCustomer();

        enableTransaction();

        when(repository.findDailyAttempt(
                customerId,
                day,
                difficulty
        )).thenReturn(
                Optional.empty(),
                Optional.of(openAttempt(difficulty))
        );

        when(repository.findQuizSet(
                day,
                difficulty
        )).thenReturn(
                Optional.of(
                        new QuizRepository.QuizSet(
                                quizId,
                                day,
                                difficulty,
                                "LOCAL_VERIFIED"
                        )
                )
        );

        when(repository.findQuestions(quizId))
                .thenReturn(questions);

        var result = service.startQuiz(
                customerId,
                difficulty
        );

        int expectedDuration = switch (difficulty) {

            case EASY -> 900;

            case MEDIUM -> 600;

            case HARD -> 300;
        };

        verify(repository).createAttemptIfAbsent(
                customerId,
                quizId,
                day,
                expectedDuration
        );

        assertEquals(attemptId, result.attemptId());

        verifyNoInteractions(generator);
    }

    @Test
    void shouldGenerateAndPersistNewDailyQuiz() {

        activeCustomer();

        enableTransaction();

        when(repository.findDailyAttempt(
                customerId,
                day,
                QuizDifficulty.EASY
        )).thenReturn(
                Optional.empty(),
                Optional.of(openAttempt(
                        QuizDifficulty.EASY
                ))
        );

        when(repository.findQuizSet(
                day,
                QuizDifficulty.EASY
        )).thenReturn(Optional.empty());

        when(repository.insertQuizSet(
                day,
                QuizDifficulty.EASY,
                "LOCAL_VERIFIED"
        )).thenReturn(Optional.of(quizId));

        Set<String> previous = Set.of("Previous question");

        when(repository.findPreviousQuestionTexts(
                day,
                QuizDifficulty.EASY
        )).thenReturn(previous);

        when(generator.generate(
                day,
                QuizDifficulty.EASY,
                previous
        )).thenReturn(
                new AiQuizGenerator.GeneratedQuiz(
                        "LOCAL_VERIFIED",
                        questions
                )
        );

        when(repository.findQuestions(quizId))
                .thenReturn(questions);

        var result = service.startQuiz(
                customerId,
                QuizDifficulty.EASY
        );

        verify(repository).insertQuestions(
                quizId,
                questions
        );

        verify(repository).createAttemptIfAbsent(
                customerId,
                quizId,
                day,
                900
        );

        assertEquals(25, result.questions().size());
    }

    @Test
    void shouldReuseQuizCreatedByParallelTransaction() {

        activeCustomer();

        enableTransaction();

        when(repository.findDailyAttempt(
                customerId,
                day,
                QuizDifficulty.EASY
        )).thenReturn(
                Optional.empty(),
                Optional.of(openAttempt(
                        QuizDifficulty.EASY
                ))
        );

        when(repository.findQuizSet(
                day,
                QuizDifficulty.EASY
        )).thenReturn(
                Optional.empty(),
                Optional.of(
                        new QuizRepository.QuizSet(
                                quizId,
                                day,
                                QuizDifficulty.EASY,
                                "LOCAL_VERIFIED"
                        )
                )
        );

        when(repository.insertQuizSet(
                day,
                QuizDifficulty.EASY,
                "LOCAL_VERIFIED"
        )).thenReturn(Optional.empty());

        when(repository.findQuestions(quizId))
                .thenReturn(questions);

        var result = service.startQuiz(
                customerId,
                QuizDifficulty.EASY
        );

        assertEquals(attemptId, result.attemptId());

        verifyNoInteractions(generator);

        verify(repository).createAttemptIfAbsent(
                customerId,
                quizId,
                day,
                900
        );
    }

    // =============================================
    // SCORING AND WALLET REWARDS
    // =============================================

    @ParameterizedTest
    @ValueSource(ints = {1, 5, 10, 20, 25})
    void shouldAwardOneCoinPerCorrectAnswer(
            int score
    ) {

        activeCustomer();

        when(repository.findAttemptForUpdate(
                attemptId,
                customerId
        )).thenReturn(
                Optional.of(openAttempt(
                        QuizDifficulty.EASY
                )),
                Optional.of(submittedAttempt(score))
        );

        when(repository.findQuestions(quizId))
                .thenReturn(questions);

        BigDecimal expectedReward =
                BigDecimal.valueOf(score).setScale(2);

        var result = service.submitQuiz(
                customerId,
                attemptId,
                correctAnswers(score)
        );

        assertEquals(score, result.correctAnswers());

        assertEquals(25, result.totalQuestions());

        assertEquals(score * 4, result.percentage());

        assertEquals(expectedReward, result.reward());

        assertTrue(result.passed());

        assertFalse(result.replayed());

        verify(repository).completeAttempt(
                attemptId,
                score,
                expectedReward
        );

        verify(walletService).credit(
                customerId,
                expectedReward,
                WalletTransactionReason.AI_QUIZ,
                attemptId.toString()
        );
    }

    @Test
    void shouldAcceptEmptyAnswersWithoutReward() {

        activeCustomer();

        when(repository.findAttemptForUpdate(
                attemptId,
                customerId
        )).thenReturn(
                Optional.of(openAttempt(
                        QuizDifficulty.EASY
                )),
                Optional.of(submittedAttempt(0))
        );

        when(repository.findQuestions(quizId))
                .thenReturn(questions);

        var result = service.submitQuiz(
                customerId,
                attemptId,
                Map.of()
        );

        assertEquals(0, result.correctAnswers());

        assertEquals(
                new BigDecimal("0.00"),
                result.reward()
        );

        assertFalse(result.passed());

        verify(repository).completeAttempt(
                attemptId,
                0,
                new BigDecimal("0.00")
        );

        verifyNoInteractions(walletService);
    }

    @Test
    void shouldNotRewardIncorrectAnswers() {

        activeCustomer();

        when(repository.findAttemptForUpdate(
                attemptId,
                customerId
        )).thenReturn(
                Optional.of(openAttempt(
                        QuizDifficulty.EASY
                )),
                Optional.of(submittedAttempt(0))
        );

        when(repository.findQuestions(quizId))
                .thenReturn(questions);

        var result = service.submitQuiz(
                customerId,
                attemptId,
                Map.of(questions.getFirst().id(), 1)
        );

        assertEquals(0, result.correctAnswers());

        assertEquals(
                new BigDecimal("0.00"),
                result.reward()
        );

        verifyNoInteractions(walletService);
    }

    @Test
    void shouldReplayWithoutDuplicateWalletCredit() {

        activeCustomer();

        when(repository.findAttemptForUpdate(
                attemptId,
                customerId
        )).thenReturn(
                Optional.of(submittedAttempt(10))
        );

        when(repository.findQuestions(quizId))
                .thenReturn(questions);

        var result = service.submitQuiz(
                customerId,
                attemptId,
                correctAnswers(10)
        );

        assertTrue(result.replayed());

        assertEquals(10, result.correctAnswers());

        assertEquals(
                new BigDecimal("10.00"),
                result.reward()
        );

        verify(repository, never()).completeAttempt(
                any(),
                anyInt(),
                any()
        );

        verifyNoInteractions(walletService);
    }

    // =============================================
    // VALIDATION
    // =============================================

    @Test
    void shouldRejectForeignQuestionIds() {

        prepareSubmission();

        assertStatus(
                HttpStatus.BAD_REQUEST,
                () -> service.submitQuiz(
                        customerId,
                        attemptId,
                        Map.of(UUID.randomUUID(), 0)
                )
        );

        verifyNoInteractions(walletService);
    }

    @ParameterizedTest
    @ValueSource(ints = {-1, 4, 10})
    void shouldRejectInvalidAnswerIndex(int index) {

        prepareSubmission();

        assertStatus(
                HttpStatus.BAD_REQUEST,
                () -> service.submitQuiz(
                        customerId,
                        attemptId,
                        Map.of(
                                questions.getFirst().id(),
                                index
                        )
                )
        );

        verifyNoInteractions(walletService);
    }

    @Test
    void shouldRejectNullAnswers() {

        prepareSubmission();

        assertStatus(
                HttpStatus.BAD_REQUEST,
                () -> service.submitQuiz(
                        customerId,
                        attemptId,
                        null
                )
        );

        verifyNoInteractions(walletService);
    }

    @Test
    void shouldRejectNullAnswerIndex() {

        prepareSubmission();

        Map<UUID, Integer> answers = new HashMap<>();

        answers.put(
                questions.getFirst().id(),
                null
        );

        assertStatus(
                HttpStatus.BAD_REQUEST,
                () -> service.submitQuiz(
                        customerId,
                        attemptId,
                        answers
                )
        );

        verifyNoInteractions(walletService);
    }

    @Test
    void shouldRejectMoreThanTwentyFiveAnswers() {

        prepareSubmission();

        Map<UUID, Integer> answers =
                correctAnswers(25);

        answers.put(UUID.randomUUID(), 0);

        assertStatus(
                HttpStatus.BAD_REQUEST,
                () -> service.submitQuiz(
                        customerId,
                        attemptId,
                        answers
                )
        );

        verifyNoInteractions(walletService);
    }

    @Test
    void shouldRejectLegacyFiveQuestionQuiz() {

        activeCustomer();

        when(repository.findAttemptForUpdate(
                attemptId,
                customerId
        )).thenReturn(
                Optional.of(openAttempt(
                        QuizDifficulty.EASY
                ))
        );

        when(repository.findQuestions(quizId))
                .thenReturn(questions.subList(0, 5));

        assertStatus(
                HttpStatus.CONFLICT,
                () -> service.submitQuiz(
                        customerId,
                        attemptId,
                        Map.of()
                )
        );

        verifyNoInteractions(walletService);
    }

    @Test
    void shouldRejectExpiredAttempt() {

        activeCustomer();

        expiresAt = Instant.now().minusSeconds(1);

        startedAt = expiresAt.minusSeconds(900);

        when(repository.findAttemptForUpdate(
                attemptId,
                customerId
        )).thenReturn(
                Optional.of(openAttempt(
                        QuizDifficulty.EASY
                ))
        );

        when(repository.findQuestions(quizId))
                .thenReturn(questions);

        assertStatus(
                HttpStatus.CONFLICT,
                () -> service.submitQuiz(
                        customerId,
                        attemptId,
                        correctAnswers(1)
                )
        );

        verifyNoInteractions(walletService);
    }

    @Test
    void shouldNotCreditWalletWhenDatabaseRejectsSubmission() {

        prepareSubmission();

        doThrow(
                new ResponseStatusException(
                        HttpStatus.CONFLICT,
                        "Quiz already submitted or expired"
                )
        ).when(repository).completeAttempt(
                attemptId,
                1,
                new BigDecimal("1.00")
        );

        assertStatus(
                HttpStatus.CONFLICT,
                () -> service.submitQuiz(
                        customerId,
                        attemptId,
                        correctAnswers(1)
                )
        );

        verifyNoInteractions(walletService);
    }

    // =============================================
    // DAILY ATTEMPT RESPONSES
    // =============================================

    @Test
    void shouldReturnSelectedDailyAttempt() {

        activeCustomer();

        when(repository.findDailyAttempt(
                customerId,
                day,
                QuizDifficulty.EASY
        )).thenReturn(
                Optional.of(openAttempt(
                        QuizDifficulty.EASY
                ))
        );

        when(repository.findQuestions(quizId))
                .thenReturn(questions);

        var result = service.getTodayQuiz(
                customerId,
                QuizDifficulty.EASY
        );

        assertEquals(attemptId, result.attemptId());

        assertEquals(25, result.questions().size());
    }

    @Test
    void shouldReturnMostRecentDailyAttempt() {

        activeCustomer();

        when(repository.findDailyAttempt(
                customerId,
                day
        )).thenReturn(
                Optional.of(submittedAttempt(5))
        );

        var result = service.getTodayQuiz(customerId);

        assertEquals("SUBMITTED", result.status());

        assertEquals(5, result.score());

        assertTrue(result.questions().isEmpty());

        verify(repository, never()).findQuestions(any());
    }

    @Test
    void shouldReturnAllDailyLevels() {

        activeCustomer();

        when(repository.findDailyAttempts(
                customerId,
                day
        )).thenReturn(
                List.of(
                        openAttempt(QuizDifficulty.EASY),
                        openAttempt(QuizDifficulty.MEDIUM),
                        openAttempt(QuizDifficulty.HARD)
                )
        );

        when(repository.findQuestions(quizId))
                .thenReturn(questions);

        var result = service.getTodayQuizzes(
                customerId
        );

        assertEquals(3, result.size());

        assertEquals(
                QuizDifficulty.EASY,
                result.get(0).difficulty()
        );

        assertEquals(
                QuizDifficulty.MEDIUM,
                result.get(1).difficulty()
        );

        assertEquals(
                QuizDifficulty.HARD,
                result.get(2).difficulty()
        );
    }

    @Test
    void shouldReturnEmptyDailyAttempts() {

        activeCustomer();

        when(repository.findDailyAttempts(
                customerId,
                day
        )).thenReturn(List.of());

        assertTrue(
                service.getTodayQuizzes(customerId)
                        .isEmpty()
        );
    }

    @Test
    void shouldHideExpiredQuizQuestions() {

        activeCustomer();

        expiresAt = Instant.now().minusSeconds(1);

        startedAt = expiresAt.minusSeconds(900);

        when(repository.findDailyAttempt(
                customerId,
                day,
                QuizDifficulty.EASY
        )).thenReturn(
                Optional.of(openAttempt(
                        QuizDifficulty.EASY
                ))
        );

        var result = service.getTodayQuiz(
                customerId,
                QuizDifficulty.EASY
        );

        assertEquals("EXPIRED", result.status());

        assertTrue(result.questions().isEmpty());

        verify(repository, never()).findQuestions(any());
    }

    @Test
    void shouldReturnNotFoundForMissingDailyAttempt() {

        activeCustomer();

        when(repository.findDailyAttempt(
                customerId,
                day,
                QuizDifficulty.HARD
        )).thenReturn(Optional.empty());

        assertStatus(
                HttpStatus.NOT_FOUND,
                () -> service.getTodayQuiz(
                        customerId,
                        QuizDifficulty.HARD
                )
        );
    }
}
