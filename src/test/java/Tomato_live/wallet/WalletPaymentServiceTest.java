package Tomato_live.wallet;

import Tomato_live.notification.NotificationService;

import Tomato_live.order.Order;
import Tomato_live.order.OrderRepository;
import Tomato_live.order.OrderStatus;
import Tomato_live.order.PaymentStatus;
import Tomato_live.order.OrderAuthorizationService;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import org.mockito.Mock;
import org.mockito.InjectMocks;
import org.mockito.junit.jupiter.MockitoExtension;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.server.ResponseStatusException;

import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class WalletPaymentServiceTest {

    @Mock
    private OrderRepository orderRepository;

    @Mock
    private WalletService walletService;

    @Mock
    private OrderAuthorizationService authorizationService;

    @Mock
    private JdbcTemplate jdbc;

    @Mock
    private NotificationService notificationService;

    @Mock
    private Jwt jwt;

    @Mock
    private Order order;

    @InjectMocks
    private WalletPaymentService service;

    private final UUID orderId = UUID.randomUUID();

    private final UUID customerId = UUID.randomUUID();

    @Test
    void shouldRejectUnauthorizedWalletPayment() {

        doThrow(new ResponseStatusException(
                HttpStatus.FORBIDDEN,
                "Customer access required"
        )).when(authorizationService)
                .requireCustomer(jwt);

        assertStatus(
                HttpStatus.FORBIDDEN,
                () -> service.pay(orderId, jwt)
        );

        verifyNoInteractions(
                orderRepository,
                walletService,
                jdbc,
                notificationService
        );
    }

    @Test
    void shouldRejectPaymentForMissingOrder() {

        when(authorizationService.requireCustomer(jwt))
                .thenReturn(customerId);

        when(orderRepository.findByIdForUpdate(orderId))
                .thenReturn(Optional.empty());

        assertStatus(
                HttpStatus.NOT_FOUND,
                () -> service.pay(orderId, jwt)
        );

        verifyNoWalletChanges();
    }

    @Test
    void shouldPreventPaymentForAnotherCustomersOrder() {

        when(authorizationService.requireCustomer(jwt))
                .thenReturn(customerId);

        when(orderRepository.findByIdForUpdate(orderId))
                .thenReturn(Optional.of(order));

        when(order.getCustomerId())
                .thenReturn(UUID.randomUUID());

        assertStatus(
                HttpStatus.FORBIDDEN,
                () -> service.pay(orderId, jwt)
        );

        verifyNoWalletChanges();
    }

    @Test
    void shouldRejectReceiptForMissingOrder() {

        when(authorizationService.requireCustomer(jwt))
                .thenReturn(customerId);

        when(orderRepository.findById(orderId))
                .thenReturn(Optional.empty());

        assertStatus(
                HttpStatus.NOT_FOUND,
                () -> service.getPayment(orderId, jwt)
        );

        verifyNoWalletChanges();
    }

    @Test
    void shouldPreventAccessToAnotherCustomersReceipt() {

        when(authorizationService.requireCustomer(jwt))
                .thenReturn(customerId);

        when(orderRepository.findById(orderId))
                .thenReturn(Optional.of(order));

        when(order.getCustomerId())
                .thenReturn(UUID.randomUUID());

        assertStatus(
                HttpStatus.FORBIDDEN,
                () -> service.getPayment(orderId, jwt)
        );

        verifyNoWalletChanges();
    }

    @Test
    void shouldRejectRefundForActiveOrder() {

        when(order.getStatus())
                .thenReturn(OrderStatus.ACCEPTED);

        assertStatus(
                HttpStatus.CONFLICT,
                () -> service.refundCancelledOrder(order)
        );

        verifyNoWalletChanges();

        verify(order, never()).markRefunded();
    }

    @Test
    void shouldIgnoreRefundForUnpaidCancelledOrder() {

        when(order.getStatus())
                .thenReturn(OrderStatus.CANCELLED);

        when(order.getPaymentStatus())
                .thenReturn(PaymentStatus.PENDING);

        assertDoesNotThrow(
                () -> service.refundCancelledOrder(order)
        );

        verifyNoWalletChanges();

        verify(order, never()).markRefunded();
    }

    @Test
    void shouldPreventDuplicateRefund() {

        when(order.getStatus())
                .thenReturn(OrderStatus.CANCELLED);

        when(order.getPaymentStatus())
                .thenReturn(PaymentStatus.REFUNDED);

        assertDoesNotThrow(
                () -> service.refundCancelledOrder(order)
        );

        verifyNoWalletChanges();

        verify(order, never()).markRefunded();
    }

    @Test
    void shouldRejectRefundForDeliveredOrder() {

        when(order.getStatus())
                .thenReturn(OrderStatus.DELIVERED);

        assertStatus(
                HttpStatus.CONFLICT,
                () -> service.refundCancelledOrder(order)
        );

        verifyNoWalletChanges();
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

    private void verifyNoWalletChanges() {

        verifyNoInteractions(
                walletService,
                jdbc,
                notificationService
        );

        verify(orderRepository, never())
                .saveAndFlush(any());
    }
}