package Tomato_live.operations;

import Tomato_live.operations.dto.OperationsOverviewResponse;
import Tomato_live.operations.dto.DispatchMetricsResponse;
import Tomato_live.operations.dto.DelayAnalyticsResponse;

import org.springframework.http.HttpStatus;

import org.springframework.security.access.prepost.PreAuthorize;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import org.springframework.web.server.ResponseStatusException;


@RestController
@RequestMapping("/api/ops")
@PreAuthorize("hasRole('ADMIN')")
public class OperationsController {

    private final OperationsService operationsService;


    public OperationsController(

            OperationsService operationsService

    ) {

        this.operationsService = operationsService;
    }


    // =====================================================
    // ADMIN BUSINESS OVERVIEW
    // =====================================================

    @GetMapping(value = "/overview", params = "!period")
    public OperationsOverviewResponse getOverview() {

        return operationsService.getOverview();
    }


    // =====================================================
    // DISPATCH METRICS
    // =====================================================

    @GetMapping(value = "/dispatch", params = "!period")
    public DispatchMetricsResponse getDispatchMetrics() {

        return operationsService.getDispatchMetrics();
    }


    // =====================================================
    // ORDER DELAY ANALYTICS
    // =====================================================

    @GetMapping(value = "/delays", params = "!period")
    public DelayAnalyticsResponse getDelayAnalytics(

            @RequestParam(defaultValue = "20")
            int limit

    ) {

        if (limit < 1 || limit > 100) {

            throw new ResponseStatusException(

                    HttpStatus.BAD_REQUEST,

                    "Limit must be between 1 and 100"
            );
        }


        return operationsService.getDelayAnalytics(limit);
    }


    @GetMapping(value = "/overview", params = "period")
    public OperationsOverviewResponse getPeriodOverview(
            @RequestParam String period
    ) {
        return operationsService.getOverview(
                OperationsPeriods.start(period)
        );
    }

    @GetMapping(value = "/dispatch", params = "period")
    public DispatchMetricsResponse getPeriodDispatch(
            @RequestParam String period
    ) {
        return operationsService.getDispatchMetrics(
                OperationsPeriods.start(period)
        );
    }

    @GetMapping(value = "/delays", params = "period")
    public DelayAnalyticsResponse getPeriodDelays(
            @RequestParam String period,
            @RequestParam(defaultValue = "20") int limit
    ) {
        if (limit < 1 || limit > 100) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Limit must be between 1 and 100"
            );
        }

        return operationsService.getDelayAnalytics(
                limit,
                OperationsPeriods.start(period)
        );
    }
}