package Tomato_live.wallet;

import Tomato_live.order.OrderAuthorizationService;
import Tomato_live.order.OrderService;
import Tomato_live.order.OrderPickupRouteService;

import Tomato_live.order.dto.CreateOrderRequest;
import Tomato_live.order.dto.OrderResponse;

import Tomato_live.restaurant.CatalogCheckoutService;
import Tomato_live.restaurant.RestaurantSelectionService;

import Tomato_live.wallet.dto.WalletPaymentResponse;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ClassPathResource;

import org.springframework.http.HttpStatus;

import org.springframework.jdbc.core.JdbcTemplate;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;

import org.springframework.transaction.annotation.Transactional;

import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;

import java.nio.charset.StandardCharsets;

import java.util.*;

import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

@RestController
@RequestMapping("/api")
public class CustomerCheckoutController {

    private final OrderService orderService;

    private final WalletPaymentService walletPaymentService;

    private final OrderAuthorizationService authorizationService;

    private final CatalogCheckoutService catalogCheckoutService;

    private final DemoCheckoutQuoteService demoQuoteService;

    private final OrderPickupRouteService routeService;

    private final JdbcTemplate jdbc;

    private final boolean demoFallbackEnabled;

    private volatile Map<String, List<PostalPlace>>
            postalIndex;


    public CustomerCheckoutController(

            OrderService orderService,

            WalletPaymentService walletPaymentService,

            OrderAuthorizationService authorizationService,

            CatalogCheckoutService catalogCheckoutService,

            DemoCheckoutQuoteService demoQuoteService,

            OrderPickupRouteService routeService,

            JdbcTemplate jdbc,

            @Value("${tomato.checkout.demo-fallback-enabled:true}")
            boolean demoFallbackEnabled

    ) {

        this.orderService = orderService;

        this.walletPaymentService = walletPaymentService;

        this.authorizationService = authorizationService;

        this.catalogCheckoutService = catalogCheckoutService;

        this.demoQuoteService = demoQuoteService;

        this.routeService = routeService;

        this.jdbc = jdbc;

        this.demoFallbackEnabled =
                demoFallbackEnabled;
    }


    // ==========================================
    // POSTAL CODE LOOKUP
    // ==========================================

    @GetMapping("/wallet/postal/{pin}")
    public List<PostalPlace> lookupPostalCode(

            @PathVariable String pin,

            @AuthenticationPrincipal Jwt jwt

    ) {

        authorizationService.requireCustomer(jwt);

        if (!pin.matches("[1-9][0-9]{5}")) {

            throw badRequest(

                    "Enter a valid six-digit PIN code"
            );
        }

        List<PostalPlace> locations =

                getPostalIndex()

                        .getOrDefault(

                                pin,

                                List.of()
                        );

        if (locations.isEmpty()) {

            throw new ResponseStatusException(

                    HttpStatus.NOT_FOUND,

                    "PIN code not found. Enter your address manually."
            );
        }

        return locations;
    }


    private synchronized Map<String, List<PostalPlace>>
    getPostalIndex() {

        if (postalIndex != null) {

            return postalIndex;
        }

        Map<String, Set<PostalPlace>> index =
                new HashMap<>();

        ClassPathResource resource =
                new ClassPathResource("IN.zip");

        try (

                ZipInputStream zip =

                        new ZipInputStream(

                                resource.getInputStream(),

                                StandardCharsets.UTF_8
                        )
        ) {

            ZipEntry entry;

            while ((entry = zip.getNextEntry()) != null) {

                if (entry.isDirectory()

                        || !entry.getName().equals("IN.txt")) {

                    continue;
                }

                BufferedReader reader =

                        new BufferedReader(

                                new InputStreamReader(

                                        zip,

                                        StandardCharsets.UTF_8
                                )
                        );

                String line;

                while ((line = reader.readLine()) != null) {

                    String[] columns =
                            line.split("\t", -1);

                    if (columns.length < 11

                            || !"IN".equals(columns[0])) {

                        continue;
                    }

                    try {

                        String pin =
                                columns[1].trim();

                        String locality =
                                columns[2].trim();

                        String state =
                                columns[3].trim();

                        String city =

                                columns[5].isBlank()

                                        ? locality

                                        : columns[5].trim();

                        double latitude =

                                Double.parseDouble(
                                        columns[9]
                                );

                        double longitude =

                                Double.parseDouble(
                                        columns[10]
                                );

                        if (!validCoordinates(

                                latitude,

                                longitude

                        )

                                || locality.isBlank()

                                || state.isBlank()) {

                            continue;
                        }

                        PostalPlace place =

                                new PostalPlace(

                                        locality,

                                        city,

                                        state,

                                        "India",

                                        latitude,

                                        longitude
                                );

                        index.computeIfAbsent(

                                pin,

                                key -> new LinkedHashSet<>()

                        ).add(place);

                    } catch (NumberFormatException ignored) {

                        // Skip invalid postal data.
                    }
                }

                break;
            }

        } catch (IOException exception) {

            throw new ResponseStatusException(

                    HttpStatus.SERVICE_UNAVAILABLE,

                    "Postal dataset is unavailable"
            );
        }

        if (index.isEmpty()) {

            throw new ResponseStatusException(

                    HttpStatus.SERVICE_UNAVAILABLE,

                    "Postal dataset is empty"
            );
        }

        Map<String, List<PostalPlace>> result =
                new HashMap<>();

        index.forEach(

                (pin, places) ->

                        result.put(

                                pin,

                                List.copyOf(places)
                        )
        );

        postalIndex =
                Map.copyOf(result);

        return postalIndex;
    }


