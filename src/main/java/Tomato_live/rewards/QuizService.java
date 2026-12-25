package Tomato_live.rewards;

import Tomato_live.wallet.WalletService;
import Tomato_live.wallet.WalletTransactionReason;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@Service
public class QuizService {

    private static final int QUESTION_COUNT = 25;

    private static final BigDecimal MAX_REWARD =
            new BigDecimal("25.00");

    private static final ZoneId REWARD_ZONE =
            ZoneId.of("Asia/Kolkata");

    private final QuizRepository quizRepository;
    private final AiQuizGenerator quizGenerator;
    private final WalletService walletService;

    private final TransactionTemplate transactionTemplate;

    public QuizService(
            QuizRepository quizRepository,
            AiQuizGenerator quizGenerator,
            WalletService walletService,
            PlatformTransactionManager transactionManager
    ) {

        this.quizRepository = quizRepository;
        this.quizGenerator = quizGenerator;
        this.walletService = walletService;

        this.transactionTemplate =
                new TransactionTemplate(
                        transactionManager
                );
    }


    // =============================================
    // START OR RESUME SELECTED LEVEL
    // =============================================

    public QuizAttemptResponse startQuiz(
            UUID customerId,
            QuizDifficulty difficulty
    ) {

        requireActiveCustomer(customerId);

        if (difficulty == null) {

            throw badRequest(
                    "Quiz difficulty is required"
            );
        }

        QuizRepository.QuizAttempt attempt =
                transactionTemplate.execute(status -> {

                    LocalDate day =
                            LocalDate.now(REWARD_ZONE);

                    requireActiveCustomer(customerId);

                    var existingAttempt =
                            quizRepository.findDailyAttempt(
                                    customerId,
                                    day,
                                    difficulty
                            );

                    if (existingAttempt.isPresent()) {

                        return existingAttempt.get();
                    }

                    UUID quizId;

                    var existingQuiz =
                            quizRepository.findQuizSet(
                                    day,
                                    difficulty
                            );

                    if (existingQuiz.isPresent()) {

                        quizId = existingQuiz.get().id();

                    } else {

                        var insertedQuizId =
                                quizRepository.insertQuizSet(
                                        day,
                                        difficulty,
                                        AiQuizGenerator.SOURCE
                                );

                        if (insertedQuizId.isPresent()) {

                            quizId = insertedQuizId.get();

                            Set<String> previousQuestions =
                                    quizRepository
                                            .findPreviousQuestionTexts(
                                                    day,
                                                    difficulty
                                            );

                            var generated =
                                    quizGenerator.generate(
                                            day,
                                            difficulty,
                                            previousQuestions
                                    );

                            if (generated.questions().size()
                                    != QUESTION_COUNT) {

                                throw new IllegalStateException(
                                        "Invalid generated question count"
                                );
                            }

                            quizRepository.insertQuestions(
                                    quizId,
                                    generated.questions()
                            );

                        } else {

                            // A parallel transaction created
                            // the same daily quiz first.

                            quizId = quizRepository
                                    .findQuizSet(
                                            day,
                                            difficulty
                                    )
                                    .orElseThrow()
                                    .id();
                        }
                    }

                    quizRepository.createAttemptIfAbsent(
                            customerId,
                            quizId,
                            day,
                            durationSeconds(difficulty)
                    );

                    return quizRepository
                            .findDailyAttempt(
                                    customerId,
                                    day,
                                    difficulty
                            )
                            .orElseThrow(() ->
                                    new IllegalStateException(
                                            "Quiz attempt not created"
                                    )
                            );
                });

        if (attempt == null) {

            throw new IllegalStateException(
                    "Unable to start quiz"
            );
        }

        return buildAttemptResponse(attempt);
    }


    // =============================================
    // SUBMIT QUIZ AND CREDIT WALLET
    // =============================================

