package Tomato_live.tracking;

import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

public final class TrackingSubscription {

    private final UUID subscriptionId;
    private final UUID orderId;
    private final Jwt jwt;
    private final SseEmitter emitter;

    private final AtomicBoolean closed =
            new AtomicBoolean(false);

    private volatile UUID riderId;

    public TrackingSubscription(
            UUID orderId,
            Jwt jwt,
            SseEmitter emitter
    ) {
        this.subscriptionId = UUID.randomUUID();
        this.orderId = orderId;
        this.jwt = jwt;
        this.emitter = emitter;
    }

    public UUID getSubscriptionId() {
        return subscriptionId;
    }

    public UUID getOrderId() {
        return orderId;
    }

    public Jwt getJwt() {
        return jwt;
    }

    public SseEmitter getEmitter() {
        return emitter;
    }

    public UUID getRiderId() {
        return riderId;
    }

    public void setRiderId(UUID riderId) {
        this.riderId = riderId;
    }

    public boolean isClosed() {
        return closed.get();
    }

    public boolean markClosed() {
        return closed.compareAndSet(false, true);
    }
}