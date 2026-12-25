package Tomato_live.support;

import Tomato_live.ai.AiProviderClient;

import Tomato_live.order.OrderService;
import Tomato_live.order.OrderStatus;
import Tomato_live.order.PaymentStatus;

import Tomato_live.support.dto.SupportAskRequest;
import Tomato_live.support.dto.SupportAskResponse;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import org.mockito.Mock;
import org.mockito.InjectMocks;
import org.mockito.junit.jupiter.MockitoExtension;

import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AiSupportServiceTest {

    @Mock
    private AiProviderClient aiProviderClient;

    @Mock
    private SupportToolRegistry toolRegistry;

    @Mock
    private OrderSupportTools orderSupportTools;

    @Mock
    private OrderService orderService;

    @Mock
    private Jwt jwt;

    @InjectMocks
    private AiSupportService service;

    private final UUID orderId = UUID.randomUUID();

    // ==========================================
    // QUESTION VALIDATION TESTS
    // ==========================================

    @Test
    void shouldRejectNullQuestion() {

        assertBadRequest(
                new SupportAskRequest(null, orderId)
        );

        verifyNoExternalInteractions();
    }

    @Test
    void shouldRejectEmptyQuestion() {

        assertBadRequest(
                new SupportAskRequest("", orderId)
        );

        verifyNoExternalInteractions();
    }

    @Test
    void shouldRejectWhitespaceQuestion() {

        assertBadRequest(
                new SupportAskRequest("   ", orderId)
        );

        verifyNoExternalInteractions();
    }

    @Test
    void shouldRejectExcessivelyLongQuestion() {

        assertBadRequest(
                new SupportAskRequest(
                        "a".repeat(2001),
                        orderId
                )
        );

        verifyNoExternalInteractions();
    }

    // ==========================================
    // AUTHORIZATION TESTS
    // ==========================================

    @Test
    void shouldVerifyOrderOwnershipBeforeCallingAI() {

        SupportAskRequest request =
                new SupportAskRequest(
                        "Where is my order?",
                        orderId
                );

        when(orderSupportTools.resolveOrderId(
                orderId,
                jwt
        )).thenReturn(orderId);

        when(orderService.getOrder(orderId, jwt))
                .thenThrow(new ResponseStatusException(
                        HttpStatus.FORBIDDEN,
                        "Access denied"
                ));

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> service.ask(request, jwt)
        );

        assertEquals(
                HttpStatus.FORBIDDEN,
                exception.getStatusCode()
        );

        verifyNoInteractions(
                aiProviderClient,
                toolRegistry
        );
    }

    @Test
    void shouldNotCallAIWhenOrderDoesNotExist() {

        SupportAskRequest request =
                new SupportAskRequest(
                        "Where is my order?",
                        orderId
                );

        when(orderSupportTools.resolveOrderId(
                orderId,
                jwt
        )).thenReturn(orderId);

        when(orderService.getOrder(orderId, jwt))
                .thenThrow(new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Order not found"
                ));

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> service.ask(request, jwt)
        );

        assertEquals(
                HttpStatus.NOT_FOUND,
                exception.getStatusCode()
        );

        verifyNoInteractions(
                aiProviderClient,
                toolRegistry
        );
    }

    // ==========================================
    // AI TOOL CALLING TEST
    // ==========================================

    @Test
    void shouldReturnActualOrderStatusFromTools() {

        String question = "Where is my order?";

        SupportAskRequest request =
                new SupportAskRequest(
                        question,
                        orderId
                );

        when(orderSupportTools.resolveOrderId(
                orderId,
                jwt
        )).thenReturn(orderId);

        when(toolRegistry.availableTools())
                .thenReturn(List.of());

        when(aiProviderClient.selectTools(
                question,
                List.of()
        )).thenReturn(List.of(
                SupportToolRegistry.GET_ORDER_STATUS
        ));

        OrderSupportTools.OrderFacts facts =
                createDeliveredOrderFacts();

        // Mock the AI-selected order status tool.

        when(toolRegistry.execute(
                SupportToolRegistry.GET_ORDER_STATUS,
                orderId,
                jwt
        )).thenReturn(
                new SupportToolRegistry.ToolResult(
                        SupportToolRegistry.GET_ORDER_STATUS,
                        facts,
                        null
                )
        );

        // Mock the mandatory delay classification tool.

        mockDeliveredDelayAssessment(facts);

        SupportAskResponse response =
                service.ask(request, jwt);

        assertEquals(
                orderId,
                response.orderId()
        );

        assertEquals(
                OrderStatus.DELIVERED,
                response.status()
        );

        assertEquals(
                PaymentStatus.SUCCEEDED,
                response.paymentStatus()
        );

        assertEquals(
                DelayReason.DELIVERED,
                response.delayReason()
        );

        assertFalse(response.delayDetected());

        assertEquals(
                "GEMINI_TOOL_CALL",
                response.source()
        );

        assertTrue(
                response.toolsUsed().contains(
                        SupportToolRegistry.GET_ORDER_STATUS
                )
        );

        assertTrue(
                response.toolsUsed().contains(
                        SupportToolRegistry.CLASSIFY_ORDER_DELAY
                )
        );

        // Verify actual tool execution order.

        var toolExecutionOrder = inOrder(toolRegistry);

        toolExecutionOrder.verify(toolRegistry).execute(
                SupportToolRegistry.GET_ORDER_STATUS,
                orderId,
                jwt
        );

        toolExecutionOrder.verify(toolRegistry).execute(
                SupportToolRegistry.CLASSIFY_ORDER_DELAY,
                orderId,
                jwt
        );

        // Verify authorization happens before AI call.

        var ordered = inOrder(
                orderService,
                aiProviderClient
        );

        ordered.verify(orderService)
                .getOrder(orderId, jwt);

        ordered.verify(aiProviderClient)
                .selectTools(question, List.of());
    }

    // ==========================================
    // DETERMINISTIC FALLBACK TEST
    // ==========================================

    @Test
    void shouldUseGroundedFallbackWhenAIIsUnavailable() {

        String question = "Where is my order?";

        SupportAskRequest request =
                new SupportAskRequest(
                        question,
                        orderId
                );

        when(orderSupportTools.resolveOrderId(
                orderId,
                jwt
        )).thenReturn(orderId);

        when(toolRegistry.availableTools())
                .thenReturn(List.of());

        when(aiProviderClient.selectTools(
                question,
                List.of()
        )).thenReturn(List.of());

        OrderSupportTools.OrderFacts facts =
                createDeliveredOrderFacts();

        mockDeliveredDelayAssessment(facts);

        SupportAskResponse response =
                service.ask(request, jwt);

        assertEquals(
                "DETERMINISTIC_FALLBACK",
                response.source()
        );

        assertEquals(
                OrderStatus.DELIVERED,
                response.status()
        );

        assertFalse(response.delayDetected());

        assertNotNull(response.answer());

        assertFalse(response.answer().isBlank());

        verify(toolRegistry).execute(
                SupportToolRegistry.CLASSIFY_ORDER_DELAY,
                orderId,
                jwt
        );
    }

    // ==========================================
    // DELAY CLASSIFICATION TEST
    // ==========================================

    @Test
    void shouldReturnActualDelayClassification() {

        String question = "Why is my order late?";

        Instant now = Instant.now();

        SupportAskRequest request =
                new SupportAskRequest(
                        question,
                        orderId
                );

        when(orderSupportTools.resolveOrderId(
                orderId,
                jwt
        )).thenReturn(orderId);

        when(toolRegistry.availableTools())
                .thenReturn(List.of());

        when(aiProviderClient.selectTools(
                question,
                List.of()
        )).thenReturn(List.of(
                SupportToolRegistry.CLASSIFY_ORDER_DELAY
        ));

        OrderSupportTools.OrderFacts facts =
                new OrderSupportTools.OrderFacts(
                        orderId,
                        OrderStatus.READY,
                        PaymentStatus.SUCCEEDED,
                        null,
                        null,
                        false,
                        null,
                        now.minusSeconds(600),
                        now.minusSeconds(590),
                        now.minusSeconds(580),
                        now.minusSeconds(120),
                        null,
                        now.minusSeconds(120),
                        now
                );

        DelayClassificationService.DelayAssessment delay =
                new DelayClassificationService.DelayAssessment(
                        DelayReason.RIDER_ASSIGNMENT_DELAY,
                        true,
                        "No rider assigned after 120 seconds",
                        now
                );

        when(toolRegistry.execute(
                SupportToolRegistry.CLASSIFY_ORDER_DELAY,
                orderId,
                jwt
        )).thenReturn(
                new SupportToolRegistry.ToolResult(
                        SupportToolRegistry.CLASSIFY_ORDER_DELAY,
                        facts,
                        delay
                )
        );

        SupportAskResponse response =
                service.ask(request, jwt);

        assertEquals(
                OrderStatus.READY,
                response.status()
        );

        assertTrue(response.delayDetected());

        assertEquals(
                DelayReason.RIDER_ASSIGNMENT_DELAY,
                response.delayReason()
        );

        assertNull(response.etaMinutes());

        assertEquals(
                "No rider assigned after 120 seconds",
                response.evidence()
        );

        verify(toolRegistry, times(1)).execute(
                SupportToolRegistry.CLASSIFY_ORDER_DELAY,
                orderId,
                jwt
        );
    }

    // ==========================================
    // TEST DATA HELPERS
    // ==========================================

    private OrderSupportTools.OrderFacts
    createDeliveredOrderFacts() {

        Instant now = Instant.now();

        return new OrderSupportTools.OrderFacts(
                orderId,
                OrderStatus.DELIVERED,
                PaymentStatus.SUCCEEDED,
                0,
                null,
                true,
                true,
                now.minusSeconds(1800),
                now.minusSeconds(1790),
                now.minusSeconds(1750),
                now.minusSeconds(1200),
                now.minusSeconds(1000),
                now.minusSeconds(1200),
                now
        );
    }

    private void mockDeliveredDelayAssessment(
            OrderSupportTools.OrderFacts facts
    ) {

        DelayClassificationService.DelayAssessment delay =
                new DelayClassificationService.DelayAssessment(
                        DelayReason.DELIVERED,
                        false,
                        "Order has been delivered",
                        facts.observedAt()
                );

        when(toolRegistry.execute(
                SupportToolRegistry.CLASSIFY_ORDER_DELAY,
                orderId,
                jwt
        )).thenReturn(
                new SupportToolRegistry.ToolResult(
                        SupportToolRegistry.CLASSIFY_ORDER_DELAY,
                        facts,
                        delay
                )
        );
    }

    // ==========================================
    // ASSERTION HELPERS
    // ==========================================

    private void assertBadRequest(
            SupportAskRequest request
    ) {

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> service.ask(request, jwt)
        );

        assertEquals(
                HttpStatus.BAD_REQUEST,
                exception.getStatusCode()
        );
    }

    private void verifyNoExternalInteractions() {

        verifyNoInteractions(
                aiProviderClient,
                toolRegistry,
                orderSupportTools,
                orderService
        );
    }
}