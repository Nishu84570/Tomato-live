package Tomato_live.payment;

import jakarta.persistence.*;

import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "payment_webhook_events")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class PaymentWebhookEvent {

    @Id
    @Column(name = "event_id", length = 180)
    private String eventId;

    @Column(
            name = "event_type",
            nullable = false,
            length = 40
    )
    private String eventType;

    @Column(name = "order_id", nullable = false)
    private UUID orderId;

    @Column(
            nullable = false,
            precision = 12,
            scale = 2
    )
    private BigDecimal amount;

    @Column(
            name = "payload_hash",
            nullable = false,
            length = 64
    )
    private String payloadHash;

    @Column(
            name = "signature_timestamp",
            nullable = false
    )
    private long signatureTimestamp;

    @Column(name = "processed_at", nullable = false)
    private Instant processedAt;

    public PaymentWebhookEvent(

            String eventId,

            String eventType,

            UUID orderId,

            BigDecimal amount,

            String payloadHash,

            long signatureTimestamp,

            Instant processedAt

    ) {

        this.eventId = eventId;

        this.eventType = eventType;

        this.orderId = orderId;

        this.amount = amount;

        this.payloadHash = payloadHash;

        this.signatureTimestamp = signatureTimestamp;

        this.processedAt = processedAt;
    }
}