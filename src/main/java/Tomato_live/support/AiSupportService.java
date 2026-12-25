package Tomato_live.support;

import Tomato_live.ai.AiProviderClient;

import Tomato_live.order.OrderService;
import Tomato_live.order.OrderStatus;

import Tomato_live.support.dto.SupportAskRequest;
import Tomato_live.support.dto.SupportAskResponse;

import org.springframework.http.HttpStatus;

import org.springframework.security.oauth2.jwt.Jwt;

import org.springframework.stereotype.Service;

import org.springframework.web.server.ResponseStatusException;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;


@Service
public class AiSupportService {

    private final AiProviderClient aiProviderClient;

    private final SupportToolRegistry toolRegistry;

    private final OrderSupportTools orderSupportTools;

    private final OrderService orderService;


    public AiSupportService(

            AiProviderClient aiProviderClient,

            SupportToolRegistry toolRegistry,

            OrderSupportTools orderSupportTools,

            OrderService orderService

    ) {

        this.aiProviderClient = aiProviderClient;

        this.toolRegistry = toolRegistry;

        this.orderSupportTools = orderSupportTools;

        this.orderService = orderService;
    }


    // =====================================================
    // PROCESS CUSTOMER SUPPORT QUESTION
    // =====================================================

    public SupportAskResponse ask(

            SupportAskRequest request,

            Jwt jwt

    ) {

        if (request.question() == null

                || request.question().isBlank()

                || request.question().length() > 2000) {

            throw new ResponseStatusException(

                    HttpStatus.BAD_REQUEST,

                    "Provide a valid support question"
            );
        }


        // Resolve order from request or natural language.

        UUID requestedOrderId = extractOrderId(request);


        boolean automaticOrderSelection =

                requestedOrderId == null;


        UUID orderId = orderSupportTools.resolveOrderId(

                requestedOrderId,

                jwt
        );


        // Verify order ownership before external AI call.

        orderService.getOrder(orderId, jwt);


        // Ask the actual AI model to choose functions.

        List<String> selectedTools =

                aiProviderClient.selectTools(

                        request.question(),

                        toolRegistry.availableTools()
                );


        boolean aiUsed = !selectedTools.isEmpty();


        // AI failure fallback.

        if (selectedTools.isEmpty()) {

            selectedTools = selectFallbackTools(

                    request.question()
            );
        }


        Set<String> toolsUsed =

                new LinkedHashSet<>();


        // Execute model-selected read-only functions.

        for (String toolName : selectedTools) {

            if (SupportToolRegistry.CLASSIFY_ORDER_DELAY

                    .equals(toolName)) {

                // Execute classification last so final
                // answer uses the latest classification.

                continue;
            }


            toolRegistry.execute(

                    toolName,

                    orderId,

                    jwt
            );


            toolsUsed.add(toolName);
        }


        // Always obtain a grounded assessment for the answer.

        SupportToolRegistry.ToolResult finalResult =

                toolRegistry.execute(

                        SupportToolRegistry.CLASSIFY_ORDER_DELAY,

                        orderId,

                        jwt
                );


        toolsUsed.add(

                SupportToolRegistry.CLASSIFY_ORDER_DELAY
        );


        OrderSupportTools.OrderFacts facts =

                finalResult.facts();


        DelayClassificationService.DelayAssessment delay =

                finalResult.delay();


        String answer = buildGroundedAnswer(

                facts,

                delay,

                automaticOrderSelection
        );


        return new SupportAskResponse(

                answer,

                facts.orderId(),

                facts.status(),

                facts.paymentStatus(),

                facts.etaMinutes(),

                delay.reason(),

                delay.delayDetected(),

                delay.evidence(),

                List.copyOf(toolsUsed),

                aiUsed

                        ? "GEMINI_TOOL_CALL"

                        : "DETERMINISTIC_FALLBACK",

                facts.observedAt()
        );
    }


    // =====================================================
    // EXTRACT ORDER ID FROM NATURAL LANGUAGE
    // =====================================================

    private UUID extractOrderId(

            SupportAskRequest request

    ) {

        if (request.orderId() != null) {

            return request.orderId();
        }


        var matcher = SupportPrompt.UUID_PATTERN

                .matcher(request.question());


        if (matcher.find()) {

            return UUID.fromString(

                    matcher.group()
            );
        }


        return null;
    }


    // =====================================================
    // FALLBACK TOOL SELECTION
    // =====================================================

    private List<String> selectFallbackTools(

            String question

    ) {

        String normalized = question

                .toLowerCase(Locale.ROOT);


        if (containsAny(

                normalized,

                "late",

                "delay",

                "taking long",

                "stuck",

                "why",

                "kyu",

                "kyun",

                "der",

                "देरी",

                "क्यों"

        )) {

            return List.of(

                    SupportToolRegistry.CLASSIFY_ORDER_DELAY
            );
        }


        if (containsAny(

                normalized,

                "eta",

                "how long",

                "when",

                "arrival",

                "kitna time",

                "kab",

                "कब",

                "समय"

        )) {

            return List.of(

                    SupportToolRegistry.GET_DELIVERY_ETA
            );
        }


        return List.of(

                SupportToolRegistry.GET_ORDER_STATUS
        );
    }


    private boolean containsAny(

            String text,

            String... keywords

    ) {

        for (String keyword : keywords) {

            if (text.contains(keyword)) {

                return true;
            }
        }


        return false;
    }


    // =====================================================
    // BUILD VERIFIED CUSTOMER RESPONSE
    // =====================================================

    private String buildGroundedAnswer(

            OrderSupportTools.OrderFacts facts,

            DelayClassificationService.DelayAssessment delay,

            boolean automaticOrderSelection

    ) {

        StringBuilder answer = new StringBuilder();


        if (automaticOrderSelection) {

            answer.append(

                    "I checked your latest active or most recent visible order. "
            );
        }


        answer.append(

                "Your order status is "
        );


        answer.append(

                facts.status().name()
        );


        answer.append(". ");


        answer.append(

                "Payment status: "
        );


        answer.append(

                facts.paymentStatus().name()
        );


        answer.append(". ");


        // Actual evidence, not LLM-generated facts.

        answer.append(delay.evidence());


        if (facts.status() == OrderStatus.DELIVERED) {

            return answer.toString();
        }


        if (facts.status() == OrderStatus.CANCELLED) {

            return answer.toString();
        }


        // Append ETA only if available.

        if (facts.etaMinutes() != null

                && facts.etaMinutes() >= 0) {

            answer.append(

                    " The current estimated delivery time is approximately "
            );


            answer.append(facts.etaMinutes());


            answer.append(

                    " minutes. This estimate may change."
            );

        } else {

            answer.append(

                    " A reliable delivery ETA is not currently available."
            );
        }


        return answer.toString();
    }
}