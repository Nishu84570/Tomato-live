package Tomato_live.rewards;

import Tomato_live.order.OrderAuthorizationService;
import Tomato_live.rewards.dto.SubmitQuizRequest;

import jakarta.validation.Valid;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/rewards/quiz")
public class QuizReviewController {

    private final QuizReviewService reviewService;

    private final OrderAuthorizationService authorizationService;

    public QuizReviewController(
            QuizReviewService reviewService,
            OrderAuthorizationService authorizationService
    ) {
        this.reviewService = reviewService;
        this.authorizationService = authorizationService;
    }

    // =====================================================
    // DAILY CHALLENGE DASHBOARD
    // =====================================================

    @GetMapping("/review-dashboard")
    public QuizReviewService.DashboardResponse getDashboard(
            @AuthenticationPrincipal Jwt jwt
    ) {

        UUID customerId =
                authorizationService.requireCustomer(jwt);

        return reviewService.getDashboard(customerId);
    }

    // =====================================================
    // SUBMIT AND SAVE ANSWER REVIEW
    // =====================================================

    @PostMapping("/{attemptId}/submit-reviewed")
    public QuizService.QuizResult submitReviewedQuiz(
            @PathVariable UUID attemptId,
            @Valid @RequestBody SubmitQuizRequest request,
            @AuthenticationPrincipal Jwt jwt
    ) {

        UUID customerId =
                authorizationService.requireCustomer(jwt);

        return reviewService.submitWithReview(
                customerId,
                attemptId,
                request.answers()
        );
    }

    // =====================================================
    // GET SUBMITTED ATTEMPT REVIEW
    // =====================================================

    @GetMapping("/{attemptId}/review")
    public QuizReviewService.QuizReviewResponse getReview(
            @PathVariable UUID attemptId,
            @AuthenticationPrincipal Jwt jwt
    ) {

        UUID customerId =
                authorizationService.requireCustomer(jwt);

        return reviewService.getReview(
                customerId,
                attemptId
        );
    }
}