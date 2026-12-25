package Tomato_live.dispatch;

import Tomato_live.dispatch.optimization.BatchingPolicyService;
import Tomato_live.dispatch.optimization.DispatchOptimizationProperties;
import Tomato_live.dispatch.optimization.RouteOptimizationService;
import Tomato_live.dispatch.optimization.SurgeDetectionService;

import Tomato_live.order.Order;
import Tomato_live.order.OrderRepository;
import Tomato_live.order.OrderStatus;

import Tomato_live.rider.RiderLocationService;
import Tomato_live.rider.RiderProfile;
import Tomato_live.rider.RiderProfileRepository;

import Tomato_live.user.Role;
import Tomato_live.user.User;
import Tomato_live.user.UserRepository;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.time.Instant;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class DispatchEngineCoverageTest {

    private static final double PICKUP_LAT = 28.9845;

    private static final double PICKUP_LNG = 77.7064;

    private static final double DELIVERY_LAT = 28.9900;

    private static final double DELIVERY_LNG = 77.7100;

    private static final double RADIUS_KM = 5.0;

    private static final long OFFER_TIMEOUT = 30L;


    @Mock
    private OrderRepository orderRepository;

    @Mock
    private RiderProfileRepository riderRepository;

    @Mock
    private RiderOfferRepository riderOfferRepository;

    @Mock
    private DispatchJobRepository dispatchJobRepository;

    @Mock
    private RiderLocationService locationService;

    @Mock
    private UserRepository userRepository;

    @Mock
    private JdbcTemplate jdbc;


    private DispatchOptimizationProperties optimization;

    private DispatchEngine engine;

    private Order order;

    private DispatchJob job;

    private UUID orderId;

    private UUID customerId;

    private UUID restaurantId;

    private Map<UUID, User> riderAccounts;


    @BeforeEach
    void setUp() {

        orderId = UUID.randomUUID();

        customerId = UUID.randomUUID();

        restaurantId = UUID.randomUUID();

        riderAccounts = new HashMap<>();

        optimization =
                new DispatchOptimizationProperties();

        optimization.setEnabled(false);

        optimization.setBatchingEnabled(false);

        optimization.setSurgeEnabled(false);

        optimization.setDefaultRadiusKm(5.0);

        optimization.setMaximumRadiusKm(12.0);

        RouteOptimizationService routeService =
                new RouteOptimizationService();

        BatchingPolicyService batchingService =
                new BatchingPolicyService(routeService);

        SurgeDetectionService surgeService =
                new SurgeDetectionService();

        engine = new DispatchEngine(

                orderRepository,

                riderRepository,

                riderOfferRepository,

                dispatchJobRepository,

                locationService,

                userRepository,

                optimization,

                batchingService,

                surgeService,

                jdbc,

                RADIUS_KM,

                OFFER_TIMEOUT
        );

        order = createReadyOrder(orderId);

        job = new DispatchJob(orderId);
    }


    // ==========================================
    // 1. Missing order actor
    // ==========================================

    @Test
    void shouldRetryWhenOrderActorIsUnavailable() {

        prepareJob();

        when(userRepository.findById(customerId))
                .thenReturn(Optional.empty());

        when(userRepository.findById(restaurantId))
                .thenReturn(Optional.empty());

        engine.processOrder(orderId);

        assertEquals(
                "ORDER_ACTOR_UNAVAILABLE",
                job.getLastError()
        );

        assertEquals(1, job.getAttemptCount());

        assertFalse(job.isCompleted());

        verifyNoInteractions(
                locationService,
                riderRepository
        );
    }


    // ==========================================
    // 2. No nearby riders
    // ==========================================

    @Test
    void shouldRetryWhenNoNearbyRidersExist() {

        prepareJob();

        prepareNormalActors();

        when(locationService.findNearestOnlineRiders(
                PICKUP_LAT,
                PICKUP_LNG,
                RADIUS_KM
        )).thenReturn(List.of());

        engine.processOrder(orderId);

        assertEquals(
                "NO_NEARBY_ONLINE_RIDER",
                job.getLastError()
        );

        assertEquals(1, job.getAttemptCount());

        assertFalse(job.isCompleted());

        verifyNoInteractions(riderRepository);

        verify(riderOfferRepository, never())
                .saveAndFlush(any());
    }


    // ==========================================
    // 3. Existing valid offer
    // ==========================================

    @Test
    void shouldWaitForExistingPendingOffer() {

        prepareJob();

        RiderOffer existingOffer = new RiderOffer(

                orderId,

                UUID.randomUUID(),

                Instant.now(),

                OFFER_TIMEOUT
        );

        when(riderOfferRepository.findActiveOfferForUpdate(
                orderId,
                OfferStatus.PENDING
        )).thenReturn(Optional.of(existingOffer));

        engine.processOrder(orderId);

        assertEquals(
                existingOffer.getExpiresAt(),
                job.getNextAttemptAt()
        );

        assertEquals(0, job.getAttemptCount());

        verifyNoInteractions(
                riderRepository,
                locationService,
                userRepository
        );
    }


    // ==========================================
    // 4. Expired offer releases capacity
    // ==========================================

    @Test
    void shouldReleaseReservedSlotAfterOfferExpiration() {

        prepareJob();

        prepareNormalActors();

        UUID riderId = UUID.randomUUID();

        RiderProfile rider =
                new RiderProfile(riderId, 1);

        rider.reserveSlot();

        RiderOffer offer = new RiderOffer(

                orderId,

                riderId,

                Instant.now().minusSeconds(60),

                OFFER_TIMEOUT
        );

        when(riderOfferRepository.findActiveOfferForUpdate(
                orderId,
                OfferStatus.PENDING
        )).thenReturn(Optional.of(offer));

        when(riderRepository.findByIdForUpdate(riderId))
                .thenReturn(Optional.of(rider));

        when(locationService.findNearestOnlineRiders(
                PICKUP_LAT,
                PICKUP_LNG,
                RADIUS_KM
        )).thenReturn(List.of());

        engine.processOrder(orderId);

        assertEquals(
                OfferStatus.EXPIRED,
                offer.getStatus()
        );

        assertEquals(0, rider.getOccupiedSlots());

        assertEquals(
                "NO_NEARBY_ONLINE_RIDER",
                job.getLastError()
        );

        verify(riderOfferRepository)
                .saveAndFlush(offer);
    }


    // ==========================================
    // 5. Missing reserved rider
    // ==========================================

    @Test
    void shouldRejectExpirationIfReservedRiderIsMissing() {

        prepareJob();

        UUID riderId = UUID.randomUUID();

        RiderOffer offer = new RiderOffer(

                orderId,

                riderId,

                Instant.now().minusSeconds(60),

                OFFER_TIMEOUT
        );

        when(riderOfferRepository.findActiveOfferForUpdate(
                orderId,
                OfferStatus.PENDING
        )).thenReturn(Optional.of(offer));

        when(riderRepository.findByIdForUpdate(riderId))
                .thenReturn(Optional.empty());

        IllegalStateException exception =
                assertThrows(

                        IllegalStateException.class,

                        () -> engine.processOrder(orderId)
                );

        assertEquals(
                "Reserved rider profile is missing",
                exception.getMessage()
        );

        assertEquals(
                OfferStatus.PENDING,
                offer.getStatus()
        );

        verify(riderOfferRepository, never())
                .saveAndFlush(any());
    }


    // ==========================================
    // 6. Exactly one capacity reservation
    // ==========================================

    @Test
    void shouldReserveExactlyOneSlotWhenCreatingOffer() {

        prepareJob();

        prepareNormalActors();

        UUID riderId = registerNormalRider();

        RiderProfile rider =
                new RiderProfile(riderId, 2);

        prepareCandidates(riderId);

        prepareAvailableRider(rider);

        engine.processOrder(orderId);

        RiderOffer offer = captureCreatedOffer();

        assertEquals(
                riderId,
                offer.getRiderId()
        );

        assertEquals(
                orderId,
                offer.getOrderId()
        );

        assertEquals(
                OfferStatus.PENDING,
                offer.getStatus()
        );

        assertEquals(1, rider.getOccupiedSlots());

        assertEquals(1, rider.getRemainingCapacity());

        assertEquals(
                offer.getExpiresAt(),
                job.getNextAttemptAt()
        );

        assertEquals(1, job.getAttemptCount());

        assertFalse(job.isCompleted());

        assertNull(order.getRiderId());
    }


    // ==========================================
    // 7. Skip full rider
    // ==========================================

    @Test
    void shouldSkipFullRiderAndTryNextCandidate() {

        prepareJob();

        prepareNormalActors();

        UUID fullRiderId = registerNormalRider();

        UUID freeRiderId = registerNormalRider();

        RiderProfile fullRider =
                new RiderProfile(fullRiderId, 1);

        fullRider.reserveSlot();

        RiderProfile freeRider =
                new RiderProfile(freeRiderId, 2);

        prepareCandidates(
                fullRiderId,
                freeRiderId
        );

        when(riderRepository
                .findAvailableByIdForUpdateSkipLocked(
                        fullRiderId
                )).thenReturn(Optional.of(fullRider));

        prepareAvailableRider(freeRider);

        engine.processOrder(orderId);

        RiderOffer offer = captureCreatedOffer();

        assertEquals(
                freeRiderId,
                offer.getRiderId()
        );

        assertEquals(1, fullRider.getOccupiedSlots());

        assertEquals(1, freeRider.getOccupiedSlots());

        verify(locationService, never())
                .isOnline(fullRiderId);
    }


    // ==========================================
    // 8. Skip offline rider
    // ==========================================

    @Test
    void shouldSkipOfflineRiderAndTryNextCandidate() {

        prepareJob();

        prepareNormalActors();

        UUID offlineId = registerNormalRider();

        UUID onlineId = registerNormalRider();

        RiderProfile offlineRider =
                new RiderProfile(offlineId, 1);

        RiderProfile onlineRider =
                new RiderProfile(onlineId, 1);

        prepareCandidates(
                offlineId,
                onlineId
        );

        when(riderRepository
                .findAvailableByIdForUpdateSkipLocked(
                        offlineId
                )).thenReturn(Optional.of(offlineRider));

        when(locationService.isOnline(offlineId))
                .thenReturn(false);

        prepareAvailableRider(onlineRider);

        engine.processOrder(orderId);

        RiderOffer offer = captureCreatedOffer();

        assertEquals(
                onlineId,
                offer.getRiderId()
        );

        assertEquals(0, offlineRider.getOccupiedSlots());

        assertEquals(1, onlineRider.getOccupiedSlots());
    }


    // ==========================================
    // 9. Evaluation isolation
    // ==========================================

    @Test
    void shouldKeepEvaluationRidersIsolated() {

        prepareJob();

        prepareEvaluationActors();

        UUID normalRiderId =
                registerNormalRider();

        UUID demoRiderId =
                registerRider(
                        "demo-rider-1@tomato.invalid",
                        true,
                        Role.RIDER
                );

        UUID evaluationRiderId =
                registerRider(
                        "eval-rider-1@tomato.invalid",
                        true,
                        Role.RIDER
                );

        RiderProfile evaluationRider =
                new RiderProfile(
                        evaluationRiderId,
                        2
                );

        prepareCandidates(

                normalRiderId,

                demoRiderId,

                evaluationRiderId
        );

        prepareAvailableRider(evaluationRider);

        engine.processOrder(orderId);

        RiderOffer offer = captureCreatedOffer();

        assertEquals(
                evaluationRiderId,
                offer.getRiderId()
        );

        assertEquals(
                1,
                evaluationRider.getOccupiedSlots()
        );

        verify(riderRepository, never())
                .findAvailableByIdForUpdateSkipLocked(
                        normalRiderId
                );

        verify(riderRepository, never())
                .findAvailableByIdForUpdateSkipLocked(
                        demoRiderId
                );
    }


    // ==========================================
    // 10. Normal rider isolation
    // ==========================================

    @Test
    void shouldExcludeReservedRidersFromNormalOrders() {

        prepareJob();

        prepareNormalActors();

        UUID evaluationId = registerRider(
                "eval-rider-2@tomato.invalid",
                true,
                Role.RIDER
        );

        UUID demoId = registerRider(
                "demo-rider-2@tomato.invalid",
                true,
                Role.RIDER
        );

        UUID normalId = registerNormalRider();

        RiderProfile normalRider =
                new RiderProfile(normalId, 1);

        prepareCandidates(
                evaluationId,
                demoId,
                normalId
        );

        prepareAvailableRider(normalRider);

        engine.processOrder(orderId);

        RiderOffer offer = captureCreatedOffer();

        assertEquals(
                normalId,
                offer.getRiderId()
        );

        verify(riderRepository, never())
                .findAvailableByIdForUpdateSkipLocked(
                        evaluationId
                );

        verify(riderRepository, never())
                .findAvailableByIdForUpdateSkipLocked(
                        demoId
                );
    }


    // ==========================================
    // 11. Disabled accounts and incorrect roles
    // ==========================================

    @Test
    void shouldRejectDisabledAccountsAndNonRiderRoles() {

        prepareJob();

        prepareNormalActors();

        UUID disabledId = registerRider(

                "disabled@example.com",

                false,

                Role.RIDER
        );

        UUID incorrectRoleId = registerRider(

                "customer@example.com",

                true,

                Role.CUSTOMER
        );

        UUID validId = registerNormalRider();

        RiderProfile validRider =
                new RiderProfile(validId, 1);

        prepareCandidates(

                disabledId,

                incorrectRoleId,

                validId
        );

        prepareAvailableRider(validRider);

        engine.processOrder(orderId);

        RiderOffer offer = captureCreatedOffer();

        assertEquals(
                validId,
                offer.getRiderId()
        );

        verify(riderRepository, never())
                .findAvailableByIdForUpdateSkipLocked(
                        disabledId
                );

        verify(riderRepository, never())
                .findAvailableByIdForUpdateSkipLocked(
                        incorrectRoleId
                );
    }


    // ==========================================
    // 12. Rider reoffer cooldown
    // ==========================================

    @Test
    void shouldNotImmediatelyReofferToRejectedRider() {

        prepareJob();

        prepareNormalActors();

        UUID riderId = registerNormalRider();

        RiderOffer previousOffer = new RiderOffer(

                orderId,

                riderId,

                Instant.now().minusSeconds(5),

                OFFER_TIMEOUT
        );

        previousOffer.reject(Instant.now());

        prepareCandidates(riderId);

        when(riderOfferRepository
                .findByOrderIdOrderByCreatedAtDesc(
                        orderId
                )).thenReturn(List.of(previousOffer));

        engine.processOrder(orderId);

        assertEquals(
                "NO_ELIGIBLE_RIDER",
                job.getLastError()
        );

        verifyNoInteractions(riderRepository);

        verify(riderOfferRepository, never())
                .saveAndFlush(any());
    }


    // ==========================================
    // 13. Prefer fresh rider
    // ==========================================

    @Test
    void shouldPreferPreviouslyUntriedRider() {

        prepareJob();

        prepareNormalActors();

        UUID previousId = registerNormalRider();

        UUID freshId = registerNormalRider();

        RiderOffer previousOffer = new RiderOffer(

                orderId,

                previousId,

                Instant.now().minusSeconds(120),

                OFFER_TIMEOUT
        );

        previousOffer.reject(
                Instant.now().minusSeconds(110)
        );

        RiderProfile freshRider =
                new RiderProfile(freshId, 1);

        prepareCandidates(
                previousId,
                freshId
        );

        when(riderOfferRepository
                .findByOrderIdOrderByCreatedAtDesc(
                        orderId
                )).thenReturn(List.of(previousOffer));

        prepareAvailableRider(freshRider);

        engine.processOrder(orderId);

        RiderOffer offer = captureCreatedOffer();

        assertEquals(
                freshId,
                offer.getRiderId()
        );

        verify(riderRepository, never())
                .findAvailableByIdForUpdateSkipLocked(
                        previousId
                );
    }


    // ==========================================
    // 14. Compatible second order batching
    // ==========================================

    @Test
    void shouldAllowCompatibleSecondOrderWithinCapacity() {

        prepareJob();

        prepareNormalActors();

        enableBatching();

        UUID riderId = registerNormalRider();

        RiderProfile rider =
                new RiderProfile(riderId, 2);

        rider.reserveSlot();

        Order existingOrder =
                createPickedUpOrder(riderId);

        prepareCandidates(riderId);

        prepareAvailableRider(rider);

        prepareActiveOrder(
                riderId,
                existingOrder
        );

        when(locationService.getLocation(riderId))
                .thenReturn(
                        Optional.of(
                                onlineLocation(riderId)
                        )
                );

        engine.processOrder(orderId);

        RiderOffer offer = captureCreatedOffer();

        assertEquals(
                riderId,
                offer.getRiderId()
        );

        assertEquals(
                2,
                rider.getOccupiedSlots()
        );

        assertEquals(
                0,
                rider.getRemainingCapacity()
        );

        assertEquals(
                offer.getExpiresAt(),
                job.getNextAttemptAt()
        );
    }


    // ==========================================
    // 15. Reject batching before pickup
    // ==========================================

    @Test
    void shouldRejectBatchingWhenExistingOrderIsNotPickedUp() {

        prepareJob();

        prepareNormalActors();

        enableBatching();

        UUID riderId = registerNormalRider();

        RiderProfile rider =
                new RiderProfile(riderId, 2);

        rider.reserveSlot();

        Order existingOrder =
                createReadyOrder(UUID.randomUUID());

        existingOrder.assignRider(riderId);

        prepareCandidates(riderId);

        prepareAvailableRider(rider);

        prepareActiveOrder(
                riderId,
                existingOrder
        );

        engine.processOrder(orderId);

        assertEquals(
                1,
                rider.getOccupiedSlots()
        );

        assertEquals(
                "NO_ELIGIBLE_RIDER",
                job.getLastError()
        );

        verify(locationService, never())
                .getLocation(riderId);

        verify(riderOfferRepository, never())
                .saveAndFlush(any());
    }


    // ==========================================
    // 16. Reject batching without fresh location
    // ==========================================

    @Test
    void shouldRejectBatchingWhenLocationIsUnavailable() {

        prepareJob();

        prepareNormalActors();

        enableBatching();

        UUID riderId = registerNormalRider();

        RiderProfile rider =
                new RiderProfile(riderId, 2);

        rider.reserveSlot();

        Order existingOrder =
                createPickedUpOrder(riderId);

        prepareCandidates(riderId);

        prepareAvailableRider(rider);

        prepareActiveOrder(
                riderId,
                existingOrder
        );

        when(locationService.getLocation(riderId))
                .thenReturn(Optional.empty());

        engine.processOrder(orderId);

        assertEquals(
                1,
                rider.getOccupiedSlots()
        );

        assertEquals(
                "NO_ELIGIBLE_RIDER",
                job.getLastError()
        );

        verify(riderOfferRepository, never())
                .saveAndFlush(any());
    }


    // ==========================================
    // 17. Demo rider handles one order at a time
    // ==========================================

    @Test
    void shouldPreventBatchingForDemoRiders() {

        prepareJob();

        prepareActors(

                "customer@example.com",

                "demo-restaurant-1@tomato.invalid"
        );

        enableBatching();

        UUID riderId = registerRider(

                "demo-rider-1@tomato.invalid",

                true,

                Role.RIDER
        );

        RiderProfile rider =
                new RiderProfile(riderId, 2);

        rider.reserveSlot();

        prepareCandidates(riderId);

        prepareAvailableRider(rider);

        engine.processOrder(orderId);

        assertEquals(1, rider.getOccupiedSlots());

        assertEquals(
                "NO_ELIGIBLE_RIDER",
                job.getLastError()
        );

        verify(riderOfferRepository, never())
                .saveAndFlush(any());

        verify(orderRepository, never())
                .findByRiderIdAndStatusIn(
                        any(),
                        any()
                );
    }


    // ==========================================
    // 18. Adaptive radius during surge
    // ==========================================

    @Test
    void shouldExpandSearchRadiusDuringCriticalSurge() {

        prepareJob();

        prepareNormalActors();

        optimization.setEnabled(true);

        optimization.setSurgeEnabled(true);

        UUID riderId = registerNormalRider();

        RiderProfile rider =
                new RiderProfile(riderId, 1);

        when(locationService.findNearestOnlineRiders(
                PICKUP_LAT,
                PICKUP_LNG,
                5.0
        )).thenReturn(List.of());

        when(locationService.findNearestOnlineRiders(
                PICKUP_LAT,
                PICKUP_LNG,
                12.0
        )).thenReturn(List.of(riderId));

        prepareBulkRiderLookup();

        when(jdbc.queryForObject(

                anyString(),

                eq(Long.class),

                eq(restaurantId)

        )).thenReturn(10L);

        when(jdbc.queryForObject(
                contains("AS demo_delivery"),
                org.mockito.ArgumentMatchers
                        .<org.springframework.jdbc.core.RowMapper<DeliveryPoolPolicy.Pool>>any(),
                eq(orderId)
        )).thenReturn(
                new DeliveryPoolPolicy.Pool(
                        DeliveryPoolPolicy.PoolType.NORMAL,
                        false
                )
        );

        prepareAvailableRider(rider);

        engine.processOrder(orderId);

        RiderOffer offer = captureCreatedOffer();

        assertEquals(
                riderId,
                offer.getRiderId()
        );

        assertEquals(1, rider.getOccupiedSlots());

        verify(locationService)
                .findNearestOnlineRiders(
                        PICKUP_LAT,
                        PICKUP_LNG,
                        5.0
                );

        verify(locationService)
                .findNearestOnlineRiders(
                        PICKUP_LAT,
                        PICKUP_LNG,
                        12.0
                );
    }


    // ==========================================
    // 19. Evaluation orders retain normal radius
    // ==========================================

    @Test
    void shouldNotExpandRadiusForEvaluationOrders() {

        prepareJob();

        prepareEvaluationActors();

        optimization.setEnabled(true);

        optimization.setSurgeEnabled(true);

        when(locationService.findNearestOnlineRiders(
                PICKUP_LAT,
                PICKUP_LNG,
                5.0
        )).thenReturn(List.of());

        engine.processOrder(orderId);

        assertEquals(

                "NO_NEARBY_ONLINE_RIDER",

                job.getLastError()
        );

        verify(locationService)
                .findNearestOnlineRiders(
                        PICKUP_LAT,
                        PICKUP_LNG,
                        5.0
                );

        verifyNoMoreInteractions(locationService);

        verifyNoInteractions(jdbc);

        verifyNoInteractions(riderRepository);
    }


    // ==========================================
    // TEST FIXTURE HELPERS
    // ==========================================

    private Order createReadyOrder(UUID id) {

        Order createdOrder = new Order(

                customerId,

                restaurantId,

                new BigDecimal("250.00"),

                "Dispatch coverage test order",

                UUID.randomUUID().toString(),

                "coverage-test-request-hash",

                PICKUP_LAT,

                PICKUP_LNG,

                DELIVERY_LAT,

                DELIVERY_LNG,

                false
        );

        ReflectionTestUtils.setField(

                createdOrder,

                "id",

                id
        );

        createdOrder.markPaid();

        createdOrder.transitionTo(
                OrderStatus.ACCEPTED
        );

        createdOrder.transitionTo(
                OrderStatus.READY
        );

        return createdOrder;
    }


    private Order createPickedUpOrder(UUID riderId) {

        Order existingOrder =
                createReadyOrder(UUID.randomUUID());

        existingOrder.assignRider(riderId);

        existingOrder.transitionTo(
                OrderStatus.PICKED_UP
        );

        return existingOrder;
    }


    private void prepareJob() {

        when(orderRepository.findByIdForUpdate(orderId))
                .thenReturn(Optional.of(order));

        when(dispatchJobRepository.findById(orderId))
                .thenReturn(Optional.of(job));
    }


    private void prepareNormalActors() {

        prepareActors(

                "customer@example.com",

                "restaurant@example.com"
        );
    }


    private void prepareEvaluationActors() {

        prepareActors(

                "eval-customer-1@tomato.invalid",

                "eval-restaurant-1@tomato.invalid"
        );
    }


    private void prepareActors(

            String customerEmail,

            String restaurantEmail

    ) {

        User customer = createUser(

                customerId,

                customerEmail,

                Role.CUSTOMER,

                true
        );

        User restaurant = createUser(

                restaurantId,

                restaurantEmail,

                Role.RESTAURANT,

                true
        );

        when(userRepository.findById(customerId))
                .thenReturn(Optional.of(customer));

        when(userRepository.findById(restaurantId))
                .thenReturn(Optional.of(restaurant));
    }


    private User createUser(

            UUID id,

            String email,

            Role role,

            boolean enabled

    ) {

        User user = new User();

        user.setId(id);

        user.setName("Test Actor");

        user.setEmail(email);

        user.setRole(role);

        user.setEnabled(enabled);

        return user;
    }


    private UUID registerNormalRider() {

        return registerRider(

                "rider-"
                        + UUID.randomUUID()
                        + "@example.com",

                true,

                Role.RIDER
        );
    }


    private UUID registerRider(

            String email,

            boolean enabled,

            Role role

    ) {

        UUID riderId = UUID.randomUUID();

        User rider = createUser(

                riderId,

                email,

                role,

                enabled
        );

        riderAccounts.put(
                riderId,
                rider
        );

        return riderId;
    }


    private void prepareCandidates(UUID... riderIds) {

        when(locationService.findNearestOnlineRiders(

                PICKUP_LAT,

                PICKUP_LNG,

                RADIUS_KM

        )).thenReturn(List.of(riderIds));

        prepareBulkRiderLookup();
    }


    // IMPORTANT:
    // Latest DispatchEngine retrieves all rider accounts
    // using findAllById(), rather than individual lookups.

    private void prepareBulkRiderLookup() {

        when(userRepository.findAllById(any()))

                .thenAnswer(invocation -> {

                    Iterable<UUID> requestedIds =
                            invocation.getArgument(0);

                    List<User> foundAccounts =
                            new ArrayList<>();

                    for (UUID riderId : requestedIds) {

                        User account =
                                riderAccounts.get(riderId);

                        if (account != null) {

                            foundAccounts.add(account);
                        }
                    }

                    return foundAccounts;
                });
    }


    private void prepareAvailableRider(
            RiderProfile rider
    ) {

        when(riderRepository
                .findAvailableByIdForUpdateSkipLocked(

                        rider.getUserId()

                )).thenReturn(Optional.of(rider));

        when(locationService.isOnline(
                rider.getUserId()
        )).thenReturn(true);
    }


    private void prepareActiveOrder(

            UUID riderId,

            Order existingOrder

    ) {

        when(orderRepository.findByRiderIdAndStatusIn(

                riderId,

                List.of(

                        OrderStatus.READY,

                        OrderStatus.PICKED_UP
                )

        )).thenReturn(List.of(existingOrder));
    }


    private RiderLocationService.RiderLocation onlineLocation(
            UUID riderId
    ) {

        return new RiderLocationService.RiderLocation(

                riderId,

                PICKUP_LAT,

                PICKUP_LNG,

                Instant.now().toEpochMilli(),

                true
        );
    }


    private void enableBatching() {

        optimization.setEnabled(true);

        optimization.setBatchingEnabled(true);

        optimization.setSurgeEnabled(false);
    }


    private RiderOffer captureCreatedOffer() {

        ArgumentCaptor<RiderOffer> captor =
                ArgumentCaptor.forClass(
                        RiderOffer.class
                );

        verify(
                riderOfferRepository,
                times(1)
        ).saveAndFlush(captor.capture());

        return captor.getValue();
    }
}