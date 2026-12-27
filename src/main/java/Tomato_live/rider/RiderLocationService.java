package Tomato_live.rider;

import Tomato_live.rider.dto.LocationRequest;
import Tomato_live.simulation.SimulatedRiderRepository.IdleTickBatch;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.Optional;
import java.util.UUID;

@Service
public class RiderLocationService {

    private static final String GEO_KEY =
            "tomato:riders:geo";

    private static final String LAST_SEEN_KEY =
            "tomato:riders:last_seen";

    private static final String LOCATION_CHANNEL =
            "tomato:riders:location_events";

    private final StringRedisTemplate redisTemplate;
    private final RiderProfileRepository riderRepository;
    private final long offlineSeconds;

    public RiderLocationService(
            StringRedisTemplate redisTemplate,
            RiderProfileRepository riderRepository,

            @Value("${tomato.dispatch.rider-offline-seconds:60}")
            long offlineSeconds
    ) {
        this.redisTemplate = redisTemplate;
        this.riderRepository = riderRepository;
        this.offlineSeconds = offlineSeconds;
    }

    // Atomic Redis location update and event publishing

    private static final DefaultRedisScript<Long> UPDATE_SCRIPT =
            new DefaultRedisScript<>(
                    """
                    local time = redis.call('TIME')

                    local now = tonumber(time[1]) * 1000
                        + math.floor(tonumber(time[2]) / 1000)

                    redis.call(
                        'GEOADD',
                        KEYS[1],
                        ARGV[2],
                        ARGV[3],
                        ARGV[1]
                    )

                    redis.call(
                        'ZADD',
                        KEYS[2],
                        now,
                        ARGV[1]
                    )

                    local event = cjson.encode({
                        rider_id = ARGV[1],
                        lng = tonumber(ARGV[2]),
                        lat = tonumber(ARGV[3]),
                        last_seen = now
                    })

                    redis.call('PUBLISH', ARGV[4], event)

                    return now
                    """,
                    Long.class
            );

    // Read latest coordinates and online status

    private static final DefaultRedisScript<List> LOCATION_SCRIPT =
            new DefaultRedisScript<>(
                    """
                    local position = redis.call(
                        'GEOPOS',
                        KEYS[1],
                        ARGV[1]
                    )

                    local seen = redis.call(
                        'ZSCORE',
                        KEYS[2],
                        ARGV[1]
                    )

                    if not seen or not position[1] then
                        return {}
                    end

                    local time = redis.call('TIME')

                    local now = tonumber(time[1]) * 1000
                        + math.floor(tonumber(time[2]) / 1000)

                    local online = '0'

                    if now - tonumber(seen) < tonumber(ARGV[2]) then
                        online = '1'
                    end

                    return {
                        position[1][2],
                        position[1][1],
                        seen,
                        online
                    }
                    """,
                    List.class
            );

    // Find nearest online riders within a geographical radius

    private static final DefaultRedisScript<List> NEARBY_SCRIPT =
            new DefaultRedisScript<>(
                    """
                    local riders = redis.call(
                        'GEOSEARCH',
                        KEYS[1],
                        'FROMLONLAT',
                        ARGV[1],
                        ARGV[2],
                        'BYRADIUS',
                        ARGV[3],
                        'km',
                        'ASC'
                    )

                    local time = redis.call('TIME')

                    local now = tonumber(time[1]) * 1000
                        + math.floor(tonumber(time[2]) / 1000)

                    local result = {}

                    for _, rider in ipairs(riders) do

                        local seen = redis.call(
                            'ZSCORE',
                            KEYS[2],
                            rider
                        )

                        if seen and
                           now - tonumber(seen) < tonumber(ARGV[4]) then

                            table.insert(result, rider)

                        end
                    end

                    return result
                    """,
                    List.class
            );

    // Store rider coordinates

    public RiderLocation updateLocation(
            UUID riderId,
            LocationRequest request
    ) {
        validateLocationRequest(riderId, request);

        if (!riderRepository.existsById(riderId)) {
            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "Rider not found"
            );
        }

