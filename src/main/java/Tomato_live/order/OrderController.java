package Tomato_live.order;

import Tomato_live.order.dto.CreateOrderRequest;
import Tomato_live.order.dto.UpdateOrderStatusRequest;
import Tomato_live.order.dto.OrderResponse;

import jakarta.validation.Valid;

import org.springframework.data.domain.Page;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;

import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/orders")
public class OrderController {

    private final OrderService orderService;

    public OrderController(OrderService orderService) {

        this.orderService = orderService;
    }


    // Create Order

    @PostMapping
    public ResponseEntity<OrderResponse> createOrder(

            @RequestHeader("Idempotency-Key")
            String idempotencyKey,

            @Valid
            @RequestBody CreateOrderRequest request,

            @AuthenticationPrincipal Jwt jwt
    ) {

        OrderService.CreatedOrder result =
                orderService.createOrder(
                        request,
                        idempotencyKey,
                        jwt
                );

        return ResponseEntity

                .status(
                        result.created()
                                ? HttpStatus.CREATED
                                : HttpStatus.OK
                )

                .body(result.order());
    }


    // Get Order Details

    @GetMapping("/{id}")
    public ResponseEntity<OrderResponse> getOrder(

            @PathVariable("id") UUID id,

            @AuthenticationPrincipal Jwt jwt
    ) {

        return ResponseEntity.ok(

                orderService.getOrder(id, jwt)
        );
    }


    // Update Order Status

    @PostMapping("/{id}/status")
    public ResponseEntity<OrderResponse> updateStatus(

            @PathVariable("id") UUID id,

            @Valid
            @RequestBody UpdateOrderStatusRequest request,

            @AuthenticationPrincipal Jwt jwt
    ) {

        return ResponseEntity.ok(

                orderService.updateStatus(
                        id,
                        request.status(),
                        jwt
                )
        );
    }


    // Customer Order History

    @GetMapping("/history")
    public ResponseEntity<Page<OrderResponse>> getHistory(

            @RequestParam(
                    name = "page",
                    defaultValue = "0"
            )
            int page,

            @RequestParam(
                    name = "size",
                    defaultValue = "20"
            )
            int size,

            @AuthenticationPrincipal Jwt jwt
    ) {

        return ResponseEntity.ok(

                orderService.getOrderHistory(
                        jwt,
                        page,
                        size
                )
        );
    }


    // Soft-delete Order History

    @DeleteMapping("/{id}/history")
    public ResponseEntity<Void> hideOrder(

            @PathVariable("id") UUID id,

            @AuthenticationPrincipal Jwt jwt
    ) {

        orderService.hideOrder(id, jwt);

        return ResponseEntity.noContent().build();
    }
}