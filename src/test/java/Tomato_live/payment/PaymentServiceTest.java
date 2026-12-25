package Tomato_live.payment;

import Tomato_live.customer.CustomerProfileRepository;

import Tomato_live.notification.NotificationService;

import Tomato_live.order.Order;
import Tomato_live.order.OrderRepository;

import Tomato_live.payment.dto.PaymentWebhookRequest;

import Tomato_live.user.UserRepository;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class PaymentServiceTest {

    @Mock
    private OrderRepository orderRepository;

    @Mock
    private PaymentWebhookRepository webhookRepository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private CustomerProfileRepository customerRepository;

    @Mock
    private NotificationService notificationService;

    @Mock
    private Order order;

    private PaymentService service;

    private UUID orderId;

    private long timestamp;

    private byte[] rawBody;

    @BeforeEach
    void setUp() {

        orderId = UUID.randomUUID();

        timestamp = Instant.now().getEpochSecond();

        rawBody = "{}".getBytes(StandardCharsets.UTF_8);

        service = createService(true);
    }

    @Test
    void shouldRejectPaymentWhenEvaluationIsDisabled() {

        PaymentService disabledService =
                createService(false);

        assertStatus(
                HttpStatus.FORBIDDEN,
                () -> disabledService.processWebhook(
                        validRequest(),
                        timestamp,
                        rawBody
                )
        );

        verifyNoPaymentSideEffects();
    }

    @Test
    void shouldRejectNullWebhookRequest() {

        assertStatus(
                HttpStatus.BAD_REQUEST,
                () -> service.processWebhook(
                        null,
                        timestamp,
                        rawBody
                )
        );

        verifyNoPaymentSideEffects();
    }

    @Test
    void shouldRejectMissingPaymentData() {

        PaymentWebhookRequest request =
                new PaymentWebhookRequest(
                        "evt_test",
                        "payment.succeeded",
                        null
                );

        assertStatus(
                HttpStatus.BAD_REQUEST,
                () -> service.processWebhook(
                        request,
                        timestamp,
                        rawBody
                )
        );

        verifyNoPaymentSideEffects();
    }

    @Test
    void shouldRejectMissingEventId() {

        PaymentWebhookRequest request =
                new PaymentWebhookRequest(
                        null,
                        "payment.succeeded",
                        validRequest().data()
                );

        assertStatus(
                HttpStatus.BAD_REQUEST,
                () -> service.processWebhook(
                        request,
                        timestamp,
                        rawBody
                )
        );

        verifyNoPaymentSideEffects();
    }

    @Test
    void shouldRejectUnsupportedEventType() {

        PaymentWebhookRequest request =
                new PaymentWebhookRequest(
                        "evt_test",
                        "payment.failed",
                        validRequest().data()
                );

        assertStatus(
                HttpStatus.BAD_REQUEST,
                () -> service.processWebhook(
                        request,
                        timestamp,
                        rawBody
                )
        );

        verifyNoPaymentSideEffects();
    }

    @Test
    void shouldRejectMissingRawBody() {

        assertStatus(
                HttpStatus.BAD_REQUEST,
                () -> service.processWebhook(
                        validRequest(),
                        timestamp,
                        null
                )
        );

        verifyNoPaymentSideEffects();
    }

    @Test
    void shouldRejectPaymentForMissingOrder() {

        when(orderRepository.findByIdForUpdate(orderId))
                .thenReturn(Optional.empty());

        assertStatus(
                HttpStatus.NOT_FOUND,
                () -> service.processWebhook(
                        validRequest(),
                        timestamp,
                        rawBody
                )
        );

        verifyNoInteractions(
                webhookRepository,
                notificationService
        );
    }

    @Test
    void shouldRejectPaymentWhenCustomerDoesNotExist() {

        UUID customerId = UUID.randomUUID();

        when(orderRepository.findByIdForUpdate(orderId))
                .thenReturn(Optional.of(order));

        when(order.getCustomerId())
                .thenReturn(customerId);

        when(userRepository.findById(customerId))
                .thenReturn(Optional.empty());

        assertStatus(
                HttpStatus.NOT_FOUND,
                () -> service.processWebhook(
                        validRequest(),
                        timestamp,
                        rawBody
                )
        );

        verify(order, never()).markPaid();

        verifyNoInteractions(
                webhookRepository,
                notificationService
        );
    }

    private PaymentService createService(boolean enabled) {

        return new PaymentService(
                orderRepository,
                webhookRepository,
                userRepository,
                customerRepository,
                notificationService,
                enabled
        );
    }

    private PaymentWebhookRequest validRequest() {

        return new PaymentWebhookRequest(
                "evt_test_001",
                "payment.succeeded",
                new PaymentWebhookRequest.PaymentData(
                        orderId,
                        new BigDecimal("250.00")
                )
        );
    }

    private void assertStatus(
            HttpStatus expected,
            org.junit.jupiter.api.function.Executable action
    ) {

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                action
        );

        assertEquals(
                expected,
                exception.getStatusCode()
        );
    }

    private void verifyNoPaymentSideEffects() {

        verifyNoInteractions(
                orderRepository,
                webhookRepository,
                userRepository,
                customerRepository,
                notificationService
        );
    }
}