    // ==========================================
    // CHECKOUT QUOTE
    // ==========================================

    @PostMapping("/wallet/checkout-quote")
    public CheckoutQuote quote(

            @Valid @RequestBody SmartQuoteRequest request,

            @AuthenticationPrincipal Jwt jwt

    ) {

        authorizationService.requireCustomer(jwt);

        List<RestaurantSelectionService.RequestedItem>
                items =

                request.items()

                        .stream()

                        .map(item ->

                                new RestaurantSelectionService
                                        .RequestedItem(

                                        item.menuItemId(),

                                        item.quantity()
                                )
                        )

                        .toList();

        Double lat =
                request.deliveryLat();

        Double lng =
                request.deliveryLng();

        if ((lat == null) != (lng == null)) {

            throw badRequest(

                    "Incomplete delivery coordinates"
            );
        }


        // ======================================
        // NORMAL LOCATION-BASED CHECKOUT
        // ======================================

        if (lat != null) {

            if (!validCoordinates(lat, lng)) {

                throw badRequest(

                        "Invalid delivery coordinates"
                );
            }

            try {

                var quote =

                        catalogCheckoutService.createQuote(

                                null,

                                items,

                                lat,

                                lng
                        );

                return new CheckoutQuote(

                        quote,

                        lat,

                        lng,

                        false
                );

            } catch (ResponseStatusException exception) {

                if (exception.getStatusCode().value() != 409

                        || !demoFallbackEnabled) {

                    throw exception;
                }
            }
        }


        // ======================================
        // EXPLICIT SIMULATED DELIVERY FALLBACK
        // ======================================

        if (!demoFallbackEnabled) {

            throw conflict(

                    "Delivery location is required"
            );
        }

        DemoCheckoutQuoteService.Result result =

                demoQuoteService.createQuote(items);

        return new CheckoutQuote(

                result.quote(),

                result.deliveryLat(),

                result.deliveryLng(),

                true
        );
    }


    // ==========================================
    // ATOMIC CHECKOUT AND WALLET PAYMENT
    // ==========================================

