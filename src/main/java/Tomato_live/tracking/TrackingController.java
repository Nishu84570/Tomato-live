package Tomato_live.tracking;

import org.springframework.http.MediaType;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import Tomato_live.tracking.dto.TrackingResponse;

import java.util.UUID;

@RestController
@RequestMapping("/api/orders")
public class TrackingController {

    private final TrackingService trackingService;

    private final TrackingBroadcastService
            trackingBroadcastService;

    public TrackingController(
            TrackingService trackingService,
            TrackingBroadcastService trackingBroadcastService
    ) {
        this.trackingService = trackingService;

        this.trackingBroadcastService =
                trackingBroadcastService;
    }

    @GetMapping(
            value = "/{id}/track",
            produces = MediaType.TEXT_EVENT_STREAM_VALUE
    )
    public SseEmitter trackOrder(
            @PathVariable UUID id,

            @AuthenticationPrincipal Jwt jwt
    ) {

        return trackingBroadcastService.subscribe(
                id,
                jwt
        );
    }

    @GetMapping("/{id}/tracking")
    public TrackingResponse getTrackingSnapshot(
            @PathVariable UUID id,

            @AuthenticationPrincipal Jwt jwt
    ) {

        return trackingService.getTracking(
                id,
                jwt
        );
    }
}