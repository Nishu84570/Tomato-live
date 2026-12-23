package Tomato_live.tracking;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.http.MediaType;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;

import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import Tomato_live.tracking.dto.TrackingResponse;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.time.Instant;
import java.time.Duration;
import java.util.UUID;

@Service
public class TrackingBroadcastService {

    private static final Logger log =
            LoggerFactory.getLogger(
                    TrackingBroadcastService.class
            );

    private static final long SSE_TIMEOUT =
            Duration.ofMinutes(30).toMillis();

    private final TrackingService trackingService;

    private final TrackingEmitterRegistry registry;

    private final JsonMapper jsonMapper;

    public TrackingBroadcastService(
            TrackingService trackingService,
            TrackingEmitterRegistry registry,
            JsonMapper jsonMapper
    ) {
        this.trackingService = trackingService;
        this.registry = registry;
        this.jsonMapper = jsonMapper;
    }

    public SseEmitter subscribe(
            UUID orderId,
            Jwt jwt
    ) {

        // Order existence and authorization verification
        TrackingResponse initialResponse =
                trackingService.getTracking(orderId, jwt);

        SseEmitter emitter =
                new SseEmitter(SSE_TIMEOUT);

        TrackingSubscription subscription =
                new TrackingSubscription(
                        orderId,
                        jwt,
                        emitter
                );

        emitter.onCompletion(
                () -> registry.remove(subscription)
        );

        emitter.onTimeout(
                () -> close(subscription)
        );

        emitter.onError(
                error -> registry.remove(subscription)
        );

        synchronized (subscription) {

            registry.register(subscription);

            try {

                sendTracking(
                        subscription,
                        initialResponse
                );

            } catch (IOException | IllegalStateException ex) {

                close(subscription);
            }
        }

        return emitter;
    }

    public void onLocationEvent(byte[] body) {

        try {

            TrackingLocationEvent event =
                    jsonMapper.readValue(
                            body,
                            TrackingLocationEvent.class
                    );

            if (event.riderId() == null) {
                return;
            }

            for (TrackingSubscription subscription :
                    registry.findByRiderId(event.riderId())) {

                refresh(subscription);
            }

        } catch (Exception ex) {

            log.warn(
                    "Unable to process rider location event",
                    ex
            );
        }
    }

    @Scheduled(fixedDelay = 2000)
    public void refreshActiveSubscriptions() {

        for (TrackingSubscription subscription :
                registry.findAll()) {

            refresh(subscription);
        }
    }

    private void refresh(
            TrackingSubscription subscription
    ) {

        synchronized (subscription) {

            if (subscription.isClosed()) {
                return;
            }

            if (isTokenExpired(subscription.getJwt())) {

                close(subscription);
                return;
            }

            try {

                TrackingResponse response =
                        trackingService.getTracking(
                                subscription.getOrderId(),
                                subscription.getJwt()
                        );

                sendTracking(subscription, response);

            } catch (Exception ex) {

                log.debug(
                        "Tracking connection closed for order {}",
                        subscription.getOrderId(),
                        ex
                );

                close(subscription);
            }
        }
    }

    private void sendTracking(
            TrackingSubscription subscription,
            TrackingResponse response
    ) throws IOException {

        if (subscription.isClosed()) {
            return;
        }

        subscription.setRiderId(response.riderId());

        subscription.getEmitter().send(

                SseEmitter.event()
                        .name("tracking")
                        .id(UUID.randomUUID().toString())
                        .reconnectTime(3000L)
                        .data(
                                response,
                                MediaType.APPLICATION_JSON
                        )
        );

        if (isTerminalStatus(response)) {

            close(subscription);
        }
    }

    private boolean isTerminalStatus(
            TrackingResponse response
    ) {

        String status = response.status().name();

        return "DELIVERED".equals(status)
                || "CANCELLED".equals(status);
    }

    private boolean isTokenExpired(Jwt jwt) {

        Instant expiresAt = jwt.getExpiresAt();

        return expiresAt == null
                || !expiresAt.isAfter(Instant.now());
    }

    private void close(
            TrackingSubscription subscription
    ) {

        if (subscription.markClosed()) {

            registry.remove(subscription);

            try {

                subscription.getEmitter().complete();

            } catch (IllegalStateException ignored) {

                // Connection already completed.
            }
        }
    }
}