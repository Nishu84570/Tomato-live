package Tomato_live.realworld;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.OffsetDateTime;
import java.util.*;

@Service
public class RealRestaurantOrderService {

    private final JdbcTemplate jdbc;
    private final RealWorldAccessService access;

    public RealRestaurantOrderService(
            JdbcTemplate jdbc,
            RealWorldAccessService access
    ) {
        this.jdbc = jdbc;
        this.access = access;
    }

    public record Item(
            String name,
            long unitPricePaise,
            int quantity
    ) {}

    public record OrderView(
            UUID id,
            String fulfillmentStatus,
            long totalPaise,
            OffsetDateTime placedAt,
            OffsetDateTime updatedAt,
            List<Item> items
    ) {}

    public record ActionRequest(
            String action,
            String reason
    ) {}

    public record ActionResult(
            UUID id,
            String fulfillmentStatus
    ) {}

    private static final String PAID_ORDERS = """
            SELECT o.id, o.fulfillment_status,
                   o.total_paise, o.placed_at, o.updated_at
            FROM real_orders o
            WHERE o.restaurant_id = ?
              AND o.environment = 'TEST'
              AND o.status = 'TEST_PAYMENT_VERIFIED'
              AND o.fulfillment_status IN (
                  'PLACED', 'ACCEPTED', 'PREPARING',
                  'READY_FOR_PICKUP', 'REJECTION_REQUESTED'
              )
              AND EXISTS (
                  SELECT 1
                  FROM razorpay_test_payments p
                  WHERE p.order_id = o.id
                    AND p.customer_id = o.customer_id
                    AND p.amount_paise = o.total_paise
                    AND p.status = 'VERIFIED'
                    AND p.verified_at IS NOT NULL
                    AND p.provider_payment_id IS NOT NULL
              )
            """;

    private static final RowMapper<OrderView> ORDER =
        (rs, row) -> new OrderView(
            rs.getObject("id", UUID.class),
            rs.getString("fulfillment_status"),
            rs.getLong("total_paise"),
            rs.getObject("placed_at", OffsetDateTime.class),
            rs.getObject("updated_at", OffsetDateTime.class),
            List.of()
        );

    @Transactional(readOnly = true)
    public List<OrderView> orders(
            Jwt jwt,
            UUID restaurant,
            int limit,
            int offset
    ) {

        UUID actor = access.requireVerifiedCustomer(jwt);

        member(actor, restaurant, false);

        if (limit < 1 || limit > 50
                || offset < 0 || offset > 10000) {
            throw error(
                HttpStatus.BAD_REQUEST,
                "Invalid pagination"
            );
        }

        List<OrderView> page = jdbc.query(
            PAID_ORDERS +
                " ORDER BY o.placed_at DESC, o.id DESC LIMIT ? OFFSET ?",
            ORDER,
            restaurant,
            limit,
            offset
        );

        if (page.isEmpty()) {
            return List.of();
        }

        Map<UUID, List<Item>> items = new HashMap<>();

        String placeholders = String.join(
            ",",
            Collections.nCopies(page.size(), "?")
        );

        List<Object> args = new ArrayList<>();

        args.add(restaurant);

        page.forEach(o -> args.add(o.id()));

        jdbc.query("""
                SELECT order_id, item_name,
                       unit_price_paise, quantity
                FROM real_order_items
                WHERE restaurant_id = ?
                  AND order_id IN (
                """ + placeholders +
                ") ORDER BY item_name, menu_item_id",
                rs -> {
                    items.computeIfAbsent(
                        rs.getObject("order_id", UUID.class),
                        k -> new ArrayList<>()
                    ).add(new Item(
                        rs.getString("item_name"),
                        rs.getLong("unit_price_paise"),
                        rs.getInt("quantity")
                    ));
                },
                args.toArray()
        );

        return page.stream().map(o ->
            new OrderView(
                o.id(),
                o.fulfillmentStatus(),
                o.totalPaise(),
                o.placedAt(),
                o.updatedAt(),
                List.copyOf(
                    items.getOrDefault(o.id(), List.of())
                )
            )
        ).toList();
    }

