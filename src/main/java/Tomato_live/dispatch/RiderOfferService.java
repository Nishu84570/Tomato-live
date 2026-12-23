package Tomato_live.dispatch;

import Tomato_live.dispatch.dto.OfferResponse;
import Tomato_live.dispatch.dto.RiderOfferListResponse;
import Tomato_live.notification.NotificationService;
import Tomato_live.notification.NotificationType;
import Tomato_live.order.Order;
import Tomato_live.order.OrderRepository;
import Tomato_live.order.OrderStatus;
import Tomato_live.order.dto.OrderResponse;
import Tomato_live.rider.RiderLocationService;
import Tomato_live.rider.RiderProfile;
import Tomato_live.rider.RiderProfileRepository;

import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Service
public class RiderOfferService {

    private final RiderOfferRepository offerRepository;
    private final OrderRepository orderRepository;
    private final RiderProfileRepository riderRepository;
    private final DispatchJobRepository jobRepository;
    private final RiderLocationService locationService;
    private final NotificationService notificationService;

    public RiderOfferService(
            RiderOfferRepository offerRepository,
            OrderRepository orderRepository,
            RiderProfileRepository riderRepository,
            DispatchJobRepository jobRepository,
            RiderLocationService locationService,
            NotificationService notificationService
    ) {
        this.offerRepository = offerRepository;
        this.orderRepository = orderRepository;
        this.riderRepository = riderRepository;
        this.jobRepository = jobRepository;
        this.locationService = locationService;
        this.notificationService = notificationService;
    }

    // Retrieve active offers belonging to a rider

    @Transactional(readOnly = true)
    public RiderOfferListResponse getOffers(
            UUID riderId,
            Jwt jwt
    ) {
        validateRiderAccess(riderId, jwt);

        if (!riderRepository.existsById(riderId)) {
            throw notFound("Rider not found");
        }

        List<OfferResponse> offers = offerRepository
                .findByRiderIdAndStatusAndExpiresAtAfterOrderByCreatedAtAsc(
                        riderId,
                        OfferStatus.PENDING,
                        Instant.now()
                )
                .stream()
                .map(OfferResponse::from)
                .toList();

        return new RiderOfferListResponse(offers);
    }

    // Retrieve offer details

    @Transactional(readOnly = true)
    public OfferResponse.Details getOfferDetails(
            UUID riderId,
            UUID offerId,
            Jwt jwt
    ) {
        validateRiderAccess(riderId, jwt);

        RiderOffer offer = offerRepository.findById(offerId)
                .filter(result ->
                        riderId.equals(result.getRiderId())
                )
                .orElseThrow(() ->
                        notFound("Offer not found")
                );

        Order order = orderRepository.findById(offer.getOrderId())
                .orElseThrow(() ->
                        notFound("Order not found")
                );

        return OfferResponse.Details.from(
                offer,
                order
        );
    }

    // Accept rider offer

    @Transactional
    public OrderResponse acceptOffer(
            UUID riderId,
            UUID offerId,
            Jwt jwt
    ) {
        validateRiderAccess(riderId, jwt);

        LockedOffer locked = lockOrderAndOffer(
                riderId,
                offerId
        );

        Order order = locked.order();
        RiderOffer offer = locked.offer();

        // Repeated acceptance is idempotent.
        if (offer.getStatus() == OfferStatus.ACCEPTED
                && riderId.equals(order.getRiderId())) {

            return OrderResponse.from(order);
        }

        if (offer.getStatus() != OfferStatus.PENDING) {
            throw conflict("Offer is no longer available");
        }

        if (offer.isExpired(Instant.now())) {
            throw conflict("Offer has expired");
        }

        if (order.getStatus() != OrderStatus.READY
                || order.getRiderId() != null) {

            throw conflict(
                    "Order is no longer available for assignment"
            );
        }

        // Lock reserved rider.
        RiderProfile rider =
                riderRepository.findByIdForUpdate(riderId)
                        .orElseThrow(() ->
                                notFound("Rider profile not found")
                        );

        if (!rider.isAvailable()
                || !locationService.isOnline(riderId)) {

            throw conflict(
                    "Rider is currently unavailable or offline"
            );
        }

        // The dispatch engine already reserved capacity.
        if (rider.getOccupiedSlots() <= 0
                || rider.getOccupiedSlots() > rider.getCapacity()) {

            throw conflict("Rider capacity reservation is missing");
        }

        DispatchJob job =
                jobRepository.findById(order.getId())
                        .orElseThrow(() ->
                                conflict("Dispatch job not found")
                        );

        if (job.isCompleted()) {
            throw conflict("Dispatch has already completed");
        }

        // Check the deadline again after acquiring all locks.
        Instant now = Instant.now();

        if (offer.isExpired(now)) {
            throw conflict("Offer has expired");
        }

        // Single atomic assignment transaction.
        offer.accept(now);

        order.assignRider(riderId);

        job.complete(now);

        // Do not reserve capacity a second time.

        Order savedOrder =
                orderRepository.saveAndFlush(order);

        notificationService.createNotification(
                savedOrder.getCustomerId(),
                NotificationType.RIDER_ASSIGNED,
                "Delivery partner assigned",
                "A rider has accepted your order.",
                savedOrder.getId(),
                "RIDER_ASSIGNED:" + savedOrder.getId()
        );

        return OrderResponse.from(savedOrder);
    }

