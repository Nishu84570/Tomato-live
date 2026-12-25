package Tomato_live.support;

import org.springframework.http.HttpStatus;

import org.springframework.security.oauth2.jwt.Jwt;

import org.springframework.stereotype.Component;

import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.UUID;


@Component
public class SupportToolRegistry {

    public static final String GET_ORDER_STATUS =

            "get_order_status";


    public static final String GET_DELIVERY_ETA =

            "get_delivery_eta";


    public static final String CLASSIFY_ORDER_DELAY =

            "classify_order_delay";


    private final OrderSupportTools orderSupportTools;

    private final DelayClassificationService
            delayClassificationService;


    public SupportToolRegistry(

            OrderSupportTools orderSupportTools,

            DelayClassificationService
                    delayClassificationService

    ) {

        this.orderSupportTools = orderSupportTools;

        this.delayClassificationService =
                delayClassificationService;
    }


    // =====================================================
    // AVAILABLE AI TOOLS
    // =====================================================

    public List<ToolDefinition> availableTools() {

        return List.of(

                new ToolDefinition(

                        GET_ORDER_STATUS,

                        "Retrieve the authenticated customer's actual order status, payment status and rider assignment."
                ),

                new ToolDefinition(

                        GET_DELIVERY_ETA,

                        "Retrieve the latest estimated arrival time and rider connectivity information."
                ),

                new ToolDefinition(

                        CLASSIFY_ORDER_DELAY,

                        "Classify observed order delays using actual lifecycle timestamps and rider connectivity."
                )
        );
    }


    // =====================================================
    // EXECUTE AUTHORIZED TOOL
    // =====================================================

    public ToolResult execute(

            String toolName,

            UUID orderId,

            Jwt jwt

    ) {

        if (toolName == null || toolName.isBlank()) {

            throw badRequest("Tool name is required");
        }


        return switch (toolName) {

            case GET_ORDER_STATUS ->

                    getOrderStatus(orderId, jwt);


            case GET_DELIVERY_ETA ->

                    getDeliveryEta(orderId, jwt);


            case CLASSIFY_ORDER_DELAY ->

                    classifyOrderDelay(orderId, jwt);


            default -> throw badRequest(

                    "Unsupported AI tool"
            );
        };
    }


    // =====================================================
    // ORDER STATUS TOOL
    // =====================================================

    private ToolResult getOrderStatus(

            UUID orderId,

            Jwt jwt

    ) {

        OrderSupportTools.OrderFacts facts =

                orderSupportTools.getOrderFacts(

                        orderId,

                        jwt
                );


        return new ToolResult(

                GET_ORDER_STATUS,

                facts,

                null
        );
    }


    // =====================================================
    // DELIVERY ETA TOOL
    // =====================================================

    private ToolResult getDeliveryEta(

            UUID orderId,

            Jwt jwt

    ) {

        OrderSupportTools.OrderFacts facts =

                orderSupportTools.getOrderFacts(

                        orderId,

                        jwt
                );


        return new ToolResult(

                GET_DELIVERY_ETA,

                facts,

                null
        );
    }


    // =====================================================
    // DELAY CLASSIFICATION TOOL
    // =====================================================

    private ToolResult classifyOrderDelay(

            UUID orderId,

            Jwt jwt

    ) {

        OrderSupportTools.OrderFacts facts =

                orderSupportTools.getOrderFacts(

                        orderId,

                        jwt
                );


        DelayClassificationService.DelayAssessment assessment =

                delayClassificationService.classify(facts);


        return new ToolResult(

                CLASSIFY_ORDER_DELAY,

                facts,

                assessment
        );
    }


    private ResponseStatusException badRequest(

            String message

    ) {

        return new ResponseStatusException(

                HttpStatus.BAD_REQUEST,

                message
        );
    }


    // =====================================================
    // TOOL DEFINITION
    // =====================================================

    public record ToolDefinition(

            String name,

            String description

    ) {
    }


    // =====================================================
    // TOOL EXECUTION RESULT
    // =====================================================

    public record ToolResult(

            String toolName,

            OrderSupportTools.OrderFacts facts,

            DelayClassificationService.DelayAssessment delay

    ) {
    }
}