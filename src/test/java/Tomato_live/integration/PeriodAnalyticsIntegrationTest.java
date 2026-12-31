package Tomato_live.integration;

import Tomato_live.operations.FinanceAnalyticsController;
import Tomato_live.operations.OperationsPeriods;
import Tomato_live.operations.OperationsRepository;

import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class PeriodAnalyticsIntegrationTest
        extends IntegrationTestConfiguration {

    @Test
    void periodStartDatesHaveCorrectOrder() {

        Instant daily = OperationsPeriods.start("DAILY");
        Instant weekly = OperationsPeriods.start("WEEKLY");
        Instant monthly = OperationsPeriods.start("MONTHLY");
        Instant yearly = OperationsPeriods.start("YEARLY");

        assertFalse(daily.isBefore(weekly));
        assertFalse(daily.isBefore(monthly));
        assertFalse(monthly.isBefore(yearly));

        assertThrows(
                ResponseStatusException.class,
                () -> OperationsPeriods.start("INVALID")
        );
    }

    @Test
    void olderOrdersAreExcludedFromDailyStatistics() {

        transaction.executeWithoutResult(tx -> {

            var repository = new OperationsRepository(jdbc);

            Instant today = OperationsPeriods.start("DAILY");

            long dailyBefore = repository
                    .getOrderOverview(today, today)
                    .totalOrders();

            long allBefore = repository
                    .getOrderOverview(today)
                    .totalOrders();

            UUID customer = createCustomer();
            UUID restaurant = createRestaurant();

            createOrder(
                    customer, restaurant,
                    UUID.randomUUID().toString(),
                    false
            );

            UUID olderOrder = createOrder(
                    customer, restaurant,
                    UUID.randomUUID().toString(),
                    false
            );

            jdbc.update("""
                    UPDATE orders
                    SET created_at =
                        CURRENT_TIMESTAMP - INTERVAL '400 days'
                    WHERE id = ?
                    """, olderOrder);

            assertEquals(
                    dailyBefore + 1,
                    repository.getOrderOverview(today, today)
                            .totalOrders()
            );

            assertEquals(
                    allBefore + 2,
                    repository.getOrderOverview(today)
                            .totalOrders()
            );

            tx.setRollbackOnly();
        });
    }

    @Test
    void allPeriodQueriesExecuteSuccessfully() {

        var repository = new OperationsRepository(jdbc);

        for (String period : new String[]{
                "DAILY", "WEEKLY", "MONTHLY", "YEARLY"
        }) {

            Instant start = OperationsPeriods.start(period);

            assertNotNull(repository.getActorOverview(start));
            assertNotNull(repository.getDispatchOverview(start));
            assertNotNull(repository.getDelayTotals(start));
            assertNotNull(repository.getDelayReasons(start));
            assertNotNull(repository.getDelayedOrders(10, start));
        }
    }

    @Test
    void financialNetRevenueMatchesRecordedPaymentsMinusRefunds() {

        var result =
                new FinanceAnalyticsController(jdbc).getFinance();

        assertEquals(4, result.size());

        for (var period : result) {

            assertEquals(
                    0,
                    period.grossRevenue()
                            .subtract(period.refunds())
                            .compareTo(period.netRevenue())
            );

            assertFalse(period.expenseDataAvailable());
            assertNull(period.profitLoss());
        }
    }
}