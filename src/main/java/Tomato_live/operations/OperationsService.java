package Tomato_live.operations;

import Tomato_live.operations.dto.OperationsOverviewResponse;
import Tomato_live.operations.dto.DispatchMetricsResponse;
import Tomato_live.operations.dto.DelayAnalyticsResponse;

import org.springframework.beans.factory.ObjectProvider;

import org.springframework.stereotype.Service;

import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;


@Service
public class OperationsService {

    private static final ZoneId BUSINESS_ZONE =

            ZoneId.of("Asia/Kolkata");


    private final OperationsRepository repository;

    private final ObjectProvider<RiderCapacityGateway>
            capacityGatewayProvider;


    public OperationsService(

            OperationsRepository repository,

            ObjectProvider<RiderCapacityGateway>
                    capacityGatewayProvider

    ) {

        this.repository = repository;

        this.capacityGatewayProvider =
                capacityGatewayProvider;
    }


    // =====================================================
    // ADMIN OVERVIEW
    // =====================================================

    @Transactional(

            readOnly = true,

            isolation = Isolation.REPEATABLE_READ
    )
    public OperationsOverviewResponse getOverview() {
        return getOverview(Instant.EPOCH);
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public OperationsOverviewResponse getOverview(Instant periodStart) {

        Instant todayStart = LocalDate.now(BUSINESS_ZONE)

                .atStartOfDay(BUSINESS_ZONE)

                .toInstant();


        var orders = repository.getOrderOverview(
                todayStart, periodStart
        );

        var actors = repository.getActorOverview(periodStart);


        long terminalOrders =

                orders.deliveredOrders()

                        + orders.cancelledOrders();


        double deliverySuccessRate = percentage(

                orders.deliveredOrders(),

                terminalOrders
        );


        return new OperationsOverviewResponse(

                orders.totalOrders(),

                orders.placedOrders(),

                orders.acceptedOrders(),

                orders.readyOrders(),

                orders.pickedUpOrders(),

                orders.deliveredOrders(),

                orders.cancelledOrders(),

                orders.activeOrders(),

                orders.paidOrders(),

                orders.refundedOrders(),

                orders.ordersToday(),

                orders.deliveredValue(),

                orders.paidValue(),

                orders.refundedValue(),

                actors.customers(),

                actors.restaurants(),

                actors.riders(),

                deliverySuccessRate,

                Instant.now()
        );
    }


    // =====================================================
    // DISPATCH MONITORING
    // =====================================================

    @Transactional(

            readOnly = true,

            isolation = Isolation.REPEATABLE_READ
    )
    public DispatchMetricsResponse getDispatchMetrics() {
        return getDispatchMetrics(Instant.EPOCH);
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public DispatchMetricsResponse getDispatchMetrics(Instant periodStart) {

        var dispatch = repository.getDispatchOverview(periodStart);

        var actors = repository.getActorOverview();


        RiderCapacitySnapshot capacity =

                getLiveCapacity();


        Long onlineRiders = null;

        Long availableSlots = null;

        Double utilization = null;

        String source = "UNAVAILABLE";


        if (capacity != null) {

            onlineRiders = capacity.onlineRiders();

            availableSlots = capacity.availableSlots();

            utilization = percentage(

                    capacity.occupiedSlots(),

                    capacity.totalSlots()
            );

            source = "LIVE_RIDER_CAPACITY";
        }


        String pressure = calculateDispatchPressure(

                dispatch.waitingOrders(),

                dispatch.oldestWaitingSeconds(),

                availableSlots
        );


        return new DispatchMetricsResponse(

                dispatch.waitingOrders(),

                dispatch.assignedReadyOrders(),

                dispatch.outForDelivery(),

                dispatch.delayedAssignments(),

                Math.max(

                        0,

                        dispatch.oldestWaitingSeconds()
                ),

                round(

                        Math.max(

                                0,

                                dispatch.averageWaitingSeconds()
                        )
                ),

                actors.riders(),

                dispatch.ridersWithActiveOrders(),

                dispatch.activeAssignments(),

                onlineRiders,

                availableSlots,

                utilization,

                pressure,

                source,

                Instant.now()
        );
    }


    // =====================================================
    // DELAY ANALYTICS
    // =====================================================

    @Transactional(

            readOnly = true,

            isolation = Isolation.REPEATABLE_READ
    )
    public DelayAnalyticsResponse getDelayAnalytics(int limit) {
        return getDelayAnalytics(limit, Instant.EPOCH);
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public DelayAnalyticsResponse getDelayAnalytics(
            int limit,
            Instant periodStart
    ) {

        int safeLimit = Math.max(

                1,

                Math.min(100, limit)
        );


        var totals = repository.getDelayTotals(periodStart);

        var reasons = repository.getDelayReasons(periodStart);

        var delayedOrders =

                repository.getDelayedOrders(safeLimit, periodStart);


        double delayPercentage = percentage(

                totals.delayedOrders(),

                totals.monitoredOrders()
        );


        return new DelayAnalyticsResponse(

                totals.monitoredOrders(),

                totals.delayedOrders(),

                delayPercentage,

                reasons,

                delayedOrders,

                "DATABASE_RULE_BASED",

                Instant.now()
        );
    }


    // =====================================================
    // LIVE RIDER CAPACITY
    // =====================================================

    private RiderCapacitySnapshot getLiveCapacity() {

        RiderCapacityGateway gateway =

                capacityGatewayProvider.getIfAvailable();


        if (gateway == null) {

            return null;
        }


        RiderCapacitySnapshot snapshot =

                gateway.getSnapshot();


        if (snapshot == null

                || snapshot.onlineRiders() < 0

                || snapshot.totalSlots() < 0

                || snapshot.occupiedSlots() < 0

                || snapshot.availableSlots() < 0

                || snapshot.occupiedSlots()

                    > snapshot.totalSlots()

                || snapshot.availableSlots()

                    != snapshot.totalSlots()

                       - snapshot.occupiedSlots()) {

            return null;
        }


        return snapshot;
    }


    // =====================================================
    // DISPATCH PRESSURE
    // =====================================================

    private String calculateDispatchPressure(

            long waitingOrders,

            long oldestWaitingSeconds,

            Long availableSlots

    ) {

        if (waitingOrders == 0) {

            return "NORMAL";
        }


        if (oldestWaitingSeconds >= 300) {

            return "CRITICAL";
        }


        if (availableSlots != null) {

            if (availableSlots == 0) {

                return "CRITICAL";
            }


            double ratio =

                    waitingOrders / (double) availableSlots;


            if (ratio >= 2.0) {

                return "CRITICAL";
            }


            if (ratio >= 1.0) {

                return "HIGH";
            }
        }


        if (oldestWaitingSeconds >= 60) {

            return "HIGH";
        }


        if (oldestWaitingSeconds >= 30) {

            return "MODERATE";
        }


        return availableSlots == null

                ? "CAPACITY_UNKNOWN"

                : "NORMAL";
    }


    // =====================================================
    // UTILITY METHODS
    // =====================================================

    private double percentage(

            long numerator,

            long denominator

    ) {

        if (denominator <= 0) {

            return 0.0;
        }


        return round(

                numerator * 100.0 / denominator
        );
    }


    private double round(double value) {

        return Math.round(value * 100.0) / 100.0;
    }


    // =====================================================
    // RIDER CAPACITY INTEGRATION CONTRACT
    // =====================================================

    public interface RiderCapacityGateway {

        RiderCapacitySnapshot getSnapshot();
    }


    public record RiderCapacitySnapshot(

            long onlineRiders,

            long totalSlots,

            long occupiedSlots,

            long availableSlots

    ) {
    }
}