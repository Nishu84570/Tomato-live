package Tomato_live.rewards;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;

import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;

import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

@Repository
public class QuizRepository {

    private final JdbcTemplate jdbc;

    public QuizRepository(JdbcTemplate jdbc) {

        this.jdbc = jdbc;
    }


    // =============================================
    // CUSTOMER VALIDATION
    // =============================================

    public boolean isActiveCustomer(UUID customerId) {

        return Boolean.TRUE.equals(
                jdbc.queryForObject(
                        """
                        SELECT EXISTS (
                            SELECT 1
                            FROM users
                            WHERE id = ?
                              AND role = 'CUSTOMER'
                              AND enabled = TRUE
                        )
                        """,
                        Boolean.class,
                        customerId
                )
        );
    }


    // =============================================
    // FIND DAILY QUIZ SET
    // =============================================

    public Optional<QuizSet> findQuizSet(
            LocalDate day,
            QuizDifficulty difficulty
    ) {

        return jdbc.query(
                """
                SELECT id, quiz_day, difficulty, source

                FROM quiz_sets

                WHERE quiz_day = ?
                  AND difficulty = ?
                  AND quiz_version = 2
                """,
                (rs, rowNum) -> new QuizSet(
                        rs.getObject("id", UUID.class),
                        rs.getObject(
                                "quiz_day",
                                LocalDate.class
                        ),
                        QuizDifficulty.valueOf(
                                rs.getString("difficulty")
                        ),
                        rs.getString("source")
                ),
                day,
                difficulty.name()

        ).stream().findFirst();
    }


    // =============================================
    // CREATE SHARED DAILY QUESTION SET
    // =============================================

    public Optional<UUID> insertQuizSet(
            LocalDate day,
            QuizDifficulty difficulty,
            String source
    ) {

        return jdbc.query(
                """
                INSERT INTO quiz_sets (
                    quiz_day,
                    difficulty,
                    source,
                    quiz_version
                )

                VALUES (?, ?, ?, 2)

                ON CONFLICT (
                    quiz_day,
                    difficulty,
                    quiz_version
                )

                DO NOTHING

                RETURNING id
                """,
                (rs, rowNum) ->
                        rs.getObject("id", UUID.class),
                day,
                difficulty.name(),
                source

        ).stream().findFirst();
    }


    // =============================================
    // PREVENT REPEATS FROM PREVIOUS QUIZ
    // =============================================

    public Set<String> findPreviousQuestionTexts(
            LocalDate day,
            QuizDifficulty difficulty
    ) {

        List<String> questions = jdbc.queryForList(
                """
                SELECT question

                FROM quiz_questions

                WHERE quiz_id = (

                    SELECT id

                    FROM quiz_sets

                    WHERE quiz_day < ?
                      AND difficulty = ?
                      AND quiz_version = 2

                    ORDER BY quiz_day DESC

                    LIMIT 1
                )
                """,
                String.class,
                day,
                difficulty.name()
        );

        return new HashSet<>(questions);
    }


    // =============================================
    // SAVE QUESTIONS
    // =============================================

    public void insertQuestions(
            UUID quizId,
            List<QuizQuestion> questions
    ) {

        jdbc.batchUpdate(
                """
                INSERT INTO quiz_questions (
                    id,
                    quiz_id,
                    position,
                    question,
                    option_a,
                    option_b,
                    option_c,
                    option_d,
                    correct_index
                )

                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                """,

                questions,

                questions.size(),

                (ps, question) -> {

                    ps.setObject(1, question.id());
                    ps.setObject(2, quizId);

                    ps.setInt(
                            3,
                            question.position()
                    );

                    ps.setString(
                            4,
                            question.question()
                    );

                    ps.setString(
                            5,
                            question.options().get(0)
                    );

                    ps.setString(
                            6,
                            question.options().get(1)
                    );

                    ps.setString(
                            7,
                            question.options().get(2)
                    );

                    ps.setString(
                            8,
                            question.options().get(3)
                    );

                    ps.setInt(
                            9,
                            question.correctIndex()
                    );
                }
        );
    }


    public List<QuizQuestion> findQuestions(
            UUID quizId
    ) {

        return jdbc.query(
                """
                SELECT *

                FROM quiz_questions

                WHERE quiz_id = ?

                ORDER BY position
                """,

                (rs, rowNum) -> new QuizQuestion(
                        rs.getObject("id", UUID.class),
                        rs.getInt("position"),
                        rs.getString("question"),

                        List.of(
                                rs.getString("option_a"),
                                rs.getString("option_b"),
                                rs.getString("option_c"),
                                rs.getString("option_d")
                        ),

                        rs.getInt("correct_index")
                ),

                quizId
        );
    }


    // =============================================
    // ONE ATTEMPT PER CUSTOMER PER DAILY LEVEL
    // =============================================

    public void createAttemptIfAbsent(
            UUID customerId,
            UUID quizId,
            LocalDate day,
            int durationSeconds
    ) {

        jdbc.update(
                """
                INSERT INTO quiz_attempts (
                    customer_id,
                    quiz_id,
                    reward_day,
                    started_at,
                    expires_at
                )

                SELECT
                    u.id,
                    ?,
                    ?,
                    tick.ts,
                    tick.ts + (? * INTERVAL '1 second')

                FROM users u

                CROSS JOIN (
                    SELECT clock_timestamp() AS ts
                ) tick

                WHERE u.id = ?
                  AND u.role = 'CUSTOMER'
                  AND u.enabled = TRUE

                ON CONFLICT (customer_id, quiz_id)

                DO NOTHING
                """,

                quizId,
                day,
                durationSeconds,
                customerId
        );
    }


