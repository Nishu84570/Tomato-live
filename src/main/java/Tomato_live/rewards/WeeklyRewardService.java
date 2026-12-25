package Tomato_live.rewards;

import Tomato_live.wallet.WalletRepository;
import Tomato_live.wallet.WalletService;
import Tomato_live.wallet.WalletTransactionReason;

import org.springframework.http.HttpStatus;

import org.springframework.jdbc.core.JdbcTemplate;

import org.springframework.stereotype.Service;

import org.springframework.transaction.annotation.Transactional;

import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.ZoneId;

import java.time.temporal.TemporalAdjusters;

import java.util.UUID;


@Service
public class WeeklyRewardService {

    private static final int REQUIRED_PASSED_QUIZZES = 5;


    private static final BigDecimal WEEKLY_REWARD =

            new BigDecimal("300.00");


    private static final ZoneId REWARD_ZONE =

            ZoneId.of("Asia/Kolkata");


    private final JdbcTemplate jdbc;

    private final WalletService walletService;

    private final WalletRepository walletRepository;

    private final QuizRepository quizRepository;


    public WeeklyRewardService(

            JdbcTemplate jdbc,

            WalletService walletService,

            WalletRepository walletRepository,

            QuizRepository quizRepository

    ) {

        this.jdbc = jdbc;

        this.walletService = walletService;

        this.walletRepository = walletRepository;

        this.quizRepository = quizRepository;
    }


    // =====================================================
    // GET WEEKLY CHALLENGE PROGRESS
    // =====================================================

    @Transactional(readOnly = true)
    public WeeklyRewardProgress getProgress(

            UUID customerId

    ) {

        requireActiveCustomer(customerId);


        WeekPeriod week = currentWeek();


        int passedQuizzes = countPassedQuizzes(

                customerId,

                week
        );


        boolean claimed = walletRepository

                .findTransaction(

                        customerId,

                        WalletTransactionReason.WEEKLY_CHALLENGE,

                        referenceKey(week)
                )

                .isPresent();


        boolean challengeCompleted =

                passedQuizzes >= REQUIRED_PASSED_QUIZZES;


        return new WeeklyRewardProgress(

                week.start(),

                week.endExclusive().minusDays(1),

                passedQuizzes,

                REQUIRED_PASSED_QUIZZES,

                WEEKLY_REWARD,

                challengeCompleted,

                claimed,

                challengeCompleted && !claimed
        );
    }


    // =====================================================
    // CLAIM WEEKLY REWARD
    // =====================================================

    @Transactional
    public WalletRepository.WalletTransaction
    claimReward(UUID customerId) {

        requireActiveCustomer(customerId);


        WeekPeriod week = currentWeek();


        int passedQuizzes = countPassedQuizzes(

                customerId,

                week
        );


        if (passedQuizzes < REQUIRED_PASSED_QUIZZES) {

            throw new ResponseStatusException(

                    HttpStatus.CONFLICT,

                    "Pass at least five daily quizzes this week"
            );
        }


        // WalletService provides idempotent reward credit.

        return walletService.credit(

                customerId,

                WEEKLY_REWARD,

                WalletTransactionReason.WEEKLY_CHALLENGE,

                referenceKey(week)
        );
    }


    // =====================================================
    // COUNT VERIFIED PASSED QUIZZES
    // =====================================================

    private int countPassedQuizzes(

            UUID customerId,

            WeekPeriod week

    ) {

        Integer count = jdbc.queryForObject(

                """
                SELECT COUNT(*)

                FROM quiz_attempts

                WHERE customer_id = ?

                  AND reward_day >= ?

                  AND reward_day < ?

                  AND status = 'SUBMITTED'

                  AND score >= 4
                """,

                Integer.class,

                customerId,

                week.start(),

                week.endExclusive()
        );


        return count == null

                ? 0

                : count;
    }


    // =====================================================
    // CURRENT WEEK (MONDAY TO SUNDAY)
    // =====================================================

    private WeekPeriod currentWeek() {

        LocalDate today = LocalDate.now(REWARD_ZONE);


        LocalDate monday = today.with(

                TemporalAdjusters.previousOrSame(

                        DayOfWeek.MONDAY
                )
        );


        return new WeekPeriod(

                monday,

                monday.plusDays(7)
        );
    }


    // =====================================================
    // GENERATE UNIQUE WEEKLY REFERENCE
    // =====================================================

    private String referenceKey(WeekPeriod week) {

        return "WEEK:" + week.start();
    }


    // =====================================================
    // ACCOUNT VALIDATION
    // =====================================================

    private void requireActiveCustomer(UUID customerId) {

        if (!quizRepository.isActiveCustomer(customerId)) {

            throw new ResponseStatusException(

                    HttpStatus.FORBIDDEN,

                    "Customer account is unavailable"
            );
        }
    }


    // =====================================================
    // INTERNAL WEEK PERIOD
    // =====================================================

    private record WeekPeriod(

            LocalDate start,

            LocalDate endExclusive

    ) {
    }


    // =====================================================
    // WEEKLY CHALLENGE RESPONSE
    // =====================================================

    public record WeeklyRewardProgress(

            LocalDate weekStart,

            LocalDate weekEnd,

            int passedQuizzes,

            int requiredPassedQuizzes,

            BigDecimal rewardAmount,

            boolean completed,

            boolean claimed,

            boolean eligibleToClaim

    ) {
    }
}