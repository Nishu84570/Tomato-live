package Tomato_live.realworld;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.*;

@Service
public class RealCommerceService {

    private final JdbcTemplate jdbc;
    private final RealWorldAccessService access;

    public RealCommerceService(
            JdbcTemplate jdbc,
            RealWorldAccessService access
    ) {
        this.jdbc = jdbc;
        this.access = access;
    }

    @Transactional(readOnly = true)
    public List<Restaurant> restaurants(
            Jwt jwt, int limit, int offset
    ) {

        access.requireVerifiedCustomer(jwt);
        validatePagination(limit, offset);

        return jdbc.query("""
                SELECT id, name, description, city, environment
                FROM real_restaurants
                WHERE active = TRUE
                  AND environment = 'TEST'
                ORDER BY name, id
                LIMIT ? OFFSET ?
                """,
                (rs, row) -> new Restaurant(
                        rs.getObject("id", UUID.class),
                        rs.getString("name"),
                        rs.getString("description"),
                        rs.getString("city"),
                        rs.getString("environment")
                ),
                limit,
                offset
        );
    }

    @Transactional(readOnly = true)
    public List<MenuItem> menu(
            Jwt jwt, UUID restaurantId, int limit, int offset
    ) {

        access.requireVerifiedCustomer(jwt);
        validatePagination(limit, offset);

        return jdbc.query("""
                SELECT m.id, m.name, m.description, m.price_paise
                FROM real_menu_items m
                JOIN real_restaurants r ON r.id = m.restaurant_id
                WHERE m.restaurant_id = ?
                  AND m.available = TRUE
                  AND r.active = TRUE
                  AND r.environment = 'TEST'
                ORDER BY m.name, m.id
                LIMIT ? OFFSET ?
                """,
                (rs, row) -> new MenuItem(
                        rs.getObject("id", UUID.class),
                        rs.getString("name"),
                        rs.getString("description"),
                        rs.getLong("price_paise")
                ),
                restaurantId,
                limit,
                offset
        );
    }