    // Reject a pending offer

    @Transactional
    public void rejectOffer(
            UUID riderId,
            UUID offerId,
            Jwt jwt
    ) {
        validateRiderAccess(riderId, jwt);

        LockedOffer locked = lockOrderAndOffer(
                riderId,
                offerId
        );

        Order order = locked.order();

        RiderOffer offer = locked.offer();

        // Prevent releasing the same slot twice.
        if (offer.getStatus() == OfferStatus.REJECTED) {
            return;
        }

        if (offer.getStatus() != OfferStatus.PENDING) {
            throw conflict("Offer is no longer available");
        }

        if (order.getStatus() != OrderStatus.READY
                || order.getRiderId() != null) {

            throw conflict("Order is no longer available");
        }

        RiderProfile rider =
                riderRepository.findByIdForUpdate(riderId)
                        .orElseThrow(() ->
                                notFound("Rider profile not found")
                        );

        DispatchJob job =
                jobRepository.findById(order.getId())
                        .orElseThrow(() ->
                                conflict("Dispatch job not found")
                        );

        if (job.isCompleted()) {
            throw conflict("Dispatch has already completed");
        }

        Instant now = Instant.now();

        if (offer.isExpired(now)) {
            throw conflict("Offer has expired");
        }

        offer.reject(now);

        rider.releaseSlot();

        // Dispatch worker will offer the order to another rider.
        job.scheduleNextAttempt(
                now,
                "RIDER_REJECTED"
        );

        offerRepository.saveAndFlush(offer);
    }

    // Lock order first, then offer.
    // Same lock order is used by DispatchEngine.

    private LockedOffer lockOrderAndOffer(
            UUID riderId,
            UUID offerId
    ) {
        UUID orderId =
                offerRepository.findOrderIdByOfferAndRider(
                        offerId,
                        riderId
                ).orElseThrow(() ->
                        notFound("Offer not found")
                );

        Order order = orderRepository.findByIdForUpdate(orderId)
                .orElseThrow(() -> notFound("Order not found"));

        RiderOffer offer =
                offerRepository.findByIdForUpdate(offerId)
                        .orElseThrow(() ->
                                notFound("Offer not found")
                        );

        if (!riderId.equals(offer.getRiderId())
                || !orderId.equals(offer.getOrderId())) {

            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "Offer does not belong to this rider"
            );
        }

        return new LockedOffer(
                order,
                offer
        );
    }

    // Validate authenticated rider ownership

    private void validateRiderAccess(
            UUID riderId,
            Jwt jwt
    ) {
        if (riderId == null
                || jwt == null
                || !"RIDER".equals(jwt.getClaimAsString("role"))
                || !riderId.toString().equals(jwt.getSubject())) {

            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "Unauthorized rider access"
            );
        }
    }

    private ResponseStatusException conflict(String message) {

        return new ResponseStatusException(
                HttpStatus.CONFLICT,
                message
        );
    }

    private ResponseStatusException notFound(String message) {

        return new ResponseStatusException(
                HttpStatus.NOT_FOUND,
                message
        );
    }

    private record LockedOffer(
            Order order,
            RiderOffer offer
    ) {}
}