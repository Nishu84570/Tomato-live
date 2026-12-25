package Tomato_live.support;

import org.aopalliance.intercept.MethodInterceptor;

import org.springframework.aop.framework.ProxyFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;

import org.springframework.stereotype.Component;

import java.math.BigDecimal;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;

import java.util.List;
import java.util.Locale;
import java.util.UUID;

@Component
public class QuizProgressSupportInterceptor
        implements BeanPostProcessor {

    private static final ZoneId INDIA_ZONE =
            ZoneId.of("Asia/Kolkata");

    private final ObjectProvider<JdbcTemplate>
            jdbcProvider;

    public QuizProgressSupportInterceptor(
            ObjectProvider<JdbcTemplate> jdbcProvider
    ) {

        this.jdbcProvider = jdbcProvider;
    }

    // ==========================================
    // PRESERVE EXISTING SMART SUPPORT SERVICE
    // ==========================================

    @Override
    public Object postProcessAfterInitialization(
            Object bean,
            String beanName
    ) {

        if (!(bean instanceof SmartSupportService)) {

            return bean;
        }

        ProxyFactory factory =
                new ProxyFactory(bean);

        factory.setProxyTargetClass(true);

        factory.addAdvice(
                (MethodInterceptor) invocation -> {

                    Object result =
                            invocation.proceed();

                    if (!(result instanceof
                            SmartSupportService.ChatResponse response)) {

                        return result;
                    }

                    if (!isQuizProgressResponse(response)) {

                        return response;
                    }

                    return correctQuizProgress(response);
                }
        );

        return factory.getProxy();
    }

    // ==========================================
    // IDENTIFY QUIZ PROGRESS RESPONSES
    // ==========================================

    private boolean isQuizProgressResponse(
            SmartSupportService.ChatResponse response
    ) {

        String answer =
                response.answer() == null

                        ? ""

                        : response.answer()
                            .toLowerCase(Locale.ROOT);

        String topic =
                String.valueOf(response.topic());

        return answer.startsWith(
                        "here is your quiz progress for today"
                )

                || (
                    "QUIZ_PROGRESS".equalsIgnoreCase(topic)

                    && answer.contains("levels completed")
                );
    }

    // ==========================================
    // CORRECT RESPONSE USING REAL QUIZ DATA
    // ==========================================

    private SmartSupportService.ChatResponse correctQuizProgress(
            SmartSupportService.ChatResponse response
    ) {

        UUID customerId =
                authenticatedCustomer();

        if (customerId == null) {

            return response;
        }

        String answer;

        try {

            List<QuizAttempt> attempts =
                    loadTodayAttempts(customerId);

            answer =
                    buildGroundedAnswer(attempts);

        } catch (DataAccessException exception) {

            answer =
                    "I couldn't verify your quiz results right now. "
                    + "Please check your Daily Challenges results "
                    + "or try asking me again shortly. "
                    + "I don't want to give you an incorrect "
                    + "score or coin balance.";
        }

        /*
         * Preserve all existing response metadata.
         * Only replace the incorrectly worded answer.
         */

        return new SmartSupportService.ChatResponse(

                answer,

                response.source(),

                response.topic(),

                response.orderId(),

                response.attemptId(),

                response.questionNumber(),

                response.toolsUsed(),

                Instant.now()
        );
    }

    // ==========================================
    // AUTHENTICATED CUSTOMER
    // ==========================================

    private UUID authenticatedCustomer() {

        Authentication authentication =
                SecurityContextHolder
                        .getContext()
                        .getAuthentication();

        if (authentication == null

                || !authentication.isAuthenticated()

                || !(authentication.getPrincipal()
                    instanceof Jwt jwt)) {

            return null;
        }

        if (!"CUSTOMER".equals(
                jwt.getClaimAsString("role")
        )) {

            return null;
        }

        try {

            return UUID.fromString(
                    jwt.getSubject()
            );

        } catch (IllegalArgumentException exception) {

            return null;
        }
    }

    // ==========================================
    // READ TODAY'S ACTUAL QUIZ ATTEMPTS
    // ==========================================

    private List<QuizAttempt> loadTodayAttempts(
            UUID customerId
    ) {

        LocalDate today =
                LocalDate.now(INDIA_ZONE);

        JdbcTemplate jdbc =
                jdbcProvider.getObject();

        return jdbc.query(
                """
                SELECT

                    q.difficulty,

                    CASE

                        WHEN a.status = 'OPEN'
                         AND a.expires_at <= NOW()

                        THEN 'EXPIRED'

                        ELSE a.status

                    END AS attempt_status,

                    a.score,

                    COALESCE(
                        a.reward_amount,
                        0
                    ) AS reward_amount

                FROM quiz_attempts a

                JOIN quiz_sets q
                    ON q.id = a.quiz_id

                WHERE a.customer_id = ?

                  AND a.reward_day = ?

                  AND q.quiz_version = 2

                ORDER BY CASE q.difficulty

                    WHEN 'EASY' THEN 1

                    WHEN 'MEDIUM' THEN 2

                    WHEN 'HARD' THEN 3

                    ELSE 4

                END
                """,

                (rs, rowNum) -> new QuizAttempt(

                        rs.getString(
                                "difficulty"
                        ),

                        rs.getString(
                                "attempt_status"
                        ),

                        rs.getObject(
                                "score",
                                Integer.class
                        ),

                        rs.getBigDecimal(
                                "reward_amount"
                        )
                ),

                customerId,

                today
        );
    }

    // ==========================================
    // HUMAN-FRIENDLY GROUNDED RESPONSE
    // ==========================================

    private String buildGroundedAnswer(
            List<QuizAttempt> attempts
    ) {

        int attempted =
                (int) attempts.stream()

                        .map(QuizAttempt::difficulty)

                        .distinct()

                        .count();

        long submitted =
                attempts.stream()

                        .filter(attempt ->
                                "SUBMITTED".equals(
                                        attempt.status()
                                )
                        )

                        .count();

        long rewarded =
                attempts.stream()

                        .filter(attempt ->
                                attempt.reward().signum() > 0
                        )

                        .count();

        long expired =
                attempts.stream()

                        .filter(attempt ->
                                "EXPIRED".equals(
                                        attempt.status()
                                )
                        )

                        .count();

        BigDecimal totalReward =
                attempts.stream()

                        .map(QuizAttempt::reward)

                        .reduce(
                                BigDecimal.ZERO,
                                BigDecimal::add
                        );

        StringBuilder answer =
                new StringBuilder();

        if (attempted == 3
                && totalReward.signum() == 0) {

            answer.append(
                    "I checked your quiz results for today. "
            );

            answer.append(
                    "You attempted all three levels, "
                    + "but didn't earn any Tomato Coins. "
            );

            answer.append(
                    "Don't worry — attempting the quizzes "
                    + "still gives you a chance to learn "
                    + "from your mistakes.\n\n"
            );

        } else if (attempted == 0) {

            answer.append(
                    "I checked your account, and I couldn't find "
                    + "any quiz attempts for today.\n\n"
            );

        } else if (totalReward.signum() > 0) {

            answer.append(
                    "Nice work! I checked your quiz results. "
                    + "You've earned "
                    + formatCoins(totalReward)
                    + " Tomato Coins today.\n\n"
            );

        } else {

            answer.append(
                    "I checked your quiz attempts for today. "
                    + "You haven't earned any coins yet.\n\n"
            );
        }

        answer.append("Today's quiz progress:\n\n");

        answer.append(
                "• Levels attempted: "
        ).append(
                attempted
        ).append("/3\n");

        answer.append(
                "• Levels submitted: "
        ).append(
                submitted
        ).append("/3\n");

        answer.append(
                "• Levels with rewards: "
        ).append(
                rewarded
        ).append("/3\n");

        answer.append(
                "• Coins earned: "
        ).append(
                formatCoins(totalReward)
        ).append(" TC\n");

        if (expired > 0) {

            answer.append(
                    "• Expired attempts: "
            ).append(
                    expired
            ).append("\n");
        }

        if (!attempts.isEmpty()) {

            answer.append(
                    "\nLevel-wise results:\n"
            );

            for (QuizAttempt attempt : attempts) {

                answer.append("\n• ")
                        .append(
                                formatDifficulty(
                                        attempt.difficulty()
                                )
                        )
                        .append(": ");

                if ("SUBMITTED".equals(
                        attempt.status()
                )) {

                    answer.append(
                            attempt.score() == null
                                    ? 0
                                    : attempt.score()
                    );

                    answer.append("/25 correct");

                    answer.append(", ");

                    answer.append(
                            formatCoins(attempt.reward())
                    );

                    answer.append(" TC earned");

                } else if ("EXPIRED".equals(
                        attempt.status()
                )) {

                    answer.append(
                            "Time expired"
                    );

                } else {

                    answer.append(
                            "Attempt in progress"
                    );
                }
            }

            answer.append("\n");
        }

        if (submitted > 0
                && totalReward.signum() == 0) {

            answer.append(
                    "\nSubmitting a quiz and earning coins "
                    + "are different. You can complete a quiz "
                    + "without getting any answers correct.\n\n"
            );

            answer.append(
                    "If you tell me which Easy, Medium or Hard "
                    + "question confused you, I'll explain it "
                    + "step by step using a simpler approach."
            );

        } else if (expired > 0) {

            answer.append(
                    "\nAn expired attempt is not the same "
                    + "as a submitted quiz. You can review "
                    + "your available quiz results in "
                    + "Daily Challenges."
            );

        } else {

            answer.append(
                    "\nYou can ask me to explain questions "
                    + "from your submitted quizzes."
            );
        }

        return answer.toString();
    }

    private String formatCoins(BigDecimal amount) {

        return amount.stripTrailingZeros()
                .toPlainString();
    }

    private String formatDifficulty(String difficulty) {

        if (difficulty == null
                || difficulty.isBlank()) {

            return "Unknown level";
        }

        String lower =
                difficulty.toLowerCase(Locale.ROOT);

        return Character.toUpperCase(
                lower.charAt(0)
        ) + lower.substring(1);
    }

    private record QuizAttempt(

            String difficulty,

            String status,

            Integer score,

            BigDecimal reward

    ) {
    }
}