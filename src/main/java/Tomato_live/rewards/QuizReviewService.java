package Tomato_live.rewards;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class QuizReviewService {

    private static final ZoneId REWARD_ZONE =
            ZoneId.of("Asia/Kolkata");

    private final JdbcTemplate jdbc;

    private final QuizService quizService;

    private final QuizRepository quizRepository;

    public QuizReviewService(
            JdbcTemplate jdbc,
            QuizService quizService,
            QuizRepository quizRepository
    ) {
        this.jdbc = jdbc;
        this.quizService = quizService;
        this.quizRepository = quizRepository;
    }


    // =====================================================
    // DAILY DASHBOARD
    // =====================================================

    @Transactional(readOnly = true)
    public DashboardResponse getDashboard(UUID customerId) {

        LocalDate today =
                LocalDate.now(REWARD_ZONE);

        List<AttemptSummary> attempts = jdbc.query(
                """
                SELECT
                    a.id,
                    s.difficulty,
                    CASE
                        WHEN a.status = 'OPEN'
                         AND a.expires_at <= NOW()
                        THEN 'EXPIRED'
                        ELSE a.status
                    END AS display_status,
                    a.score,
                    a.reward_amount,
                    a.started_at,
                    a.expires_at
                FROM quiz_attempts a
                JOIN quiz_sets s
                  ON s.id = a.quiz_id
                WHERE a.customer_id = ?
                  AND a.reward_day = ?
                ORDER BY a.started_at DESC
                """,
                (rs, rowNum) -> new AttemptSummary(
                        rs.getObject("id", UUID.class),
                        rs.getString("difficulty"),
                        rs.getString("display_status"),
                        rs.getObject("score", Integer.class),
                        rs.getBigDecimal("reward_amount"),
                        rs.getObject(
                                "started_at",
                                OffsetDateTime.class
                        ).toInstant(),
                        rs.getObject(
                                "expires_at",
                                OffsetDateTime.class
                        ).toInstant()
                ),
                customerId,
                today
        );

        BigDecimal earnedToday = attempts.stream()

                .filter(attempt ->
                        "SUBMITTED".equals(attempt.status()))

                .map(AttemptSummary::earnedReward)

                .filter(amount -> amount != null)

                .reduce(BigDecimal.ZERO, BigDecimal::add);


        // Only submitted attempts count as completed.

        int levelsCompleted = (int) attempts.stream()

                .filter(attempt ->
                        "SUBMITTED".equals(attempt.status()))

                .map(AttemptSummary::difficulty)

                .distinct()

                .count();

        return new DashboardResponse(
                today,
                earnedToday,
                levelsCompleted,
                attempts
        );
    }


    // =====================================================
    // SUBMIT QUIZ AND STORE ANSWER REVIEW
    // =====================================================

    @Transactional
    public QuizService.QuizResult submitWithReview(
            UUID customerId,
            UUID attemptId,
            Map<UUID, Integer> answers
    ) {

        QuizService.QuizResult result =
                quizService.submitQuiz(
                        customerId,
                        attemptId,
                        answers
                );


        // Replayed submissions cannot modify answer history.

        if (result.replayed()) {
            return result;
        }


        UUID quizId = jdbc.query(
                """
                SELECT quiz_id
                FROM quiz_attempts
                WHERE id = ?
                  AND customer_id = ?
                  AND status = 'SUBMITTED'
                """,
                (rs, rowNum) ->
                        rs.getObject("quiz_id", UUID.class),
                attemptId,
                customerId

        ).stream().findFirst().orElseThrow(

                () -> new IllegalStateException(
                        "Submitted quiz could not be verified"
                )

        );


        List<QuizQuestion> questions =
                quizRepository.findQuestions(quizId);


        if (questions.size() != result.totalQuestions()) {

            throw new IllegalStateException(
                    "Quiz review question count mismatch"
            );

        }


        Map<UUID, Integer> submittedAnswers =
                answers == null
                        ? Map.of()
                        : answers;


        // Record every question, including unanswered ones.

        for (QuizQuestion question : questions) {

            Integer selectedIndex =
                    submittedAnswers.get(question.id());

            jdbc.update(
                    """
                    INSERT INTO quiz_review_answers (
                        attempt_id,
                        question_id,
                        selected_index
                    )
                    VALUES (?, ?, ?)
                    """,
                    attemptId,
                    question.id(),
                    selectedIndex
            );

        }

        return result;
    }


    // =====================================================
    // GET SUBMITTED OR EXPIRED QUIZ REVIEW
    // =====================================================

    @Transactional(
            readOnly = true,
            isolation = Isolation.REPEATABLE_READ
    )
    public QuizReviewResponse getReview(
            UUID customerId,
            UUID attemptId
    ) {

        ReviewAttempt attempt = jdbc.query(
                """
                SELECT
                    a.id,
                    CASE
                        WHEN a.status = 'OPEN'
                         AND a.expires_at <= NOW()
                        THEN 'EXPIRED'
                        ELSE a.status
                    END AS review_status,
                    a.score,
                    a.reward_amount,
                    s.difficulty
                FROM quiz_attempts a
                JOIN quiz_sets s
                  ON s.id = a.quiz_id
                WHERE a.id = ?
                  AND a.customer_id = ?
                """,
                (rs, rowNum) -> new ReviewAttempt(
                        rs.getObject("id", UUID.class),
                        rs.getString("review_status"),
                        rs.getObject("score", Integer.class),
                        rs.getBigDecimal("reward_amount"),
                        rs.getString("difficulty")
                ),
                attemptId,
                customerId

        ).stream().findFirst().orElseThrow(

                () -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Quiz attempt not found"
                )
        );


        boolean submitted =
                "SUBMITTED".equals(attempt.status());

        boolean expired =
                "EXPIRED".equals(attempt.status());


        // Never expose correct answers during an active quiz.

        if (!submitted && !expired) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Answer review is available after submission or expiry"
            );

        }


        // Retrieve questions independently of answer records.
        // LEFT JOIN ensures unanswered questions are included.

        List<ReviewQuestion> questions = jdbc.query(
                """
                SELECT
                    q.id,
                    q.position,
                    q.question,
                    q.option_a,
                    q.option_b,
                    q.option_c,
                    q.option_d,
                    q.correct_index,
                    r.selected_index,
                    r.question_id IS NOT NULL AS recorded
                FROM quiz_attempts a
                JOIN quiz_questions q
                  ON q.quiz_id = a.quiz_id
                LEFT JOIN quiz_review_answers r
                  ON r.attempt_id = a.id
                 AND r.question_id = q.id
                WHERE a.id = ?
                  AND a.customer_id = ?
                  AND (
                        a.status = 'SUBMITTED'
                        OR (
                            a.status = 'OPEN'
                            AND a.expires_at <= NOW()
                        )
                  )
                ORDER BY q.position
                """,
                (rs, rowNum) -> new ReviewQuestion(
                        rs.getObject("id", UUID.class),
                        rs.getInt("position"),
                        rs.getString("question"),
                        List.of(
                                rs.getString("option_a"),
                                rs.getString("option_b"),
                                rs.getString("option_c"),
                                rs.getString("option_d")
                        ),
                        submitted
                                ? rs.getObject(
                                        "selected_index",
                                        Integer.class
                                )
                                : null,
                        rs.getInt("correct_index"),
                        submitted && rs.getBoolean("recorded")
                ),
                attemptId,
                customerId
        );


        boolean answersRecorded =
                submitted
                        && !questions.isEmpty()
                        && questions.stream()
                                    .allMatch(ReviewQuestion::recorded);


        // Expired attempts are read-only.
        // Do not submit, update scores or credit wallet.

        int correctAnswers = submitted
                && attempt.score() != null
                ? attempt.score()
                : 0;


        BigDecimal reward = submitted
                && attempt.reward() != null
                ? attempt.reward()
                : BigDecimal.ZERO;


        return new QuizReviewResponse(
                attempt.id(),
                attempt.difficulty(),
                correctAnswers,
                questions.size(),
                reward,
                answersRecorded,
                questions,
                attempt.status()
        );
    }


    // =====================================================
    // RESPONSE RECORDS
    // =====================================================

    public record AttemptSummary(
            UUID attemptId,
            String difficulty,
            String status,
            Integer score,
            BigDecimal earnedReward,
            Instant startedAt,
            Instant expiresAt
    ) {
    }


    public record DashboardResponse(
            LocalDate day,
            BigDecimal earnedToday,
            int levelsCompleted,
            List<AttemptSummary> attempts
    ) {
    }


    private record ReviewAttempt(
            UUID id,
            String status,
            Integer score,
            BigDecimal reward,
            String difficulty
    ) {
    }


    public record ReviewQuestion(
            UUID id,
            int position,
            String question,
            List<String> options,
            Integer selectedIndex,
            int correctIndex,
            boolean recorded
    ) {
    }


    public record QuizReviewResponse(
            UUID attemptId,
            String difficulty,
            Integer correctAnswers,
            int totalQuestions,
            BigDecimal reward,
            boolean answersRecorded,
            List<ReviewQuestion> questions,
            String status
    ) {
    }
}