    @Transactional
    public QuizResult submitQuiz(
            UUID customerId,
            UUID attemptId,
            Map<UUID, Integer> answers
    ) {

        requireActiveCustomer(customerId);

        QuizRepository.QuizAttempt attempt =
                quizRepository.findAttemptForUpdate(
                        attemptId,
                        customerId

                ).orElseThrow(() ->
                        notFound("Quiz attempt not found")
                );

        List<QuizQuestion> questions =
                quizRepository.findQuestions(
                        attempt.quizId()
                );

        // Retry returns the original result.
        // Wallet is not credited again.

        if ("SUBMITTED".equals(attempt.status())) {

            return buildResult(
                    attempt,
                    questions.size(),
                    true
            );
        }

        // Old quiz attempts are preserved for history
        // but cannot be submitted under the new rules.

        if (questions.size() != QUESTION_COUNT) {

            throw conflict(
                    "This legacy quiz is unavailable. "
                            + "Start today's new quiz instead."
            );
        }

        if (!Instant.now().isBefore(
                attempt.expiresAt()
        )) {

            throw conflict(
                    "Quiz attempt has expired"
            );
        }

        validateAnswers(
                questions,
                answers
        );

        int correctAnswers = 0;

        for (QuizQuestion question : questions) {

            Integer submittedAnswer =
                    answers.get(question.id());

            if (submittedAnswer != null
                    && submittedAnswer
                    == question.correctIndex()) {

                correctAnswers++;
            }
        }


        // One correct answer = one Tomato Coin.

        BigDecimal reward =
                BigDecimal.valueOf(correctAnswers)
                        .setScale(2);


        // Database performs a second expiry check.

        quizRepository.completeAttempt(
                attemptId,
                correctAnswers,
                reward
        );


        // Wallet credit and result are committed together.

        if (correctAnswers > 0) {

            walletService.credit(
                    customerId,
                    reward,
                    WalletTransactionReason.AI_QUIZ,
                    attemptId.toString()
            );
        }

        QuizRepository.QuizAttempt completedAttempt =
                quizRepository.findAttemptForUpdate(
                        attemptId,
                        customerId

                ).orElseThrow();

        return buildResult(
                completedAttempt,
                QUESTION_COUNT,
                false
        );
    }


    // =============================================
    // TODAY'S MOST RECENT ATTEMPT
    // =============================================

    @Transactional(readOnly = true)
    public QuizAttemptResponse getTodayQuiz(
            UUID customerId
    ) {

        requireActiveCustomer(customerId);

        LocalDate today =
                LocalDate.now(REWARD_ZONE);

        var attempt =
                quizRepository.findDailyAttempt(
                        customerId,
                        today

                ).orElseThrow(() ->
                        notFound("No quiz attempt found today")
                );

        return buildAttemptResponse(attempt);
    }


    // =============================================
    // TODAY'S SELECTED LEVEL
    // =============================================

    @Transactional(readOnly = true)
    public QuizAttemptResponse getTodayQuiz(
            UUID customerId,
            QuizDifficulty difficulty
    ) {

        requireActiveCustomer(customerId);

        var attempt =
                quizRepository.findDailyAttempt(
                        customerId,
                        LocalDate.now(REWARD_ZONE),
                        difficulty

                ).orElseThrow(() ->
                        notFound("No attempt found for this level")
                );

        return buildAttemptResponse(attempt);
    }


    // =============================================
    // TODAY'S ALL LEVELS
    // =============================================

    @Transactional(readOnly = true)
    public List<QuizAttemptResponse> getTodayQuizzes(
            UUID customerId
    ) {

        requireActiveCustomer(customerId);

        return quizRepository.findDailyAttempts(
                        customerId,
                        LocalDate.now(REWARD_ZONE)
                )
                .stream()
                .map(this::buildAttemptResponse)
                .toList();
    }


    // =============================================
    // ANSWER VALIDATION
    // =============================================

