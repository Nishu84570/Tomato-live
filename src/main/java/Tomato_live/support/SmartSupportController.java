package Tomato_live.support;

import Tomato_live.order.OrderAuthorizationService;

import jakarta.validation.Valid;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import org.springframework.http.HttpStatus;

import org.springframework.security.access.prepost.PreAuthorize;

import org.springframework.security.core.annotation.AuthenticationPrincipal;

import org.springframework.security.oauth2.jwt.Jwt;

import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

@RestController
public class SmartSupportController {

    private final SmartIntentRouter intentRouter;

    private final SmartSupportMemory memory;

    private final SmartChatHistoryService chatHistory;

    private final OrderAuthorizationService authorization;


    public SmartSupportController(

            SmartIntentRouter intentRouter,

            SmartSupportMemory memory,

            SmartChatHistoryService chatHistory,

            OrderAuthorizationService authorization

    ) {

        this.intentRouter = intentRouter;

        this.memory = memory;

        this.chatHistory = chatHistory;

        this.authorization = authorization;
    }


    // ==========================================
    // PERSISTENT AI CONVERSATION
    // ==========================================

    @PostMapping(

            value = "/api/support/ask",

            params = "mode=chat"
    )

    @PreAuthorize("hasRole('CUSTOMER')")
    public Object chat(

            @Valid

            @RequestBody

            StoredChatRequest request,

            @AuthenticationPrincipal Jwt jwt

    ) {

        UUID customerId =

                authorization.requireCustomer(jwt);


        var profile = memory.learn(

                customerId,

                request.question()
        );


        // Preserve compatibility with the previous
        // advanced chat request format.

        if (request.conversationId() == null) {

            var legacyRequest =

                    new SmartSupportService.ChatRequest(

                            request.question(),

                            request.history(),

                            request.topic(),

                            request.orderId(),

                            request.attemptId(),

                            request.questionNumber()
                    );


            return intentRouter.route(

                    legacyRequest,

                    jwt,

                    customerId,

                    profile
            );
        }


        // Load context from the authenticated customer's
        // actual saved conversation instead of trusting
        // client-supplied conversation history.

        var turn = chatHistory.begin(

                customerId,

                request.conversationId(),

                request.question().strip()
        );


        try {

            var answer = intentRouter.route(

                    turn.request(),

                    jwt,

                    customerId,

                    profile
            );


            return chatHistory.finish(

                    customerId,

                    turn,

                    answer
            );


        } catch (RuntimeException exception) {

            chatHistory.release(

                    customerId,

                    turn
            );


            throw exception;
        }
    }


    // ==========================================
    // CHAT HISTORY MANAGEMENT
    // ==========================================

    @PostMapping(

            value = "/api/support/ask",

            params = "mode=history"
    )

    @PreAuthorize("hasRole('CUSTOMER')")
    public Object history(

            @Valid

            @RequestBody

            HistoryRequest request,

            @AuthenticationPrincipal Jwt jwt

    ) {

        UUID customerId =

                authorization.requireCustomer(jwt);


        String action = request.action()

                .strip()

                .toUpperCase(Locale.ROOT);


        return switch (action) {

            case "CREATE" ->

                    chatHistory.create(

                            customerId,

                            request.title()
                    );


            case "LIST" ->

                    chatHistory.list(

                            customerId,

                            request.page() == null

                                    ? 0

                                    : request.page()
                    );


            case "LOAD" ->

                    chatHistory.load(

                            customerId,

                            requireConversationId(request),

                            request.beforeId()
                    );


            case "DELETE" -> {

                chatHistory.delete(

                        customerId,

                        requireConversationId(request)
                );


                yield Map.of(

                        "deleted",

                        true
                );
            }


            default ->

                    throw new ResponseStatusException(

                            HttpStatus.BAD_REQUEST,

                            "Unsupported chat history action"
                    );
        };
    }


    private UUID requireConversationId(

            HistoryRequest request

    ) {

        if (request.conversationId() == null) {

            throw new ResponseStatusException(

                    HttpStatus.BAD_REQUEST,

                    "Conversation ID is required"
            );
        }


        return request.conversationId();
    }


    // ==========================================
    // REQUEST RECORDS
    // ==========================================

    public record StoredChatRequest(

            @NotBlank
            @Size(max = 2000)
            String question,

            UUID conversationId,

            @Valid
            @Size(max = 12)
            List<SmartSupportService.ChatTurn> history,

            @Size(max = 30)
            String topic,

            UUID orderId,

            UUID attemptId,

            Integer questionNumber

    ) {
    }


    public record HistoryRequest(

            @NotBlank
            @Size(max = 20)
            String action,

            UUID conversationId,

            @Size(max = 2000)
            String title,

            Integer page,

            Long beforeId

    ) {
    }
}