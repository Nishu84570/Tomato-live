package Tomato_live.common;

public final class GeoDistanceUtil {

    private static final double EARTH_RADIUS_KM = 6371.0088;

    private GeoDistanceUtil() {
    }


    public static double distanceInKm(

            double lat1,

            double lng1,

            double lat2,

            double lng2

    ) {

        double latitudeDifference =
                Math.toRadians(lat2 - lat1);

        double longitudeDifference =
                Math.toRadians(lng2 - lng1);

        double firstLatitude =
                Math.toRadians(lat1);

        double secondLatitude =
                Math.toRadians(lat2);

        double a =

                Math.pow(
                        Math.sin(latitudeDifference / 2),
                        2
                )

                        +

                        Math.cos(firstLatitude)

                                * Math.cos(secondLatitude)

                                * Math.pow(

                                Math.sin(
                                        longitudeDifference / 2
                                ),

                                2
                        );

        a = Math.max(0, Math.min(1, a));

        double c = 2 * Math.asin(
                Math.sqrt(a)
        );

        return EARTH_RADIUS_KM * c;
    }
}