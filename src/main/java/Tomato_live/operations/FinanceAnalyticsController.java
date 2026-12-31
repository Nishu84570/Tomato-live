package Tomato_live.operations;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.util.List;

@RestController
@RequestMapping("/api/ops/finance")
@PreAuthorize("hasRole('ADMIN')")
public class FinanceAnalyticsController {

    private final JdbcTemplate jdbc;

    public FinanceAnalyticsController(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @GetMapping
    public List<FinancePeriod> getFinance() {

        return jdbc.query("""
                WITH periods AS (
                    SELECT
                        period_key,
                        sort_order,
                        date_trunc(
                            time_unit,
                            CURRENT_TIMESTAMP
                                AT TIME ZONE 'Asia/Kolkata'
                        ) AT TIME ZONE 'Asia/Kolkata'
                            AS start_at
                    FROM (
                        VALUES
                            ('DAILY', 'day', 1),
                            ('WEEKLY', 'week', 2),
                            ('MONTHLY', 'month', 3),
                            ('YEARLY', 'year', 4)
                    ) AS p(period_key, time_unit, sort_order)
                ),

                bounds AS (
                    SELECT MIN(start_at) AS earliest
                    FROM periods
                ),

                events AS (
                    SELECT
                        paid_at AS event_at,
                        total AS amount,
                        'PAYMENT' AS kind
                    FROM orders
                    WHERE paid_at >= (SELECT earliest FROM bounds)
                      AND payment_status IN ('SUCCEEDED', 'REFUNDED')

                    UNION ALL

                    SELECT
                        refunded_at,
                        amount,
                        'REFUND'
                    FROM wallet_order_payments
                    WHERE refunded_at >= (SELECT earliest FROM bounds)

                    UNION ALL

                    SELECT
                        refunded_at,
                        amount,
                        'REFUND'
                    FROM mock_payment_refunds
                    WHERE refunded_at >= (SELECT earliest FROM bounds)

                    UNION ALL

                    SELECT
                        cancelled_at,
                        total,
                        'CANCELLATION'
                    FROM orders
                    WHERE cancelled_at >= (SELECT earliest FROM bounds)
                      AND status = 'CANCELLED'
                )

                SELECT
                    p.period_key,

                    COUNT(*) FILTER (
                        WHERE e.kind = 'PAYMENT'
                    ) AS paid_orders,

                    COUNT(*) FILTER (
                        WHERE e.kind = 'REFUND'
                    ) AS refunded_orders,

                    COUNT(*) FILTER (
                        WHERE e.kind = 'CANCELLATION'
                    ) AS cancelled_orders,

                    COALESCE(SUM(e.amount) FILTER (
                        WHERE e.kind = 'PAYMENT'
                    ), 0) AS gross_revenue,

                    COALESCE(SUM(e.amount) FILTER (
                        WHERE e.kind = 'REFUND'
                    ), 0) AS refunds,

                    COALESCE(SUM(e.amount) FILTER (
                        WHERE e.kind = 'CANCELLATION'
                    ), 0) AS cancelled_value

                FROM periods p
                LEFT JOIN events e
                    ON e.event_at >= p.start_at
                   AND e.event_at <= CURRENT_TIMESTAMP

                GROUP BY p.period_key, p.sort_order
                ORDER BY p.sort_order
                """,
                (rs, row) -> {

                    BigDecimal gross =
                            rs.getBigDecimal("gross_revenue");

                    BigDecimal refunds =
                            rs.getBigDecimal("refunds");

                    return new FinancePeriod(
                            rs.getString("period_key"),
                            rs.getLong("paid_orders"),
                            rs.getLong("refunded_orders"),
                            rs.getLong("cancelled_orders"),
                            gross,
                            refunds,
                            gross.subtract(refunds),
                            rs.getBigDecimal("cancelled_value"),
                            null,
                            false
                    );
                }
        );
    }

    public record FinancePeriod(
            String period,
            long paidOrders,
            long refundedOrders,
            long cancelledOrders,
            BigDecimal grossRevenue,
            BigDecimal refunds,
            BigDecimal netRevenue,
            BigDecimal cancelledOrderValue,
            BigDecimal profitLoss,
            boolean expenseDataAvailable
    ) {
    }
}