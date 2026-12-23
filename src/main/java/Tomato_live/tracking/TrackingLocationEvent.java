package Tomato_live.tracking;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.UUID;

@JsonIgnoreProperties(ignoreUnknown = true)
public record TrackingLocationEvent(

        @JsonProperty("rider_id")
        UUID riderId,

        double lat,

        double lng,

        @JsonProperty("last_seen")
        long lastSeen

) {
}