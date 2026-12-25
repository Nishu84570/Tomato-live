package Tomato_live.wallet;

import Tomato_live.notification.NotificationService;
import Tomato_live.notification.NotificationType;
import Tomato_live.order.OrderAuthorizationService;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.UUID;

@RestController
@RequestMapping("/api/wallet")
public class WalletController {

    private static final ZoneId REWARD_ZONE =
            ZoneId.of("Asia/Kolkata");

    private final WalletService walletService;

    private final WalletRepository walletRepository;

    private final NotificationService notificationService;

    private final OrderAuthorizationService authorizationService;

    public WalletController(
            WalletService walletService,
            WalletRepository walletRepository,
            NotificationService notificationService,
            OrderAuthorizationService authorizationService
    ) {
        this.walletService = walletService;
        this.walletRepository = walletRepository;
        this.notificationService = notificationService;
        this.authorizationService = authorizationService;
    }

    // =====================================================
    // GET WALLET
    // =====================================================

    @GetMapping
    public WalletService.WalletResponse getWallet(
            @AuthenticationPrincipal Jwt jwt
    ) {
        UUID customerId =
                authorizationService.requireCustomer(jwt);

        return walletService.getWallet(customerId);
    }

    // =====================================================
    // DAILY REWARD STATUS
    // =====================================================

    @GetMapping("/daily-check-in")
    @Transactional(readOnly = true)
    public DailyRewardResponse getDailyRewardStatus(
            @AuthenticationPrincipal Jwt jwt
    ) {
        UUID customerId =
                authorizationService.requireCustomer(jwt);

        LocalDate today =
                LocalDate.now(REWARD_ZONE);

        boolean claimed = walletRepository.findTransaction(
                customerId,
                WalletTransactionReason.DAILY_CHECK_IN,
                today.toString()
        ).isPresent();

        return new DailyRewardResponse(
                today,
                25,
                claimed
        );
    }

    // =====================================================
    // CLAIM DAILY REWARD
    // =====================================================

    @PostMapping("/daily-check-in")
    @Transactional
    public WalletRepository.WalletTransaction claimDailyReward(
            @AuthenticationPrincipal Jwt jwt
    ) {
        UUID customerId =
                authorizationService.requireCustomer(jwt);

        WalletRepository.WalletTransaction transaction =
                walletService.claimDailyCheckIn(customerId);

        notificationService.createNotification(
                customerId,
                NotificationType.DAILY_CHECK_IN_REWARD,
                "Daily reward received",
                transaction.amount().toPlainString()
                        + " Tomato Coins have been credited to your wallet.",
                null,
                "wallet:daily:" + transaction.referenceKey()
        );

        return transaction;
    }

    // =====================================================
    // TRANSACTION HISTORY
    // =====================================================

    @GetMapping("/transactions")
    public WalletService.TransactionPage getTransactionHistory(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @AuthenticationPrincipal Jwt jwt
    ) {
        UUID customerId =
                authorizationService.requireCustomer(jwt);

        return walletService.getTransactionHistory(
                customerId,
                page,
                size
        );
    }

    // =====================================================
    // RESPONSE
    // =====================================================

    public record DailyRewardResponse(
            LocalDate day,
            int rewardAmount,
            boolean claimed
    ) {
    }
}