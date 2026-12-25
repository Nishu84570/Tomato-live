package Tomato_live.order;

import Tomato_live.customer.CustomerProfileRepository;
import Tomato_live.dispatch.DispatchQueueService;
import Tomato_live.notification.NotificationService;
import Tomato_live.restaurant.CatalogCheckoutService;
import Tomato_live.restaurant.RestaurantProfileRepository;
import Tomato_live.rider.RiderProfileRepository;
import Tomato_live.user.UserRepository;
import Tomato_live.wallet.WalletPaymentService;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import org.mockito.Mock;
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
class OrderServiceTest {

    @Mock
    private OrderRepository orderRepository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private RestaurantProfileRepository restaurantRepository;

    @Mock
    private CustomerProfileRepository customerRepository;

    @Mock
    private RiderProfileRepository riderRepository;

    @Mock
    private OrderAuthorizationService authorizationService;

    @Mock
    private JdbcTemplate jdbcTemplate;

    @Mock
    private DispatchQueueService dispatchQueueService;

    @Mock
    private CatalogCheckoutService catalogCheckoutService;

    @Mock
    private WalletPaymentService walletPaymentService;

    @Mock
    private NotificationService notificationService;

    @Mock
    private Jwt jwt;

    @Mock
    private Order order;

    private OrderService orderService;

    private final UUID orderId = UUID.randomUUID();

    @BeforeEach
    void setUp() {

        orderService = new OrderService(
                orderRepository,
                userRepository,
                restaurantRepository,
                customerRepository,
                riderRepository,
                authorizationService,
                jdbcTemplate,
                dispatchQueueService,
                catalogCheckoutService,
                walletPaymentService,
                notificationService,
                false
        );
    }

    @Test
    void shouldReturnNotFoundForMissingOrder() {

        when(orderRepository.findById(orderId))
                .thenReturn(Optional.empty());

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> orderService.getOrder(orderId, jwt)
        );

        assertEquals(
                HttpStatus.NOT_FOUND,
                exception.getStatusCode()
        );

        verifyNoInteractions(authorizationService);
    }

    @Test
    void shouldPreventUnauthorizedOrderAccess() {

        when(orderRepository.findById(orderId))
                .thenReturn(Optional.of(order));

        doThrow(new ResponseStatusException(
                HttpStatus.FORBIDDEN,
                "Access denied"
        )).when(authorizationService)
                .validateReadAccess(order, jwt);

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> orderService.getOrder(orderId, jwt)
        );

        assertEquals(
                HttpStatus.FORBIDDEN,
                exception.getStatusCode()
        );
    }

    @Test
    void shouldRejectNullOrderStatus() {

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> orderService.updateStatus(
                        orderId,
                        null,
                        jwt
                )
        );

        assertEquals(
                HttpStatus.BAD_REQUEST,
                exception.getStatusCode()
        );

        verifyNoInteractions(orderRepository);
    }

    @Test
    void shouldRejectStatusUpdateForMissingOrder() {

        when(orderRepository.findByIdForUpdate(orderId))
                .thenReturn(Optional.empty());

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> orderService.updateStatus(
                        orderId,
                        OrderStatus.ACCEPTED,
                        jwt
                )
        );

        assertEquals(
                HttpStatus.NOT_FOUND,
                exception.getStatusCode()
        );
    }

    @Test
    void shouldPreventUnauthorizedStatusUpdate() {

        when(orderRepository.findByIdForUpdate(orderId))
                .thenReturn(Optional.of(order));

        doThrow(new ResponseStatusException(
                HttpStatus.FORBIDDEN,
                "Unauthorized status update"
        )).when(authorizationService)
                .validateStatusUpdate(
                        order,
                        OrderStatus.DELIVERED,
                        jwt
                );

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> orderService.updateStatus(
                        orderId,
                        OrderStatus.DELIVERED,
                        jwt
                )
        );

        assertEquals(
                HttpStatus.FORBIDDEN,
                exception.getStatusCode()
        );

        verify(order, never()).transitionTo(any());

        verify(orderRepository, never())
                .saveAndFlush(any());
    }

    @Test
    void shouldRejectRepeatedStatusUpdate() {

        when(orderRepository.findByIdForUpdate(orderId))
                .thenReturn(Optional.of(order));

        when(order.getStatus())
                .thenReturn(OrderStatus.READY);

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> orderService.updateStatus(
                        orderId,
                        OrderStatus.READY,
                        jwt
                )
        );

        assertEquals(
                HttpStatus.CONFLICT,
                exception.getStatusCode()
        );

        verifyNoInteractions(dispatchQueueService);
    }

    @Test
    void shouldRejectIllegalStateTransition() {

        when(orderRepository.findByIdForUpdate(orderId))
                .thenReturn(Optional.of(order));

        when(order.getStatus())
                .thenReturn(OrderStatus.PLACED);

        doThrow(new IllegalStateException(
                "Illegal order transition"
        )).when(order)
                .transitionTo(OrderStatus.DELIVERED);

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> orderService.updateStatus(
                        orderId,
                        OrderStatus.DELIVERED,
                        jwt
                )
        );

        assertEquals(
                HttpStatus.CONFLICT,
                exception.getStatusCode()
        );

        verify(orderRepository, never())
                .saveAndFlush(any());

        verifyNoInteractions(dispatchQueueService);
        verifyNoInteractions(walletPaymentService);
    }
}