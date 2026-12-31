package Tomato_live.email;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

@Service
public class EmailDailyQuota {

    private final JdbcTemplate jdbc;
    private final int limit;

    public EmailDailyQuota(
            JdbcTemplate jdbc,
            @Value("${tomato.email.daily-send-limit:250}")
            int limit
    ) {

        this.jdbc = jdbc;
        this.limit = Math.max(1, Math.min(limit, 280));
    }

    public boolean tryReserve() {

        return jdbc.update("""
                UPDATE email_send_budget
                SET reservations = ARRAY(
                    SELECT sent_at
                    FROM unnest(reservations) AS r(sent_at)
                    WHERE sent_at > statement_timestamp()
                        - INTERVAL '24 hours'
                ) || ARRAY[statement_timestamp()]
                WHERE id = 1
                  AND cardinality(ARRAY(
                      SELECT sent_at
                      FROM unnest(reservations) AS r(sent_at)
                      WHERE sent_at > statement_timestamp()
                          - INTERVAL '24 hours'
                  )) < ?
                """,
                limit
        ) == 1;
    }

    public boolean hasCapacity() {

        return Boolean.TRUE.equals(
                jdbc.queryForObject("""
                        SELECT cardinality(ARRAY(
                            SELECT sent_at
                            FROM unnest(reservations) AS r(sent_at)
                            WHERE sent_at > statement_timestamp()
                                - INTERVAL '24 hours'
                        )) < ?
                        FROM email_send_budget
                        WHERE id = 1
                        """,
                        Boolean.class,
                        limit
                )
        );
    }
}