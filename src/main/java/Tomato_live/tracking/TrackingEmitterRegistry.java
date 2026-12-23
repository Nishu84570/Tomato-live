package Tomato_live.tracking;

import org.springframework.stereotype.Component;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

@Component
public class TrackingEmitterRegistry {

    private final ConcurrentMap<
            UUID,
            TrackingSubscription
            > subscriptions = new ConcurrentHashMap<>();

    public void register(
            TrackingSubscription subscription
    ) {
        subscriptions.put(
                subscription.getSubscriptionId(),
                subscription
        );
    }

    public void remove(
            TrackingSubscription subscription
    ) {
        subscription.markClosed();

        subscriptions.remove(
                subscription.getSubscriptionId(),
                subscription
        );
    }

    public List<TrackingSubscription> findAll() {
        return List.copyOf(subscriptions.values());
    }

    public List<TrackingSubscription> findByOrderId(
            UUID orderId
    ) {
        return subscriptions.values()
                .stream()
                .filter(subscription ->
                        orderId.equals(
                                subscription.getOrderId()
                        )
                )
                .toList();
    }

    public List<TrackingSubscription> findByRiderId(
            UUID riderId
    ) {
        return subscriptions.values()
                .stream()
                .filter(subscription ->
                        riderId.equals(
                                subscription.getRiderId()
                        )
                )
                .toList();
    }

    public int activeConnections() {
        return subscriptions.size();
    }
}