package Tomato_live.dispatch.optimization;

import org.springframework.stereotype.Service;

@Service
public class SurgeDetectionService {

    public SurgeSnapshot analyze(
            int waitingOrders,
            int onlineRiders,
            int availableSlots
    ) {

        if (waitingOrders < 0
                || onlineRiders < 0
                || availableSlots < 0) {

            throw new IllegalArgumentException(
                    "Invalid dispatch metrics"
            );
        }

        double demandRatio =

                waitingOrders / (double) Math.max(
                        1,
                        availableSlots
                );

        SurgeLevel level;

        if (waitingOrders > 0 && availableSlots == 0) {

            level = SurgeLevel.CRITICAL;

        } else if (demandRatio >= 2.0) {

            level = SurgeLevel.CRITICAL;

        } else if (demandRatio >= 1.0) {

            level = SurgeLevel.HIGH;

        } else if (demandRatio >= 0.5) {

            level = SurgeLevel.MODERATE;

        } else {

            level = SurgeLevel.NORMAL;
        }

        double radiusKm = switch (level) {

            case NORMAL -> 3.0;

            case MODERATE -> 5.0;

            case HIGH -> 8.0;

            case CRITICAL -> 12.0;
        };

        return new SurgeSnapshot(

                waitingOrders,

                onlineRiders,

                availableSlots,

                demandRatio,

                level,

                radiusKm
        );
    }


    public enum SurgeLevel {

        NORMAL,

        MODERATE,

        HIGH,

        CRITICAL
    }


    public record SurgeSnapshot(

            int waitingOrders,

            int onlineRiders,

            int availableSlots,

            double demandRatio,

            SurgeLevel level,

            double recommendedRadiusKm

    ) {
    }
}