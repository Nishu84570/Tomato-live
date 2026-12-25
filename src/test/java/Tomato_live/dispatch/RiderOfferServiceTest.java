package Tomato_live.dispatch;

import Tomato_live.order.OrderRepository;
import Tomato_live.rider.RiderProfileRepository;
import Tomato_live.rider.RiderLocationService;
import Tomato_live.notification.NotificationService;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import org.mockito.Mock;
import org.mockito.InjectMocks;
import org.mockito.junit.jupiter.MockitoExtension;

import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.server.ResponseStatusException;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class RiderOfferServiceTest {

    @Mock
    private RiderOfferRepository offerRepository;

    @Mock
    private OrderRepository orderRepository;

    @Mock
    private RiderProfileRepository riderRepository;

    @Mock
    private DispatchJobRepository jobRepository;

    @Mock
    private RiderLocationService locationService;

    @Mock
    private NotificationService notificationService;

    @Mock
    private Jwt jwt;

    @InjectMocks
    private RiderOfferService service;

    private final UUID riderId = UUID.randomUUID();

    private final UUID offerId = UUID.randomUUID();

    @Test
    void shouldRejectAcceptanceWithoutAuthentication() {

        assertForbidden(
                () -> service.acceptOffer(
                        riderId,
                        offerId,
                        null
                )
        );

        verifyNoDatabaseInteractions();
    }

    @Test
    void shouldRejectOfferRejectionWithoutAuthentication() {

        assertForbidden(
                () -> service.rejectOffer(
                        riderId,
                        offerId,
                        null
                )
        );

        verifyNoDatabaseInteractions();
    }

    @Test
    void shouldPreventCustomerFromAcceptingRiderOffer() {

        when(jwt.getClaimAsString("role"))
                .thenReturn("CUSTOMER");

        assertForbidden(
                () -> service.acceptOffer(
                        riderId,
                        offerId,
                        jwt
                )
        );

        verifyNoDatabaseInteractions();
    }

    @Test
    void shouldPreventRestaurantFromAcceptingOffer() {

        when(jwt.getClaimAsString("role"))
                .thenReturn("RESTAURANT");

        assertForbidden(
                () -> service.acceptOffer(
                        riderId,
                        offerId,
                        jwt
                )
        );

        verifyNoDatabaseInteractions();
    }

    @Test
    void shouldPreventAdminFromImpersonatingRider() {

        when(jwt.getClaimAsString("role"))
                .thenReturn("ADMIN");

        assertForbidden(
                () -> service.acceptOffer(
                        riderId,
                        offerId,
                        jwt
                )
        );

        verifyNoDatabaseInteractions();
    }

    @Test
    void shouldPreventRiderFromAcceptingAnotherRidersOffer() {

        when(jwt.getClaimAsString("role"))
                .thenReturn("RIDER");

        when(jwt.getSubject())
                .thenReturn(UUID.randomUUID().toString());

        assertForbidden(
                () -> service.acceptOffer(
                        riderId,
                        offerId,
                        jwt
                )
        );

        verifyNoDatabaseInteractions();
    }

    @Test
    void shouldPreventRiderFromRejectingAnotherRidersOffer() {

        when(jwt.getClaimAsString("role"))
                .thenReturn("RIDER");

        when(jwt.getSubject())
                .thenReturn(UUID.randomUUID().toString());

        assertForbidden(
                () -> service.rejectOffer(
                        riderId,
                        offerId,
                        jwt
                )
        );

        verifyNoDatabaseInteractions();
    }

    @Test
    void shouldRejectTokenWithoutRoleClaim() {

        assertForbidden(
                () -> service.acceptOffer(
                        riderId,
                        offerId,
                        jwt
                )
        );

        verifyNoDatabaseInteractions();
    }

    private void assertForbidden(
            org.junit.jupiter.api.function.Executable action
    ) {

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                action
        );

        assertEquals(
                HttpStatus.FORBIDDEN,
                exception.getStatusCode()
        );
    }

    private void verifyNoDatabaseInteractions() {

        verifyNoInteractions(
                offerRepository,
                orderRepository,
                riderRepository,
                jobRepository,
                locationService,
                notificationService
        );
    }
}