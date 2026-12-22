package Tomato_live.order;

import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.util.UUID;

@Service
public class OrderAuthorizationService {

    public UUID getActorId(Jwt jwt) {

        return UUID.fromString(jwt.getSubject());
    }

    public UUID requireCustomer(Jwt jwt) {

        if (!"CUSTOMER".equals(
                jwt.getClaimAsString("role")
        )) {

            throw forbidden();
        }

        return getActorId(jwt);
    }

    public void validateReadAccess(
            Order order,
            Jwt jwt
    ) {

        UUID actorId = getActorId(jwt);

        String role = jwt.getClaimAsString("role");

        boolean authorized = switch (role) {

            case "CUSTOMER" ->
                    actorId.equals(order.getCustomerId());

            case "RESTAURANT" ->
                    actorId.equals(order.getRestaurantId());

            case "RIDER" ->
                    actorId.equals(order.getRiderId());

            case "ADMIN" -> true;

            default -> false;
        };

        if (!authorized) {

            throw forbidden();
        }
    }

    public void validateStatusUpdate(
            Order order,
            OrderStatus nextStatus,
            Jwt jwt
    ) {

        UUID actorId = getActorId(jwt);

        String role = jwt.getClaimAsString("role");

        boolean authorized = switch (role) {

            case "CUSTOMER" ->

                    actorId.equals(order.getCustomerId())
                            && nextStatus == OrderStatus.CANCELLED;

            case "RESTAURANT" ->

                    actorId.equals(order.getRestaurantId())

                            && (
                            nextStatus == OrderStatus.ACCEPTED
                                    || nextStatus == OrderStatus.READY
                                    || nextStatus == OrderStatus.CANCELLED
                    );

            case "RIDER" ->

                    actorId.equals(order.getRiderId())

                            && (
                            nextStatus == OrderStatus.PICKED_UP
                                    || nextStatus == OrderStatus.DELIVERED
                    );

            case "ADMIN" -> true;

            default -> false;
        };

        if (!authorized) {

            throw forbidden();
        }
    }

    public void validateHistoryAccess(
            Order order,
            Jwt jwt
    ) {

        UUID customerId = requireCustomer(jwt);

        if (!customerId.equals(order.getCustomerId())) {

            throw forbidden();
        }
    }

    private ResponseStatusException forbidden() {

        return new ResponseStatusException(
                HttpStatus.FORBIDDEN,
                "You are not authorized to access this order"
        );
    }
}