    // =============================================
    // GET PARTICULAR DAILY LEVEL
    // =============================================

    public Optional<QuizAttempt> findDailyAttempt(
            UUID customerId,
            LocalDate day,
            QuizDifficulty difficulty
    ) {

        return jdbc.query(
                """
                SELECT
                    a.*,
                    q.difficulty,
                    q.source

                FROM quiz_attempts a

                JOIN quiz_sets q
                    ON q.id = a.quiz_id

                WHERE a.customer_id = ?
                  AND a.reward_day = ?
                  AND q.difficulty = ?
                  AND q.quiz_version = 2
                """,

                ATTEMPT_MAPPER,

                customerId,
                day,
                difficulty.name()

        ).stream().findFirst();
    }


    // Compatibility with existing today endpoint.

    public Optional<QuizAttempt> findDailyAttempt(
            UUID customerId,
            LocalDate day
    ) {

        return jdbc.query(
                """
                SELECT
                    a.*,
                    q.difficulty,
                    q.source

                FROM quiz_attempts a

                JOIN quiz_sets q
                    ON q.id = a.quiz_id

                WHERE a.customer_id = ?
                  AND a.reward_day = ?
                  AND q.quiz_version = 2

                ORDER BY a.started_at DESC, a.id

                LIMIT 1
                """,

                ATTEMPT_MAPPER,

                customerId,
                day

        ).stream().findFirst();
    }


    // =============================================
    // GET ALL THREE DAILY LEVELS
    // =============================================

    public List<QuizAttempt> findDailyAttempts(
            UUID customerId,
            LocalDate day
    ) {

        return jdbc.query(
                """
                SELECT
                    a.*,
                    q.difficulty,
                    q.source

                FROM quiz_attempts a

                JOIN quiz_sets q
                    ON q.id = a.quiz_id

                WHERE a.customer_id = ?
                  AND a.reward_day = ?
                  AND q.quiz_version = 2

                ORDER BY
                    CASE q.difficulty
                        WHEN 'EASY' THEN 1
                        WHEN 'MEDIUM' THEN 2
                        WHEN 'HARD' THEN 3
                        ELSE 4
                    END
                """,

                ATTEMPT_MAPPER,

                customerId,
                day
        );
    }


    // =============================================
    // LOCK ATTEMPT BEFORE GRADING
    // =============================================

    public Optional<QuizAttempt> findAttemptForUpdate(
            UUID attemptId,
            UUID customerId
    ) {

        return jdbc.query(
                """
                SELECT
                    a.*,
                    q.difficulty,
                    q.source

                FROM quiz_attempts a

                JOIN quiz_sets q
                    ON q.id = a.quiz_id

                WHERE a.id = ?
                  AND a.customer_id = ?

                FOR UPDATE OF a
                """,

                ATTEMPT_MAPPER,

                attemptId,
                customerId

        ).stream().findFirst();
    }


    // =============================================
    // COMPLETE BEFORE SERVER DEADLINE
    // =============================================

    public void completeAttempt(
            UUID attemptId,
            int score,
            BigDecimal reward
    ) {

        int updated = jdbc.update(
                """
                UPDATE quiz_attempts

                SET
                    status = 'SUBMITTED',
                    score = ?,
                    reward_amount = ?,
                    submitted_at = clock_timestamp()

                WHERE id = ?
                  AND status = 'OPEN'
                  AND expires_at > clock_timestamp()
                """,

                score,
                reward,
                attemptId
        );

        if (updated != 1) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Quiz already submitted or expired"
            );
        }
    }


    // =============================================
    // ATTEMPT MAPPER
    // =============================================

    private static final RowMapper<QuizAttempt>
            ATTEMPT_MAPPER = (rs, rowNum) -> {

        OffsetDateTime submittedAt =
                rs.getObject(
                        "submitted_at",
                        OffsetDateTime.class
                );

        return new QuizAttempt(

                rs.getObject("id", UUID.class),

                rs.getObject(
                        "customer_id",
                        UUID.class
                ),

                rs.getObject(
                        "quiz_id",
                        UUID.class
                ),

                rs.getObject(
                        "reward_day",
                        LocalDate.class
                ),

                QuizDifficulty.valueOf(
                        rs.getString("difficulty")
                ),

                rs.getString("source"),

                rs.getString("status"),

                rs.getObject(
                        "started_at",
                        OffsetDateTime.class
                ).toInstant(),

                rs.getObject(
                        "expires_at",
                        OffsetDateTime.class
                ).toInstant(),

                submittedAt == null
                        ? null
                        : submittedAt.toInstant(),

                rs.getObject(
                        "score",
                        Integer.class
                ),

                rs.getBigDecimal("reward_amount")
        );
    };


    // =============================================
    // INTERNAL RECORDS
    // =============================================

    public record QuizSet(
            UUID id,
            LocalDate day,
            QuizDifficulty difficulty,
            String source
    ) {
    }

    public record QuizAttempt(
            UUID id,
            UUID customerId,
            UUID quizId,
            LocalDate day,
            QuizDifficulty difficulty,
            String source,
            String status,
            Instant startedAt,
            Instant expiresAt,
            Instant submittedAt,
            Integer score,
            BigDecimal reward
    ) {
    }
}