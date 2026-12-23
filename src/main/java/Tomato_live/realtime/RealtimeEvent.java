package Tomato_live.realtime;

import java.time.Instant;

import java.util.Map;
import java.util.Objects;
import java.util.UUID;


public record RealtimeEvent(

        UUID eventId,

        RealtimeEventType type,

        UUID recipientId,

        UUID orderId,

        Instant occurredAt,

        int version,

        Map<String, Object> payload

) {

    public RealtimeEvent {

        Objects.requireNonNull(
                eventId,
                "Event ID is required"
        );

        Objects.requireNonNull(
                type,
                "Event type is required"
        );

        Objects.requireNonNull(
                occurredAt,
                "Event timestamp is required"
        );

        if (version != 1) {

            throw new IllegalArgumentException(
                    "Unsupported event version"
            );
        }

        if (recipientId == null
                && type != RealtimeEventType
                        .DISPATCH_PRESSURE_CHANGED) {

            throw new IllegalArgumentException(
                    "Recipient ID is required"
            );
        }

        payload = payload == null

                ? Map.of()

                : Map.copyOf(payload);
    }


    public static RealtimeEvent create(

            RealtimeEventType type,

            UUID recipientId,

            UUID orderId,

            Map<String, Object> payload

    ) {

        return new RealtimeEvent(

                UUID.randomUUID(),

                type,

                recipientId,

                orderId,

                Instant.now(),

                1,

                payload
        );
    }
}