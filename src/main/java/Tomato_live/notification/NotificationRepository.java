package Tomato_live.notification;

import Tomato_live.notification.dto.NotificationResponse;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import java.time.OffsetDateTime;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public class NotificationRepository {

    private final JdbcTemplate jdbc;

    private static final String VISIBLE_TYPES = """
            notification_type IN (
                'ACCOUNT_SIGNED_IN',
                'PAYMENT_SUCCEEDED',
                'ORDER_ARRIVED',
                'ORDER_DELIVERED',
                'DAILY_CHECK_IN_REWARD',
                'WEEKLY_REWARD_CREDITED',
                'QUIZ_REWARD'
            )
            """;

    public NotificationRepository(
            JdbcTemplate jdbc
    ) {
        this.jdbc = jdbc;
    }


    // CREATE NOTIFICATION

    public Optional<NotificationResponse> insert(

            UUID recipientId,
            NotificationType type,
            String title,
            String message,
            UUID orderId,
            String eventKey

    ) {

        if (type == null || !type.isCustomerVisible()) {
            return Optional.empty();
        }

        if (orderId != null) {

            if (type == NotificationType.PAYMENT_SUCCEEDED
                    || type == NotificationType.ORDER_ARRIVED
                    || type == NotificationType.ORDER_DELIVERED) {

                eventKey = type.name() + ":" + orderId;
            }
        }

        return jdbc.query(

                """
                INSERT INTO notifications (
                    recipient_id,
                    notification_type,
                    title,
                    message,
                    order_id,
                    event_key
                )
                VALUES (?, ?, ?, ?, ?, ?)

                ON CONFLICT (
                    recipient_id,
                    event_key
                )
                DO NOTHING

                RETURNING *
                """,

                NOTIFICATION_MAPPER,

                recipientId,
                type.name(),
                title,
                message,
                orderId,
                eventKey

        ).stream().findFirst();
    }


    // NOTIFICATION HISTORY

    public List<NotificationResponse> findByRecipient(

            UUID recipientId,
            int limit,
            long offset,
            boolean unreadOnly

    ) {

        return jdbc.query(

                """
                SELECT *
                FROM notifications

                WHERE recipient_id = ?

                  AND %s

                  AND (
                      ? = FALSE
                      OR read_at IS NULL
                  )

                ORDER BY created_at DESC, id DESC

                LIMIT ?
                OFFSET ?
                """.formatted(VISIBLE_TYPES),

                NOTIFICATION_MAPPER,

                recipientId,
                unreadOnly,
                limit,
                offset
        );
    }


    // COUNT NOTIFICATIONS

    public long countByRecipient(

            UUID recipientId,
            boolean unreadOnly

    ) {

        Long count = jdbc.queryForObject(

                """
                SELECT COUNT(*)
                FROM notifications

                WHERE recipient_id = ?

                  AND %s

                  AND (
                      ? = FALSE
                      OR read_at IS NULL
                  )
                """.formatted(VISIBLE_TYPES),

                Long.class,

                recipientId,
                unreadOnly
        );

        return count == null ? 0 : count;
    }


    // FIND SINGLE NOTIFICATION

    public Optional<NotificationResponse> findById(

            UUID notificationId,
            UUID recipientId

    ) {

        return jdbc.query(

                """
                SELECT *
                FROM notifications

                WHERE id = ?

                  AND recipient_id = ?

                  AND %s
                """.formatted(VISIBLE_TYPES),

                NOTIFICATION_MAPPER,

                notificationId,
                recipientId

        ).stream().findFirst();
    }


    // MARK AS READ

    public Optional<NotificationResponse> markAsRead(

            UUID notificationId,
            UUID recipientId

    ) {

        return jdbc.query(

                """
                UPDATE notifications

                SET read_at = COALESCE(
                    read_at,
                    clock_timestamp()
                )

                WHERE id = ?

                  AND recipient_id = ?

                  AND %s

                RETURNING *
                """.formatted(VISIBLE_TYPES),

                NOTIFICATION_MAPPER,

                notificationId,
                recipientId

        ).stream().findFirst();
    }


    // MARK ALL AS READ

    public int markAllAsRead(
            UUID recipientId
    ) {

        return jdbc.update(

                """
                UPDATE notifications

                SET read_at = clock_timestamp()

                WHERE recipient_id = ?

                  AND %s

                  AND read_at IS NULL
                """.formatted(VISIBLE_TYPES),

                recipientId
        );
    }


    // DELETE NOTIFICATION

    public boolean delete(

            UUID notificationId,
            UUID recipientId

    ) {

        return jdbc.update(

                """
                DELETE FROM notifications

                WHERE id = ?

                  AND recipient_id = ?

                  AND %s
                """.formatted(VISIBLE_TYPES),

                notificationId,
                recipientId

        ) == 1;
    }


    // ROW MAPPER

    private static final RowMapper<NotificationResponse>
            NOTIFICATION_MAPPER = (rs, rowNum) -> {

        OffsetDateTime readAt = rs.getObject(
                "read_at",
                OffsetDateTime.class
        );

        OffsetDateTime createdAt = rs.getObject(
                "created_at",
                OffsetDateTime.class
        );

        return new NotificationResponse(

                rs.getObject("id", UUID.class),

                NotificationType.valueOf(
                        rs.getString("notification_type")
                ),

                rs.getString("title"),

                rs.getString("message"),

                rs.getObject("order_id", UUID.class),

                readAt != null,

                readAt == null
                        ? null
                        : readAt.toInstant(),

                createdAt.toInstant()
        );
    };
}