    @Transactional
    public OrderSummary createOrder(
            Jwt jwt,
            String idempotencyKey,
            CreateRequest request
    ) {

        UUID customerId =
                access.requireVerifiedCustomerForUpdate(jwt);

        if (idempotencyKey == null
                || !idempotencyKey.matches("[A-Za-z0-9_-]{8,128}")
                || request == null
                || request.restaurantId() == null
                || request.items() == null
                || request.items().isEmpty()
                || request.items().size() > 20) {

            throw badRequest("Invalid order request");
        }

        Map<UUID, Integer> quantities = new TreeMap<>();

        for (RequestedItem item : request.items()) {

            if (item == null
                    || item.menuItemId() == null
                    || item.quantity() < 1
                    || item.quantity() > 20
                    || quantities.putIfAbsent(
                        item.menuItemId(), item.quantity()
                    ) != null) {

                throw badRequest("Invalid or duplicate menu item");
            }
        }

        DeliveryAddress address =
                validateDeliveryAddress(request.deliveryAddress());

        String requestHash =
                hashRequest(request.restaurantId(), quantities, address);

        Optional<ExistingOrder> existing = jdbc.query("""
                SELECT id, restaurant_id, total_paise, status,
                       environment, created_at, request_hash,
                       fulfillment_status, placed_at,
                       delivery_address, delivery_city, delivery_pincode
                FROM real_orders
                WHERE customer_id = ?
                  AND idempotency_key = ?
                """,
                (rs, row) -> new ExistingOrder(
                        readOrder(rs),
                        rs.getString("request_hash")
                ),
                customerId,
                idempotencyKey
        ).stream().findFirst();

        if (existing.isPresent()) {

            if (!existing.get().requestHash().equals(requestHash)) {

                throw new ResponseStatusException(
                        HttpStatus.CONFLICT,
                        "Idempotency key already used for another order"
                );
            }

            return existing.get().order();
        }

        boolean restaurantAvailable = !jdbc.query("""
                SELECT id
                FROM real_restaurants
                WHERE id = ?
                  AND active = TRUE
                  AND environment = 'TEST'
                FOR SHARE
                """,
                (rs, row) -> rs.getObject("id", UUID.class),
                request.restaurantId()
        ).isEmpty();

        if (!restaurantAvailable) {
            throw badRequest("Restaurant is unavailable");
        }

        String placeholders = String.join(
                ",",
                Collections.nCopies(quantities.size(), "?")
        );

        List<Object> args = new ArrayList<>();

        args.add(request.restaurantId());
        args.addAll(quantities.keySet());

        List<MenuItem> items = jdbc.query(
                """
                SELECT id, name, description, price_paise
                FROM real_menu_items
                WHERE restaurant_id = ?
                  AND available = TRUE
                  AND id IN (%s)
                ORDER BY id
                FOR SHARE
                """.formatted(placeholders),

                (rs, row) -> new MenuItem(
                        rs.getObject("id", UUID.class),
                        rs.getString("name"),
                        rs.getString("description"),
                        rs.getLong("price_paise")
                ),

                args.toArray()
        );

        if (items.size() != quantities.size()) {
            throw badRequest("One or more items are unavailable");
        }

        long totalPaise = 0;

        for (MenuItem item : items) {

            totalPaise = Math.addExact(
                    totalPaise,
                    Math.multiplyExact(
                            item.pricePaise(),
                            quantities.get(item.id()).longValue()
                    )
            );
        }

        if (totalPaise < 100 || totalPaise > 1000000) {
            throw badRequest("Order amount exceeds test limits");
        }

        UUID orderId = UUID.randomUUID();

        jdbc.update("""
                INSERT INTO real_orders (
                    id, customer_id, restaurant_id,
                    total_paise, idempotency_key, request_hash,
                    fulfillment_status, delivery_address,
                    delivery_city, delivery_pincode
                )
                VALUES (?, ?, ?, ?, ?, ?, 'AWAITING_PAYMENT', ?, ?, ?)
                """,
                orderId,
                customerId,
                request.restaurantId(),
                totalPaise,
                idempotencyKey,
                requestHash,
                address.line(),
                address.city(),
                address.pincode()
        );

        List<Object[]> snapshots = new ArrayList<>();

        for (MenuItem item : items) {

            snapshots.add(new Object[]{
                    orderId,
                    request.restaurantId(),
                    item.id(),
                    item.name(),
                    item.pricePaise(),
                    quantities.get(item.id())
            });
        }

        jdbc.batchUpdate("""
                INSERT INTO real_order_items (
                    order_id, restaurant_id, menu_item_id,
                    item_name, unit_price_paise, quantity
                )
                VALUES (?, ?, ?, ?, ?, ?)
                """,
                snapshots
        );

        return jdbc.queryForObject("""
                SELECT id, restaurant_id, total_paise,
                       status, environment, created_at,
                       fulfillment_status, placed_at,
                       delivery_address, delivery_city, delivery_pincode
                FROM real_orders
                WHERE id = ?
                """,
                (rs, row) -> readOrder(rs),
                orderId
        );
    }

    @Transactional(readOnly = true)
    public List<OrderSummary> orders(
            Jwt jwt, int limit, int offset
    ) {

        UUID customerId = access.requireVerifiedCustomer(jwt);

        validatePagination(limit, offset);

        return jdbc.query("""
                SELECT id, restaurant_id, total_paise,
                       status, environment, created_at,
                       fulfillment_status, placed_at,
                       delivery_address, delivery_city, delivery_pincode
                FROM real_orders
                WHERE customer_id = ?
                ORDER BY created_at DESC, id DESC
                LIMIT ? OFFSET ?
                """,
                (rs, row) -> readOrder(rs),
                customerId,
                limit,
                offset
        );
    }

