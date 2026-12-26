package Tomato_live.order;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.UUID;

@Component
public class DeliveryConfirmationTimeoutWorker {

    private static final Logger log =
            LoggerFactory.getLogger(DeliveryConfirmationTimeoutWorker.class);

    private final JdbcTemplate jdbc;
    private final OrderService orderService;

    public DeliveryConfirmationTimeoutWorker(
            JdbcTemplate jdbc,
            OrderService orderService
    ) {
        this.jdbc = jdbc;
        this.orderService = orderService;
    }

    @Scheduled(
            fixedDelayString = "${tomato.delivery.confirmation.sweep-millis:5000}",
            initialDelay = 10000
    )
    public void expirePendingConfirmations() {

        List<UUID> orderIds = jdbc.queryForList(
                """
                SELECT dc.order_id
                FROM delivery_confirmations dc
                JOIN orders o ON o.id = dc.order_id
                JOIN users rider ON rider.id = dc.rider_id
                JOIN users restaurant ON restaurant.id = o.restaurant_id
                WHERE dc.verified_at IS NULL
                  AND dc.expired_at IS NULL
                  AND dc.expires_at <= clock_timestamp()
                  AND o.status = 'PICKED_UP'
                  AND o.payment_status = 'SUCCEEDED'
                  AND o.auto_managed = TRUE
                  AND o.rider_id = dc.rider_id
                  AND rider.role = 'RIDER'
                  AND rider.email LIKE 'demo-rider-%@tomato.invalid'
                  AND restaurant.role = 'RESTAURANT'
                  AND restaurant.email LIKE 'demo-restaurant-%@tomato.invalid'
                ORDER BY dc.expires_at, dc.order_id
                LIMIT 25
                """,
                UUID.class
        );

        for (UUID orderId : orderIds) {

            try {
                if (orderService.expireUnconfirmedDelivery(orderId)) {
                    log.info(
                            "Delivery confirmation expired: orderId={}",
                            orderId
                    );
                }
            } catch (Exception exception) {
                log.error(
                        "Delivery timeout processing failed: orderId={}",
                        orderId,
                        exception
                );
            }
        }
    }
}