        return publishValidatedLocation(riderId, request);
    }

    /**
     * Validate idle rider profiles in a single database read,
     * while preserving the original Redis heartbeat operation.
     */
    public void updateLocations(
            Map<UUID, LocationRequest> locations
    ) {
        if (locations.isEmpty()) {
            return;
        }

        locations.forEach(this::validateLocationRequest);

        Set<UUID> existing = new HashSet<>();

        riderRepository.findAllById(locations.keySet())
                .forEach(profile ->
                        existing.add(profile.getUserId())
                );

        if (!existing.containsAll(locations.keySet())) {
            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "Rider not found"
            );
        }

        locations.forEach(this::publishValidatedLocation);
    }

    /**
     * Internal idle simulation path.
     * Rider accounts and profiles were validated by the repository
     * in the same SQL operation that refreshed their heartbeat.
     */
    public void publishAuthorizedSimulationBatch(
            IdleTickBatch batch
    ) {
        for (var heartbeat : batch.heartbeats()) {

            validateLocationRequest(
                    heartbeat.riderId(),
                    new LocationRequest(
                            heartbeat.lat(),
                            heartbeat.lng()
                    )
            );
        }

        for (var heartbeat : batch.heartbeats()) {

            publishValidatedLocation(
                    heartbeat.riderId(),
                    new LocationRequest(
                            heartbeat.lat(),
                            heartbeat.lng()
                    )
            );
        }
    }

    private void validateLocationRequest(
            UUID riderId,
            LocationRequest request
    ) {
        if (riderId == null
                || request == null
                || request.lat() == null
                || request.lng() == null) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Rider and GPS coordinates are required"
            );
        }

        validateCoordinates(
                request.lat(),
                request.lng()
        );
    }

    private RiderLocation publishValidatedLocation(
            UUID riderId,
            LocationRequest request
    ) {

        Long timestamp = redisTemplate.execute(
                UPDATE_SCRIPT,
                List.of(GEO_KEY, LAST_SEEN_KEY),
                riderId.toString(),
                String.valueOf(request.lng()),
                String.valueOf(request.lat()),
                LOCATION_CHANNEL
        );

        if (timestamp == null) {

            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "Location update failed"
            );
        }

        return new RiderLocation(
                riderId,
                request.lat(),
                request.lng(),
                timestamp,
                true
        );
    }

    // Retrieve latest rider location

    public Optional<RiderLocation> getLocation(UUID riderId) {

        if (riderId == null) {
            return Optional.empty();
        }

        List<?> result = redisTemplate.execute(
                LOCATION_SCRIPT,
                List.of(GEO_KEY, LAST_SEEN_KEY),
                riderId.toString(),
                String.valueOf(offlineSeconds * 1000)
        );

        if (result == null || result.size() < 4) {
            return Optional.empty();
        }

        return Optional.of(
                new RiderLocation(
                        riderId,

                        Double.parseDouble(
                                asString(result.get(0))
                        ),

                        Double.parseDouble(
                                asString(result.get(1))
                        ),

                        (long) Double.parseDouble(
                                asString(result.get(2))
                        ),

                        "1".equals(asString(result.get(3)))
                )
        );
    }

    // Online heartbeat verification

    public boolean isOnline(UUID riderId) {

        return getLocation(riderId)
                .map(RiderLocation::online)
                .orElse(false);
    }

    // Nearest-rider selection

    public List<UUID> findNearestOnlineRiders(
            double lat,
            double lng,
            double radiusKm
    ) {
        validateCoordinates(lat, lng);

        if (!Double.isFinite(radiusKm) || radiusKm <= 0) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Invalid search radius"
            );
        }

        List<?> result = redisTemplate.execute(
                NEARBY_SCRIPT,
                List.of(GEO_KEY, LAST_SEEN_KEY),
                String.valueOf(lng),
                String.valueOf(lat),
                String.valueOf(radiusKm),
                String.valueOf(offlineSeconds * 1000)
        );

        if (result == null || result.isEmpty()) {
            return List.of();
        }

        return result.stream()
                .map(this::asString)
                .map(UUID::fromString)
                .toList();
    }

    // GPS validation compatible with Redis GEO

    private void validateCoordinates(
            double lat,
            double lng
    ) {
        if (!Double.isFinite(lat)
                || !Double.isFinite(lng)
                || Math.abs(lat) > 85.05112878
                || Math.abs(lng) > 180) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Invalid GPS coordinates"
            );
        }
    }

    private String asString(Object value) {

        if (value instanceof byte[] bytes) {

            return new String(
                    bytes,
                    StandardCharsets.UTF_8
            );
        }

        return String.valueOf(value);
    }

    public record RiderLocation(
            UUID riderId,
            double lat,
            double lng,
            long lastSeen,
            boolean online
    ) {}
}