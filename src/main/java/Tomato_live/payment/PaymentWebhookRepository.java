package Tomato_live.payment;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

public interface PaymentWebhookRepository
        extends JpaRepository<PaymentWebhookEvent, String> {

    Optional<PaymentWebhookEvent> findByOrderId(
            UUID orderId
    );

    boolean existsByOrderId(UUID orderId);


    // Atomic insert with duplicate protection

    @Modifying
    @Query(
            value = """
                    INSERT INTO payment_webhook_events (

                        event_id,

                        event_type,

                        order_id,

                        amount,

                        payload_hash,

                        signature_timestamp,

                        processed_at

                    )

                    VALUES (

                        :eventId,

                        :eventType,

                        :orderId,

                        :amount,

                        :payloadHash,

                        :signatureTimestamp,

                        :processedAt

                    )

                    ON CONFLICT DO NOTHING
                    """,

            nativeQuery = true
    )
    int insertIfAbsent(

            @Param("eventId")
            String eventId,

            @Param("eventType")
            String eventType,

            @Param("orderId")
            UUID orderId,

            @Param("amount")
            BigDecimal amount,

            @Param("payloadHash")
            String payloadHash,

            @Param("signatureTimestamp")
            long signatureTimestamp,

            @Param("processedAt")
            Instant processedAt
    );
}