    @PostMapping("/payments/wallet/checkout")
    @Transactional
    public CheckoutReceipt checkout(

            @RequestHeader("Idempotency-Key")
            String idempotencyKey,

            @Valid @RequestBody
            CheckoutRequest request,

            @AuthenticationPrincipal Jwt jwt

    ) {

        authorizationService.requireCustomer(jwt);

        if (request.order().items() == null

                || request.order().items().isEmpty()) {

            throw badRequest(

                    "Checkout requires food items"
            );
        }

        DeliveryAddress address =
                request.address();

        if ("India".equalsIgnoreCase(

                address.country().trim()

        )

                && !address.postalCode().matches(

                        "[1-9][0-9]{5}"
                )) {

            throw badRequest(

                    "Enter a valid Indian PIN code"
            );
        }

        boolean simulated =

                Boolean.TRUE.equals(
                        request.simulated()
                );

        if (simulated && !demoFallbackEnabled) {

            throw badRequest(

                    "Demo delivery is disabled"
            );
        }


        // ======================================
        // CREATE OR REPLAY EXISTING ORDER
        // ======================================

        OrderService.CreatedOrder result =

                orderService.createOrder(

                        request.order(),

                        idempotencyKey,

                        jwt
                );

        UUID orderId =
                result.order().id();


        // ======================================
        // VALIDATE SIMULATED DELIVERY
        // ======================================

        if (simulated) {

            validateSimulatedDelivery(

                    orderId,

                    request.order().restaurantId()
            );
        }


        // ======================================
        // SAVE CHECKOUT DETAILS
        // ======================================

        CheckoutDetails requestedDetails =

                new CheckoutDetails(

                        address,

                        request.method(),

                        simulated
                );

        Optional<CheckoutDetails> existingDetails =

                findDetails(orderId);

        if (existingDetails.isPresent()) {

            if (!existingDetails.get().equals(

                    requestedDetails

            )) {

                throw conflict(

                        "Checkout key already used with different details"
                );
            }

        } else {

            if (!result.created()) {

                throw conflict(

                        "Checkout key belongs to an existing order"
                );
            }

            jdbc.update(

                    """
                    INSERT INTO customer_checkout_details (

                        order_id,

                        address_line,

                        postal_code,

                        locality,

                        city,

                        state,

                        country,

                        payment_method,

                        simulated
                    )

                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                    """,

                    orderId,

                    address.addressLine(),

                    address.postalCode(),

                    address.locality(),

                    address.city(),

                    address.state(),

                    address.country(),

                    request.method().name(),

                    simulated
            );
        }


        // ======================================
        // SINGLE PAYMENT FOR COMPLETE ORDER
        // ======================================

        WalletPaymentResponse payment =

                walletPaymentService.pay(

                        orderId,

                        jwt
                );

        return buildReceipt(

                orderId,

                payment,

                jwt
        );
    }


    // ==========================================
    // SIMULATED DELIVERY VALIDATION
    // ==========================================

    private void validateSimulatedDelivery(

            UUID orderId,

            UUID restaurantId

    ) {

        if (!demoFallbackEnabled

                || restaurantId == null) {

            throw badRequest(

                    "Demo delivery is disabled"
            );
        }

        List<OrderPickupRouteService.PickupStop>
                stops =

                routeService.getStops(orderId);

        if (!stops.isEmpty()) {

            boolean allAutoManaged =

                    stops.stream()

                            .allMatch(

                                    OrderPickupRouteService
                                            .PickupStop
                                            ::autoManaged
                            );

            if (!allAutoManaged) {

                throw badRequest(

                        "Simulated multi-restaurant delivery requires automatically managed restaurants"
                );
            }

            return;
        }


        // Preserve original simulation rule
        // for ordinary single-restaurant orders.

        Boolean allowed = jdbc.queryForObject(

                """
                SELECT EXISTS (

                    SELECT 1

                    FROM restaurant_profiles r

                    JOIN users u

                        ON u.id = r.user_id

                    WHERE r.user_id = ?

                      AND r.auto_managed = TRUE

                      AND u.email LIKE
                          'demo-restaurant-%@tomato.invalid'
                )
                """,

                Boolean.class,

                restaurantId
        );

        if (!Boolean.TRUE.equals(allowed)) {

            throw badRequest(

                    "Simulated delivery requires a demo restaurant"
            );
        }
    }


    // ==========================================
    // SAVED CHECKOUT RECEIPT
    // ==========================================

    @GetMapping("/payments/wallet/checkout/{orderId}")
    @Transactional(readOnly = true)
    public CheckoutReceipt getReceipt(

            @PathVariable UUID orderId,

            @AuthenticationPrincipal Jwt jwt

    ) {

        WalletPaymentResponse payment =

                walletPaymentService.getPayment(

                        orderId,

                        jwt
                );

        return buildReceipt(

                orderId,

                payment,

                jwt
        );
    }