    @Transactional
    public ActionResult action(
            Jwt jwt,
            UUID restaurant,
            UUID order,
            ActionRequest request
    ) {

        UUID actor =
            access.requireVerifiedCustomerForUpdate(jwt);

        member(actor, restaurant, true);

        if (request == null || request.action() == null) {
            throw error(
                HttpStatus.BAD_REQUEST,
                "Action is required"
            );
        }

        String from;
        String to;
        String reason = "";

        switch (request.action()) {

            case "ACCEPT" -> {
                from = "PLACED";
                to = "ACCEPTED";
            }

            case "START_PREPARATION" -> {
                from = "ACCEPTED";
                to = "PREPARING";
            }

            case "READY" -> {
                from = "PREPARING";
                to = "READY_FOR_PICKUP";
            }

            case "REJECT" -> {

                from = "PLACED";
                to = "REJECTION_REQUESTED";

                reason = request.reason() == null
                    ? ""
                    : request.reason().strip();

                if (reason.length() < 3
                        || reason.length() > 300
                        || reason.codePoints()
                            .anyMatch(Character::isISOControl)) {
                    throw error(
                        HttpStatus.BAD_REQUEST,
                        "Valid rejection reason required"
                    );
                }
            }

            default -> throw error(
                HttpStatus.BAD_REQUEST,
                "Unknown action"
            );
        }

        OrderView current = jdbc.query(
            PAID_ORDERS +
                " AND o.id = ? FOR UPDATE OF o",
            ORDER,
            restaurant,
            order
        ).stream().findFirst().orElseThrow(() ->
            error(
                HttpStatus.NOT_FOUND,
                "Paid restaurant order not found"
            )
        );

        // Identical retry must not create another audit event.
        if (to.equals(current.fulfillmentStatus())) {
            return new ActionResult(order, to);
        }

        if (!from.equals(current.fulfillmentStatus())) {
            throw error(
                HttpStatus.CONFLICT,
                "Order action not allowed in current state"
            );
        }

        int updated = jdbc.update("""
                UPDATE real_orders
                SET fulfillment_status = ?,
                    updated_at = clock_timestamp()
                WHERE id = ?
                  AND restaurant_id = ?
                  AND fulfillment_status = ?
                """,
                to,
                order,
                restaurant,
                from
        );

        if (updated != 1) {
            throw error(
                HttpStatus.CONFLICT,
                "Order state changed"
            );
        }

        jdbc.update("""
                INSERT INTO real_order_fulfillment_events (
                    order_id, restaurant_id, actor_id,
                    from_status, to_status, reason
                )
                VALUES (?, ?, ?, ?, ?, ?)
                """,
                order,
                restaurant,
                actor,
                from,
                to,
                reason
        );

        return new ActionResult(order, to);
    }

    private void member(
            UUID actor,
            UUID restaurant,
            boolean lock
    ) {

        boolean permitted = !jdbc.query("""
                SELECT r.id
                FROM real_restaurant_members m
                JOIN real_restaurants r
                  ON r.id = m.restaurant_id
                WHERE m.user_id = ?
                  AND m.restaurant_id = ?
                  AND m.active = TRUE
                  AND r.environment = 'TEST'
                """ + (lock ? " FOR SHARE OF m, r" : ""),
                (rs, row) -> rs.getObject("id", UUID.class),
                actor,
                restaurant
        ).isEmpty();

        if (!permitted) {
            throw error(
                HttpStatus.FORBIDDEN,
                "Restaurant membership required"
            );
        }
    }

    private static ResponseStatusException error(
            HttpStatus status,
            String message
    ) {
        return new ResponseStatusException(status, message);
    }
}
