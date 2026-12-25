package Tomato_live.rewards;

import Tomato_live.notification.NotificationService;
import Tomato_live.notification.NotificationType;
import Tomato_live.order.OrderAuthorizationService;
import Tomato_live.wallet.WalletRepository;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/rewards")
public class RewardController {

    private final WeeklyRewardService weeklyRewardService;

    private final CashbackService cashbackService;

    private final OrderAuthorizationService authorizationService;

    private final NotificationService notificationService;

    public RewardController(
            WeeklyRewardService weeklyRewardService,
            CashbackService cashbackService,
            OrderAuthorizationService authorizationService,
            NotificationService notificationService
    ) {
        this.weeklyRewardService = weeklyRewardService;
        this.cashbackService = cashbackService;
        this.authorizationService = authorizationService;
        this.notificationService = notificationService;
    }

    // =====================================================
    // WEEKLY REWARD PROGRESS
    // =====================================================

    @GetMapping("/weekly")
    public WeeklyRewardService.WeeklyRewardProgress
    getWeeklyProgress(
            @AuthenticationPrincipal Jwt jwt
    ) {

        UUID customerId =
                authorizationService.requireCustomer(jwt);

        return weeklyRewardService.getProgress(customerId);
    }

    // =====================================================
    // CLAIM WEEKLY REWARD
    // =====================================================

    @PostMapping("/weekly/claim")
    @Transactional
    public WalletRepository.WalletTransaction claimWeeklyReward(
            @AuthenticationPrincipal Jwt jwt
    ) {

        UUID customerId =
                authorizationService.requireCustomer(jwt);

        WalletRepository.WalletTransaction transaction =
                weeklyRewardService.claimReward(customerId);

        notificationService.createNotification(
                customerId,
                NotificationType.WEEKLY_REWARD_CREDITED,
                "Weekly reward received",
                "Congratulations! "
                        + transaction.amount().toPlainString()
                        + " Tomato Coins have been credited to your wallet.",
                null,
                "wallet:weekly:" + transaction.referenceKey()
        );

        return transaction;
    }

    // =====================================================
    // CASHBACK STATUS
    // =====================================================

    @GetMapping("/cashback/{orderId}")
    public CashbackService.CashbackResponse getCashback(
            @PathVariable UUID orderId,
            @AuthenticationPrincipal Jwt jwt
    ) {

        UUID customerId =
                authorizationService.requireCustomer(jwt);

        return cashbackService.getCashbackStatus(
                customerId,
                orderId
        );
    }
}