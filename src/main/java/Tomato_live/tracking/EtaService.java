package Tomato_live.tracking;

import Tomato_live.common.GeoDistanceUtil;

import Tomato_live.order.Order;
import Tomato_live.order.PaymentStatus;

import Tomato_live.restaurant.RestaurantProfileRepository;

import Tomato_live.rider.RiderLocationService.RiderLocation;

import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

@Service
public class EtaService {

    private static final double AVERAGE_SPEED_KMPH = 20.0;

    private static final double ROAD_DISTANCE_FACTOR = 1.25;

    private static final long DISPATCH_BUFFER_SECONDS = 180;

    private static final long PICKUP_BUFFER_SECONDS = 120;

    private static final long DEFAULT_PREPARATION_SECONDS = 600;

    private final RestaurantProfileRepository restaurantRepository;


    public EtaService(

            RestaurantProfileRepository restaurantRepository

    ) {

        this.restaurantRepository = restaurantRepository;
    }


    public EtaEstimate calculate(

            Order order,

            Optional<RiderLocation> riderLocation,

            Instant now

    ) {

        double restaurantToCustomer = roadDistance(

                order.getPickupLat(),

                order.getPickupLng(),

                order.getDeliveryLat(),

                order.getDeliveryLng()
        );


        return switch (order.getStatus()) {

            case PLACED -> {

                if (order.getPaymentStatus()
                        != PaymentStatus.SUCCEEDED) {

                    yield unknown("PAYMENT_PENDING");
                }

                yield estimate(

                        preparationSeconds(order)

                                + DISPATCH_BUFFER_SECONDS

                                + PICKUP_BUFFER_SECONDS

                                + travelSeconds(restaurantToCustomer),

                        restaurantToCustomer,

                        now,

                        "ESTIMATED_PREPARATION"
                );
            }


            case ACCEPTED -> {

                long remainingPreparation;

                if (order.getPreparationDueAt() != null) {

                    remainingPreparation = Math.max(

                            60,

                            Duration.between(

                                    now,

                                    order.getPreparationDueAt()

                            ).getSeconds()
                    );

                } else {

                    remainingPreparation =
                            preparationSeconds(order);
                }

                yield estimate(

                        remainingPreparation

                                + DISPATCH_BUFFER_SECONDS

                                + PICKUP_BUFFER_SECONDS

                                + travelSeconds(restaurantToCustomer),

                        restaurantToCustomer,

                        now,

                        "ESTIMATED_PREPARATION"
                );
            }


            case READY -> {

                if (order.getRiderId() == null) {

                    yield estimate(

                            DISPATCH_BUFFER_SECONDS

                                    + PICKUP_BUFFER_SECONDS

                                    + travelSeconds(
                                    restaurantToCustomer
                            ),

                            restaurantToCustomer,

                            now,

                            "WAITING_FOR_RIDER"
                    );
                }

                if (riderLocation.isEmpty()

                        || !riderLocation.get().online()) {

                    yield unknown(
                            "RIDER_LOCATION_UNAVAILABLE"
                    );
                }

                RiderLocation rider = riderLocation.get();

                double riderToRestaurant = roadDistance(

                        rider.lat(),

                        rider.lng(),

                        order.getPickupLat(),

                        order.getPickupLng()
                );

                double remainingDistance =

                        riderToRestaurant

                                + restaurantToCustomer;

                yield estimate(

                        travelSeconds(remainingDistance)

                                + PICKUP_BUFFER_SECONDS,

                        remainingDistance,

                        now,

                        "LIVE_PICKUP_ESTIMATE"
                );
            }


            case PICKED_UP -> {

                if (riderLocation.isEmpty()

                        || !riderLocation.get().online()) {

                    yield unknown(
                            "RIDER_LOCATION_UNAVAILABLE"
                    );
                }

                RiderLocation rider = riderLocation.get();

                double distance = roadDistance(

                        rider.lat(),

                        rider.lng(),

                        order.getDeliveryLat(),

                        order.getDeliveryLng()
                );

                yield estimate(

                        Math.max(
                                30,
                                travelSeconds(distance)
                        ),

                        distance,

                        now,

                        "LIVE_DELIVERY_ESTIMATE"
                );
            }


            case DELIVERED -> new EtaEstimate(

                    0L,

                    0,

                    0.0,

                    order.getDeliveredAt(),

                    "DELIVERED"
            );


            case CANCELLED -> unknown("CANCELLED");
        };
    }


    private long preparationSeconds(Order order) {

        return restaurantRepository

                .findById(order.getRestaurantId())

                .map(restaurant ->

                        (long) restaurant.getDefaultPrepSeconds()
                )

                .orElse(DEFAULT_PREPARATION_SECONDS);
    }


    private double roadDistance(

            double lat1,

            double lng1,

            double lat2,

            double lng2

    ) {

        return GeoDistanceUtil.distanceInKm(

                lat1,

                lng1,

                lat2,

                lng2

        ) * ROAD_DISTANCE_FACTOR;
    }


    private long travelSeconds(double distanceKm) {

        return (long) Math.ceil(

                (distanceKm / AVERAGE_SPEED_KMPH)

                        * 3600
        );
    }


    private EtaEstimate estimate(

            long seconds,

            double distanceKm,

            Instant now,

            String source

    ) {

        int minutes = (int) Math.ceil(

                seconds / 60.0
        );

        double roundedDistance =

                Math.round(distanceKm * 100.0) / 100.0;

        return new EtaEstimate(

                seconds,

                minutes,

                roundedDistance,

                now.plusSeconds(seconds),

                source
        );
    }


    private EtaEstimate unknown(String reason) {

        return new EtaEstimate(

                null,

                null,

                null,

                null,

                reason
        );
    }


    public record EtaEstimate(

            Long seconds,

            Integer minutes,

            Double distanceKm,

            Instant estimatedDeliveryAt,

            String source

    ) {
    }
}