    private void validateAnswers(
            List<QuizQuestion> questions,
            Map<UUID, Integer> answers
    ) {

        if (answers == null
                || answers.size() > QUESTION_COUNT) {

            throw badRequest(
                    "A maximum of 25 answers is allowed"
            );
        }

        Set<UUID> validQuestionIds =
                new HashSet<>();

        for (QuizQuestion question : questions) {

            validQuestionIds.add(question.id());
        }

        for (var entry : answers.entrySet()) {

            if (!validQuestionIds.contains(
                    entry.getKey()
            )) {

                throw badRequest(
                        "Answer does not belong to this quiz"
                );
            }

            Integer answer = entry.getValue();

            if (answer == null
                    || answer < 0
                    || answer > 3) {

                throw badRequest(
                        "Answer index must be between 0 and 3"
                );
            }
        }
    }


    // =============================================
    // SERVER-SIDE DIFFICULTY TIMER
    // =============================================

    private int durationSeconds(
            QuizDifficulty difficulty
    ) {

        return switch (difficulty) {

            case EASY -> 15 * 60;

            case MEDIUM -> 10 * 60;

            case HARD -> 5 * 60;
        };
    }


    // =============================================
    // PUBLIC ATTEMPT RESPONSE
    // =============================================

    private QuizAttemptResponse buildAttemptResponse(
            QuizRepository.QuizAttempt attempt
    ) {

        String status = attempt.status();

        if ("OPEN".equals(status)
                && !Instant.now().isBefore(
                        attempt.expiresAt()
                )) {

            status = "EXPIRED";
        }

        List<QuizQuestion.PublicQuestion> publicQuestions =
                "OPEN".equals(status)

                        ? quizRepository
                        .findQuestions(attempt.quizId())
                        .stream()
                        .map(QuizQuestion::toPublicQuestion)
                        .toList()

                        : List.of();

        return new QuizAttemptResponse(

                attempt.id(),

                attempt.day(),

                attempt.difficulty(),

                attempt.source(),

                status,

                attempt.startedAt(),

                attempt.expiresAt(),

                MAX_REWARD,

                attempt.score(),

                attempt.reward(),

                publicQuestions
        );
    }


    // =============================================
    // BUILD RESULT
    // =============================================

    private QuizResult buildResult(
            QuizRepository.QuizAttempt attempt,
            int totalQuestions,
            boolean replayed
    ) {

        int score = attempt.score();

        BigDecimal reward = attempt.reward();

        int percentage = totalQuestions == 0
                ? 0
                : score * 100 / totalQuestions;

        return new QuizResult(
                attempt.id(),
                score,
                totalQuestions,
                percentage,

                // Compatibility field.
                // True means a reward was earned.

                reward.signum() > 0,

                reward,
                attempt.submittedAt(),
                replayed
        );
    }


    // =============================================
    // AUTHORIZATION AND ERRORS
    // =============================================

    private void requireActiveCustomer(
            UUID customerId
    ) {

        if (!quizRepository.isActiveCustomer(
                customerId
        )) {

            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "Customer account is unavailable"
            );
        }
    }

    private ResponseStatusException badRequest(
            String message
    ) {

        return new ResponseStatusException(
                HttpStatus.BAD_REQUEST,
                message
        );
    }

    private ResponseStatusException conflict(
            String message
    ) {

        return new ResponseStatusException(
                HttpStatus.CONFLICT,
                message
        );
    }

    private ResponseStatusException notFound(
            String message
    ) {

        return new ResponseStatusException(
                HttpStatus.NOT_FOUND,
                message
        );
    }


    // =============================================
    // RESPONSE RECORDS
    // =============================================

    public record QuizAttemptResponse(

            UUID attemptId,

            LocalDate day,

            QuizDifficulty difficulty,

            String source,

            String status,

            Instant startedAt,

            Instant expiresAt,

            BigDecimal maximumReward,

            Integer score,

            BigDecimal earnedReward,

            List<QuizQuestion.PublicQuestion> questions

    ) {
    }

    public record QuizResult(

            UUID attemptId,

            int correctAnswers,

            int totalQuestions,

            int percentage,

            boolean passed,

            BigDecimal reward,

            Instant submittedAt,

            boolean replayed

    ) {
    }
}