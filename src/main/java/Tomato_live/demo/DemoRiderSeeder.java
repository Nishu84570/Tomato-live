package Tomato_live.demo;

import Tomato_live.simulation.SimulatedRiderRepository;
import Tomato_live.simulation.SimulationProperties;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Service
public class DemoRiderSeeder {

    private static final Logger log =

            LoggerFactory.getLogger(
                    DemoRiderSeeder.class
            );


    private static final double EARTH_RADIUS_KM =

            6371.0088;


    private final DemoProperties properties;

    private final SimulationProperties simulationProperties;

    private final DemoActorRepository actorRepository;

    private final SimulatedRiderRepository simulatedRiderRepository;


    public DemoRiderSeeder(

            DemoProperties properties,

            SimulationProperties simulationProperties,

            DemoActorRepository actorRepository,

            SimulatedRiderRepository simulatedRiderRepository

    ) {

        this.properties = properties;

        this.simulationProperties = simulationProperties;

        this.actorRepository = actorRepository;

        this.simulatedRiderRepository = simulatedRiderRepository;
    }


    @Transactional
    public int seedRiders() {

        if (!properties.isEnabled()) {

            return 0;
        }


        validateConfiguration();

        actorRepository.acquireProvisioningLock();


        int riderCount = properties.getRiderCount();

        int provisioned = 0;


        for (int i = 0; i < riderCount; i++) {

            String key = String.format(
                    java.util.Locale.ROOT,
                    "%03d",
                    i + 1
            );


            String email =

                    "demo-rider-"

                    + key

                    + "@tomato.invalid";


            double bearing =

                    2 * Math.PI * i / riderCount;


            double distanceKm =

                    properties.getRiderRadiusKm()

                    * Math.sqrt(

                            (i + 1.0) / riderCount
                    );


            Coordinates location = calculateLocation(

                    properties.getCenterLat(),

                    properties.getCenterLng(),

                    distanceKm,

                    bearing
            );


            UUID riderId = actorRepository.ensureRider(

                    new DemoActorRepository.RiderSpec(

                            key,

                            email,

                            "Tomato Rider " + (i + 1),

                            location.lat(),

                            location.lng(),

                            1
                    )
            );


            simulatedRiderRepository.register(

                    riderId,

                    location.lat(),

                    location.lng(),

                    properties.getRiderSpeedKmh()
            );


            boolean enableSimulation =

                    properties.isAutoEnableRiders()

                    && simulationProperties.isEnabled();


            boolean updated =

                    simulatedRiderRepository.setEnabled(

                            riderId,

                            enableSimulation
                    );


            if (!updated) {

                throw new IllegalStateException(

                        "Unable to configure demo rider "

                                + riderId
                );
            }


            provisioned++;


            log.info(

                    "Demo rider provisioned: {}",

                    riderId
            );
        }


        return provisioned;
    }


    private Coordinates calculateLocation(

            double centerLat,

            double centerLng,

            double distanceKm,

            double bearing

    ) {

        double lat1 = Math.toRadians(centerLat);

        double lng1 = Math.toRadians(centerLng);

        double angularDistance =

                distanceKm / EARTH_RADIUS_KM;


        double lat2 = Math.asin(

                Math.sin(lat1)

                        * Math.cos(angularDistance)

                        + Math.cos(lat1)

                        * Math.sin(angularDistance)

                        * Math.cos(bearing)
        );


        double lng2 = lng1 + Math.atan2(

                Math.sin(bearing)

                        * Math.sin(angularDistance)

                        * Math.cos(lat1),

                Math.cos(angularDistance)

                        - Math.sin(lat1)

                        * Math.sin(lat2)
        );


        double normalizedLng =

                ((Math.toDegrees(lng2) + 540) % 360)

                        - 180;


        return new Coordinates(

                Math.toDegrees(lat2),

                normalizedLng
        );
    }


    private void validateConfiguration() {

        int count = properties.getRiderCount();

        double radius = properties.getRiderRadiusKm();

        double speed = properties.getRiderSpeedKmh();

        double lat = properties.getCenterLat();

        double lng = properties.getCenterLng();


        if (count < 0 || count > 500

                || !Double.isFinite(radius)

                || radius <= 0

                || radius > 50

                || !Double.isFinite(speed)

                || speed <= 0

                || speed > 100

                || !Double.isFinite(lat)

                || !Double.isFinite(lng)

                || Math.abs(lat) > 90

                || Math.abs(lng) > 180) {

            throw new IllegalArgumentException(

                    "Invalid demo rider configuration"
            );
        }
    }


    private record Coordinates(

            double lat,

            double lng

    ) {
    }
}