package Tomato_live.rewards;

import Tomato_live.order.OrderAuthorizationService;

import Tomato_live.rewards.dto.StartQuizRequest;
import Tomato_live.rewards.dto.SubmitQuizRequest;

import jakarta.validation.Valid;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;

import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/rewards/quiz")
public class QuizController {

    private final QuizService quizService;

    private final OrderAuthorizationService authorizationService;

    public QuizController(
            QuizService quizService,
            OrderAuthorizationService authorizationService
    ) {

        this.quizService = quizService;

        this.authorizationService = authorizationService;
    }


    // =============================================
    // START OR RESUME A QUIZ LEVEL
    // =============================================

    @PostMapping("/start")
    public QuizService.QuizAttemptResponse startQuiz(

            @Valid
            @RequestBody StartQuizRequest request,

            @AuthenticationPrincipal Jwt jwt

    ) {

        UUID customerId =
                authorizationService.requireCustomer(jwt);

        return quizService.startQuiz(
                customerId,
                request.difficulty()
        );
    }


    // =============================================
    // GET TODAY'S SELECTED OR MOST RECENT QUIZ
    // =============================================

    @GetMapping("/today")
    public QuizService.QuizAttemptResponse getTodayQuiz(

            @RequestParam(
                    name = "difficulty",
                    required = false
            )
            QuizDifficulty difficulty,

            @AuthenticationPrincipal Jwt jwt

    ) {

        UUID customerId =
                authorizationService.requireCustomer(jwt);

        if (difficulty == null) {

            return quizService.getTodayQuiz(
                    customerId
            );
        }

        return quizService.getTodayQuiz(
                customerId,
                difficulty
        );
    }


    // =============================================
    // GET ALL THREE DAILY ATTEMPT STATUSES
    // =============================================

    @GetMapping("/today/all")
    public List<QuizService.QuizAttemptResponse>
    getTodayQuizzes(

            @AuthenticationPrincipal Jwt jwt

    ) {

        UUID customerId =
                authorizationService.requireCustomer(jwt);

        return quizService.getTodayQuizzes(
                customerId
        );
    }


    // =============================================
    // SUBMIT ANSWERS
    // =============================================

    @PostMapping("/{attemptId}/submit")
    public QuizService.QuizResult submitQuiz(

            @PathVariable UUID attemptId,

            @Valid
            @RequestBody SubmitQuizRequest request,

            @AuthenticationPrincipal Jwt jwt

    ) {

        UUID customerId =
                authorizationService.requireCustomer(jwt);

        return quizService.submitQuiz(
                customerId,
                attemptId,
                request.answers()
        );
    }
}