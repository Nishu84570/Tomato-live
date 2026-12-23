package Tomato_live.dispatch;

import Tomato_live.dispatch.dto.OfferResponse;
import Tomato_live.dispatch.dto.RiderOfferListResponse;

import Tomato_live.order.dto.OrderResponse;

import org.springframework.http.ResponseEntity;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;

import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/riders/{id}/offers")
public class RiderOfferController {

    private final RiderOfferService riderOfferService;

    public RiderOfferController(

            RiderOfferService riderOfferService

    ) {

        this.riderOfferService = riderOfferService;
    }


    // Required evaluation endpoint.

    @GetMapping
    public ResponseEntity<RiderOfferListResponse> getOffers(

            @PathVariable("id")
            UUID riderId,

            @AuthenticationPrincipal
            Jwt jwt

    ) {

        return ResponseEntity.ok(

                riderOfferService.getOffers(

                        riderId,

                        jwt
                )
        );
    }


    // Additional offer details for rider frontend.

    @GetMapping("/{offerId}")
    public ResponseEntity<OfferResponse.Details>
    getOfferDetails(

            @PathVariable("id")
            UUID riderId,

            @PathVariable("offerId")
            UUID offerId,

            @AuthenticationPrincipal
            Jwt jwt

    ) {

        return ResponseEntity.ok(

                riderOfferService.getOfferDetails(

                        riderId,

                        offerId,

                        jwt
                )
        );
    }


    // Required accept endpoint.

    @PostMapping("/{offerId}/accept")
    public ResponseEntity<OrderResponse> acceptOffer(

            @PathVariable("id")
            UUID riderId,

            @PathVariable("offerId")
            UUID offerId,

            @AuthenticationPrincipal
            Jwt jwt

    ) {

        return ResponseEntity.ok(

                riderOfferService.acceptOffer(

                        riderId,

                        offerId,

                        jwt
                )
        );
    }


    // Reject offer.

    @PostMapping("/{offerId}/reject")
    public ResponseEntity<Void> rejectOffer(

            @PathVariable("id")
            UUID riderId,

            @PathVariable("offerId")
            UUID offerId,

            @AuthenticationPrincipal
            Jwt jwt

    ) {

        riderOfferService.rejectOffer(

                riderId,

                offerId,

                jwt
        );

        return ResponseEntity.noContent().build();
    }
}