    private static OrderSummary readOrder(ResultSet rs)
            throws SQLException {

        return new OrderSummary(
                rs.getObject("id", UUID.class),
                rs.getObject("restaurant_id", UUID.class),
                rs.getLong("total_paise"),
                rs.getString("status"),
                rs.getString("environment"),
                rs.getObject("created_at", OffsetDateTime.class),
                rs.getString("fulfillment_status"),
                rs.getObject("placed_at", OffsetDateTime.class),
                rs.getString("delivery_address") == null ? null
                    : new DeliveryAddress(
                        rs.getString("delivery_address"),
                        rs.getString("delivery_city"),
                        rs.getString("delivery_pincode")
                    )
        );
    }

    private String hashRequest(
            UUID restaurant,
            Map<UUID, Integer> items,
            DeliveryAddress address
    ) {

        StringBuilder canonical =
                new StringBuilder(restaurant.toString());

        items.forEach((id, quantity) ->
                canonical.append("|")
                        .append(id)
                        .append(":")
                        .append(quantity)
        );

        for (String field : List.of(
                address.line(), address.city(), address.pincode()
        )) {
            canonical.append("|")
                    .append(field.length())
                    .append(":")
                    .append(field);
        }

        try {

            return HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256")
                            .digest(
                                canonical.toString().getBytes(
                                    StandardCharsets.UTF_8
                                )
                            )
            );

        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException(
                    "Order hashing unavailable"
            );
        }
    }

    private DeliveryAddress validateDeliveryAddress(
            DeliveryAddress address
    ) {
        if (address == null) {
            throw badRequest("A sandbox delivery address is required");
        }

        String line = normalizeAddressField(address.line(), 5, 300);
        String city = normalizeAddressField(address.city(), 2, 100);
        String pincode = normalizeAddressField(address.pincode(), 6, 6);

        if (!pincode.matches("[1-9][0-9]{5}")) {
            throw badRequest("A valid six-digit PIN code is required");
        }

        return new DeliveryAddress(line, city, pincode);
    }

    private String normalizeAddressField(
            String value, int min, int max
    ) {
        if (value == null) {
            throw badRequest("Complete delivery details are required");
        }

        String normalized = value.strip();

        if (normalized.length() < min
                || normalized.length() > max
                || normalized.codePoints()
                    .anyMatch(Character::isISOControl)) {
            throw badRequest("Invalid delivery details");
        }

        return normalized;
    }

    private void validatePagination(int limit, int offset) {

        if (limit < 1 || limit > 50
                || offset < 0 || offset > 10000) {
            throw badRequest("Invalid pagination");
        }
    }

    private ResponseStatusException badRequest(String message) {
        return new ResponseStatusException(
                HttpStatus.BAD_REQUEST, message
        );
    }

    public record Restaurant(
            UUID id,
            String name,
            String description,
            String city,
            String environment
    ) {}

    public record MenuItem(
            UUID id,
            String name,
            String description,
            long pricePaise
    ) {}

    public record RequestedItem(
            UUID menuItemId,
            int quantity
    ) {}

    public record DeliveryAddress(
            String line,
            String city,
            String pincode
    ) {}

    public record CreateRequest(
            UUID restaurantId,
            List<RequestedItem> items,
            DeliveryAddress deliveryAddress
    ) {
        public CreateRequest(
                UUID restaurantId,
                List<RequestedItem> items
        ) {
            this(restaurantId, items, null);
        }
    }

    public record OrderSummary(
            UUID id,
            UUID restaurantId,
            long totalPaise,
            String status,
            String environment,
            OffsetDateTime createdAt,
            String fulfillmentStatus,
            OffsetDateTime placedAt,
            DeliveryAddress deliveryAddress
    ) {}

    private record ExistingOrder(
            OrderSummary order,
            String requestHash
    ) {}
}