    private CheckoutReceipt buildReceipt(

            UUID orderId,

            WalletPaymentResponse payment,

            Jwt jwt

    ) {

        OrderResponse order =

                orderService.getOrder(

                        orderId,

                        jwt
                );

        CheckoutDetails details =

                findDetails(orderId)

                        .orElse(null);

        List<Map<String, Object>> items =

                jdbc.queryForList(

                        """
                        SELECT

                            oi.item_name AS name,

                            oi.quantity,

                            oi.unit_price,

                            oi.subtotal,

                            s.restaurant_name

                        FROM order_items oi

                        LEFT JOIN order_pickup_items pi

                            ON pi.order_id = oi.order_id

                           AND pi.menu_item_id = oi.menu_item_id

                        LEFT JOIN order_pickup_stops s

                            ON s.order_id = pi.order_id

                           AND s.stop_no = pi.stop_no

                        WHERE oi.order_id = ?

                        ORDER BY oi.created_at, oi.id
                        """,

                        orderId
                );

        return new CheckoutReceipt(

                order,

                payment,

                details == null

                        ? null

                        : details.address(),

                details == null

                        ? PaymentMethod.WALLET

                        : details.method(),

                details != null

                        && details.simulated(),

                items
        );
    }


    private Optional<CheckoutDetails> findDetails(

            UUID orderId

    ) {

        return jdbc.query(

                """
                SELECT

                    address_line,

                    postal_code,

                    locality,

                    city,

                    state,

                    country,

                    payment_method,

                    simulated

                FROM customer_checkout_details

                WHERE order_id = ?
                """,

                (rs, rowNum) ->

                        new CheckoutDetails(

                                new DeliveryAddress(

                                        rs.getString("address_line"),

                                        rs.getString("postal_code"),

                                        rs.getString("locality"),

                                        rs.getString("city"),

                                        rs.getString("state"),

                                        rs.getString("country")
                                ),

                                PaymentMethod.valueOf(

                                        rs.getString("payment_method")
                                ),

                                rs.getBoolean("simulated")
                        ),

                orderId

        ).stream().findFirst();
    }


    // ==========================================
    // HELPERS
    // ==========================================

    private boolean validCoordinates(

            double lat,

            double lng

    ) {

        return Double.isFinite(lat)

                && Double.isFinite(lng)

                && Math.abs(lat) <= 90

                && Math.abs(lng) <= 180;
    }


    private ResponseStatusException badRequest(

            String message

    ) {

        return new ResponseStatusException(

                HttpStatus.BAD_REQUEST,

                message
        );
    }


    private ResponseStatusException conflict(

            String message

    ) {

        return new ResponseStatusException(

                HttpStatus.CONFLICT,

                message
        );
    }


    // ==========================================
    // DTOs
    // ==========================================

    public enum PaymentMethod {

        UPI,

        CARD,

        WALLET
    }


    public record PostalPlace(

            String locality,

            String city,

            String state,

            String country,

            double latitude,

            double longitude

    ) {}


    public record QuoteItem(

            @NotNull
            UUID menuItemId,

            @Min(1)
            @Max(50)
            int quantity

    ) {}


    public record SmartQuoteRequest(

            Double deliveryLat,

            Double deliveryLng,

            @NotEmpty
            @Size(max = 50)
            List<@NotNull @Valid QuoteItem> items

    ) {}


    public record CheckoutQuote(

            RestaurantSelectionService.RestaurantQuote quote,

            double deliveryLat,

            double deliveryLng,

            boolean simulated

    ) {}


    public record DeliveryAddress(

            @NotBlank
            @Size(max = 300)
            String addressLine,

            @NotBlank
            @Pattern(
                    regexp = "[A-Za-z0-9][A-Za-z0-9 -]{1,15}$"
            )
            String postalCode,

            @NotBlank
            @Size(max = 150)
            String locality,

            @NotBlank
            @Size(max = 150)
            String city,

            @NotBlank
            @Size(max = 150)
            String state,

            @NotBlank
            @Size(max = 100)
            String country

    ) {}


    public record CheckoutRequest(

            @NotNull
            @Valid
            CreateOrderRequest order,

            @NotNull
            @Valid
            DeliveryAddress address,

            @NotNull
            PaymentMethod method,

            Boolean simulated

    ) {}


    private record CheckoutDetails(

            DeliveryAddress address,

            PaymentMethod method,

            boolean simulated

    ) {}


    public record CheckoutReceipt(

            OrderResponse order,

            WalletPaymentResponse payment,

            DeliveryAddress address,

            PaymentMethod method,

            boolean simulated,

            List<Map<String, Object>> items

    ) {}
}