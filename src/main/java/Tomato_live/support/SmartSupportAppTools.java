package Tomato_live.support;

import Tomato_live.notification.NotificationService;

import Tomato_live.order.OrderAuthorizationService;

import Tomato_live.restaurant.CatalogQueryService;

import org.springframework.jdbc.core.JdbcTemplate;

import org.springframework.security.oauth2.jwt.Jwt;

import org.springframework.stereotype.Service;

import java.math.BigDecimal;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

import java.util.regex.Pattern;

@Service
public class SmartSupportAppTools {

    private static final int MAX_RESULTS = 12;

    private static final ZoneId INDIA_ZONE =
            ZoneId.of("Asia/Kolkata");


    private static final DateTimeFormatter DATE_FORMAT =

            DateTimeFormatter.ofPattern(
                    "dd MMM yyyy, hh:mm a"
            ).withZone(INDIA_ZONE);


    private static final Pattern BUDGET_PATTERN =

            Pattern.compile(

                    "(?i)(?:under|below|less than|within|budget|upto|up to)"
                            + "\\s*(?:₹|rs\\.?\\s*)?"
                            + "(\\d{1,7}(?:\\.\\d{1,2})?)"
            );


    private final JdbcTemplate jdbc;

    private final CatalogQueryService catalogService;

    private final NotificationService notificationService;

    private final OrderAuthorizationService authorization;


    public SmartSupportAppTools(

            JdbcTemplate jdbc,

            CatalogQueryService catalogService,

            NotificationService notificationService,

            OrderAuthorizationService authorization

    ) {

        this.jdbc = jdbc;

        this.catalogService = catalogService;

        this.notificationService = notificationService;

        this.authorization = authorization;
    }


    // =========================================
    // EXTENDED APP INTELLIGENCE ROUTER
    // =========================================

    public Optional<SmartSupportService.ChatResponse> tryAnswer(

            SmartSupportService.ChatRequest request,

            Jwt jwt

    ) {

        UUID customerId =
                authorization.requireCustomer(jwt);


        String text = request.question()

                .strip()

                .toLowerCase(Locale.ROOT);


        if (contains(text,

                "notification",
                "notifications",
                "नोटिफिकेशन"

        ) && contains(text,

                "my",
                "mere",
                "unread",
                "how many",
                "kitne",
                "show",
                "latest",
                "recent"

        )) {

            return Optional.of(
                    notifications(customerId)
            );
        }


        if (contains(text,

                "transaction",
                "transactions",
                "wallet history",
                "transaction history",
                "coin history",
                "payment history"

        ) && !contains(text,

                "how to",
                "kaise",
                "what is"

        )) {

            return Optional.of(
                    transactionHistory(customerId)
            );
        }


        if (

                contains(text,
                        "order",
                        "orders",
                        "ऑर्डर"
                )

                &&

                contains(text,
                        "show",
                        "list",
                        "recent",
                        "last order",
                        "history",
                        "dikhao",
                        "batao"
                )

                &&

                !contains(text,
                        "how many",
                        "count",
                        "kitne",
                        "kitni",
                        "total",
                        "how to"
                )

        ) {

            String filter = "ALL";


            if (contains(text, "active", "ongoing")) {

                filter = "ACTIVE";

            } else if (contains(text,

                    "delivered",
                    "completed",
                    "past"

            )) {

                filter = "DELIVERED";

            } else if (contains(text,

                    "cancelled",
                    "canceled"

            )) {

                filter = "CANCELLED";
            }


            return Optional.of(
                    orderHistory(customerId, filter)
            );
        }


        if (

                contains(text, "restaurant", "restaurants")

                &&

                contains(text,

                        "available",
                        "list",
                        "show",
                        "which",
                        "how many",
                        "kitne",
                        "kaun",
                        "dikhao"

                )

                &&

                !contains(text,

                        "my order",
                        "mera order",
                        "assigned",
                        "picked up",
                        "my food",
                        "pickup",
                        "menu",
                        "price"

                )

        ) {

            return Optional.of(
                    restaurants()
            );
        }


        if (

                contains(text,
                        "food categories",
                        "menu categories",
                        "available categories",
                        "food category"
                )

        ) {

            return Optional.of(
                    foodCategories()
            );
        }


        if (isFoodRequest(text, request.topic())) {

            return Optional.of(
                    searchFood(text)
            );
        }


        return Optional.empty();
    }


    // =========================================
    // LIVE RESTAURANT DISCOVERY
    // =========================================

    private SmartSupportService.ChatResponse restaurants() {

        Long count = jdbc.queryForObject(

                """
                SELECT COUNT(*)

                FROM restaurant_profiles r

                JOIN users u
                  ON u.id = r.user_id

                WHERE r.accepting_orders = TRUE

                  AND r.admin_removed = FALSE

                  AND u.enabled = TRUE

                  AND u.role = 'RESTAURANT'
                """,

                Long.class
        );


        var restaurants =

                catalogService.findRestaurants(

                        MAX_RESULTS,

                        0
                );


        if (restaurants.isEmpty()) {

            return response(

                    "There are no restaurants accepting orders right now.",

                    "CATALOG",

                    "get_available_restaurants"
            );
        }


        StringBuilder answer = new StringBuilder();


        answer.append("Currently, ")

                .append(count == null ? 0 : count)

                .append(" restaurants are accepting orders.\n\n");


        int position = 1;


        for (var restaurant : restaurants) {

            answer.append(position++)

                    .append(". ")

                    .append(restaurant.name())

                    .append("\n   Available food items: ")

                    .append(restaurant.availableItems())

                    .append("\n\n");
        }


        if (count != null && count > MAX_RESULTS) {

            answer.append(

                    "Showing the first "

                            + MAX_RESULTS

                            + " available restaurants.\n\n"
            );
        }


        answer.append(

                "Availability is checked from the current restaurant catalog."
        );


        return response(

                answer.toString(),

                "CATALOG",

                "get_available_restaurants"
        );
    }


    // =========================================
    // LIVE FOOD CATEGORIES
    // =========================================

    private SmartSupportService.ChatResponse foodCategories() {

        List<String> categories =
                catalogService.findCategories();


        if (categories.isEmpty()) {

            return response(

                    "No food categories are currently available.",

                    "CATALOG",

                    "get_food_categories"
            );
        }


        String answer =

                "Here are the food categories currently available:\n\n"

                        + String.join(
                                "\n",
                                categories.stream()
                                        .map(item -> "• " + item)
                                        .toList()
                        )

                        + "\n\nTell me which category you would like to explore.";


        return response(

                answer,

                "CATALOG",

                "get_food_categories"
        );
    }


    // =========================================
    // LIVE FOOD SEARCH
    // =========================================

    private SmartSupportService.ChatResponse searchFood(

            String text

    ) {

        BigDecimal maximumPrice =
                extractBudget(text);


        Boolean vegetarian =
                null;


        if (contains(text,

                "non-veg",
                "non veg",
                "non vegetarian",
                "non-vegetarian"

        )) {

            vegetarian = false;


        } else if (contains(text,

                "vegetarian",
                "veg food",
                "veg items",
                "pure veg"

        )) {

            vegetarian = true;
        }


        String search =
                extractFoodName(text);


        List<FoodResult> items = jdbc.query(

                """
                SELECT

                    m.name,

                    m.category,

                    m.price,

                    m.vegetarian,

                    u.name AS restaurant_name

                FROM menu_items m

                JOIN restaurant_profiles r

                  ON r.user_id = m.restaurant_id

                JOIN users u

                  ON u.id = r.user_id

                WHERE m.available = TRUE

                  AND r.accepting_orders = TRUE

                  AND r.admin_removed = FALSE

                  AND u.enabled = TRUE

                  AND u.role = 'RESTAURANT'

                  AND (

                      CAST(? AS TEXT) IS NULL

                      OR POSITION(

                          LOWER(CAST(? AS TEXT))

                          IN LOWER(m.name)

                      ) > 0

                      OR POSITION(

                          LOWER(CAST(? AS TEXT))

                          IN LOWER(m.category)

                      ) > 0

                      OR POSITION(

                          LOWER(CAST(? AS TEXT))

                          IN LOWER(u.name)

                      ) > 0

                  )

                  AND (

                      CAST(? AS BOOLEAN) IS NULL

                      OR m.vegetarian = ?

                  )

                  AND (

                      CAST(? AS NUMERIC) IS NULL

                      OR m.price <= ?

                  )

                ORDER BY

                    m.price ASC,

                    m.name ASC,

                    u.name ASC

                LIMIT ?
                """,

                (rs, rowNum) -> new FoodResult(

                        rs.getString("name"),

                        rs.getString("category"),

                        rs.getBigDecimal("price"),

                        rs.getBoolean("vegetarian"),

                        rs.getString("restaurant_name")
                ),

                search,

                search,

                search,

                search,

                vegetarian,

                vegetarian,

                maximumPrice,

                maximumPrice,

                MAX_RESULTS
        );


        if (items.isEmpty()) {

            String description =

                    search == null
                            ? "your selected filters"
                            : "\"" + search + "\"";


            return response(

                    "I couldn't find available food matching "

                            + description

                            + " right now. Try another food name, "

                            + "category or price range.",

                    "CATALOG",

                    "search_available_food"
            );
        }


        StringBuilder answer = new StringBuilder();


        answer.append(

                "I've checked the latest food catalog for you.\n"
        );


        if (maximumPrice != null) {

            answer.append("\nMaximum budget: ")

                    .append(coins(maximumPrice))

                    .append(" TC\n");
        }


        if (vegetarian != null) {

            answer.append("\nPreference: ")

                    .append(
                            vegetarian
                                    ? "Vegetarian"
                                    : "Non-vegetarian"
                    )

                    .append("\n");
        }


        answer.append("\n");


        int position = 1;


        for (FoodResult item : items) {

            answer.append(position++)

                    .append(". ")

                    .append(item.name())

                    .append(" — ")

                    .append(coins(item.price()))

                    .append(" TC\n")

                    .append("   ")

                    .append(item.restaurantName())

                    .append(" | ")

                    .append(
                            item.vegetarian()
                                    ? "Vegetarian"
                                    : "Non-vegetarian"
                    )

                    .append("\n\n");
        }


        answer.append(

                "These are available menu listings, sorted by price. "

                        + "Final price and availability are confirmed during checkout."
        );


        return response(

                answer.toString(),

                "CATALOG",

                "search_available_food"
        );
    }


    // =========================================
    // LIVE ORDER HISTORY
    // =========================================

    private SmartSupportService.ChatResponse orderHistory(

            UUID customerId,

            String filter

    ) {

        List<OrderHistoryItem> orders = jdbc.query(

                """
                SELECT

                    o.id,

                    o.description,

                    o.status,

                    o.payment_status,

                    o.total,

                    o.created_at,

                    u.name AS restaurant_name

                FROM orders o

                JOIN users u

                  ON u.id = o.restaurant_id

                WHERE o.customer_id = ?

                  AND o.hidden_at IS NULL

                  AND (

                      ? = 'ALL'

                      OR (

                          ? = 'ACTIVE'

                          AND o.status NOT IN (

                              'DELIVERED',

                              'CANCELLED'

                          )
                      )

                      OR (

                          ? = 'DELIVERED'

                          AND o.status = 'DELIVERED'
                      )

                      OR (

                          ? = 'CANCELLED'

                          AND o.status = 'CANCELLED'
                      )
                  )

                ORDER BY o.created_at DESC

                LIMIT ?
                """,

                (rs, rowNum) -> new OrderHistoryItem(

                        rs.getObject("id", UUID.class),

                        rs.getString("description"),

                        rs.getString("status"),

                        rs.getString("payment_status"),

                        rs.getBigDecimal("total"),

                        rs.getString("restaurant_name"),

                        rs.getObject(
                                "created_at",
                                OffsetDateTime.class
                        ).toInstant()
                ),

                customerId,

                filter,

                filter,

                filter,

                filter,

                MAX_RESULTS
        );


        if (orders.isEmpty()) {

            return response(

                    "You don't have any matching orders in your history.",

                    "ORDERS",

                    "get_customer_order_history"
            );
        }


        String heading = switch (filter) {

            case "ACTIVE" -> "Your recent active orders";

            case "DELIVERED" -> "Your recent delivered orders";

            case "CANCELLED" -> "Your recent cancelled orders";

            default -> "Your recent orders";
        };


        StringBuilder answer = new StringBuilder();


        answer.append(heading)

                .append(":\n\n");


        for (OrderHistoryItem order : orders) {

            answer.append(order.description())

                    .append("\nOrder #")

                    .append(
                            order.id().toString()
                                    .substring(0, 8)
                                    .toUpperCase(Locale.ROOT)
                    )

                    .append("\nRestaurant: ")

                    .append(order.restaurantName())

                    .append("\nStatus: ")

                    .append(formatStatus(order.status()))

                    .append("\nPayment: ")

                    .append(formatStatus(order.paymentStatus()))

                    .append("\nAmount: ")

                    .append(coins(order.total()))

                    .append(" TC")

                    .append("\nDate: ")

                    .append(DATE_FORMAT.format(order.createdAt()))

                    .append("\n\n");
        }


        answer.append(

                "Showing up to "

                        + MAX_RESULTS

                        + " recent matching orders. "

                        + "You can open My Orders for the complete history."
        );


        return response(

                answer.toString(),

                "ORDERS",

                "get_customer_order_history"
        );
    }


    // =========================================
    // NOTIFICATION INTELLIGENCE
    // =========================================

    private SmartSupportService.ChatResponse notifications(

            UUID customerId

    ) {

        var result = notificationService.getNotifications(

                customerId,

                0,

                5,

                true
        );


        long count =
                result.unreadCount();


        if (count == 0) {

            return response(

                    "You're all caught up! You don't have any unread notifications.",

                    "NOTIFICATIONS",

                    "get_customer_notifications"
            );
        }


        StringBuilder answer = new StringBuilder();


        answer.append("You currently have ")

                .append(count)

                .append(" unread notifications.\n\n");


        for (var notification : result.notifications()) {

            answer.append("• ")

                    .append(notification.title())

                    .append("\n")

                    .append(notification.message())

                    .append("\n")

                    .append(
                            DATE_FORMAT.format(
                                    notification.createdAt()
                            )
                    )

                    .append("\n\n");
        }


        if (count > 5) {

            answer.append("Showing your latest 5 unread notifications.");
        }


        return response(

                answer.toString(),

                "NOTIFICATIONS",

                "get_customer_notifications"
        );
    }


    // =========================================
    // WALLET TRANSACTION HISTORY
    // =========================================

    private SmartSupportService.ChatResponse transactionHistory(

            UUID customerId

    ) {

        List<TransactionItem> transactions = jdbc.query(

                """
                SELECT

                    transaction_type,

                    reason,

                    amount,

                    balance_after,

                    created_at

                FROM wallet_transactions

                WHERE customer_id = ?

                ORDER BY created_at DESC

                LIMIT 10
                """,

                (rs, rowNum) -> new TransactionItem(

                        rs.getString("transaction_type"),

                        rs.getString("reason"),

                        rs.getBigDecimal("amount"),

                        rs.getBigDecimal("balance_after"),

                        rs.getObject(

                                "created_at",

                                OffsetDateTime.class

                        ).toInstant()
                ),

                customerId
        );


        if (transactions.isEmpty()) {

            return response(

                    "There are no wallet transactions in your account yet.",

                    "WALLET",

                    "get_wallet_transactions"
            );
        }


        StringBuilder answer = new StringBuilder();


        answer.append("Here are your latest wallet transactions.\n\n");


        for (TransactionItem transaction : transactions) {

            boolean credit =

                    "CREDIT".equals(
                            transaction.type()
                    );


            answer.append(
                            credit ? "+ " : "- "
                    )

                    .append(coins(transaction.amount()))

                    .append(" TC — ")

                    .append(
                            formatStatus(transaction.reason())
                    )

                    .append("\nBalance after transaction: ")

                    .append(
                            coins(transaction.balanceAfter())
                    )

                    .append(" TC\n")

                    .append(
                            DATE_FORMAT.format(
                                    transaction.createdAt()
                            )
                    )

                    .append("\n\n");
        }


        return response(

                answer.toString(),

                "WALLET",

                "get_wallet_transactions"
        );
    }


    // =========================================
    // FOOD INTENT DETECTION
    // =========================================

    private boolean isFoodRequest(

            String text,

            String previousTopic

    ) {

        if (contains(text,

                "my wallet",
                "quiz",
                "my order",
                "mera order",
                "payment status",
                "daily claim",
                "weekly claim",
                "how to order",
                "how to cook",
                "recipe"

        )) {

            return false;
        }


        return contains(text,

                "available food",
                "available dishes",
                "show food",
                "food under",
                "food below",
                "food within",
                "food items",
                "what food",
                "menu",
                "vegetarian",
                "veg items",
                "non-veg",
                "non veg",
                "food price",
                "price of",
                "food cost",
                "cheapest food",
                "kitne ka",
                "kitne ki",
                "kya price",
                "kya cost"

        )

        ||

        (

                "CATALOG".equals(previousTopic)

                && BUDGET_PATTERN.matcher(text).find()

        )

        ||

        (

                contains(text, "price", "cost", "available")

                && contains(text,

                        "burger",
                        "pizza",
                        "naan",
                        "rice",
                        "biryani",
                        "paneer",
                        "chicken",
                        "noodles",
                        "sandwich",
                        "pasta",
                        "dosa",
                        "thali"

                )
        );
    }


    // =========================================
    // EXTRACT FOOD NAME
    // =========================================

    private String extractFoodName(String text) {

        String search = BUDGET_PATTERN

                .matcher(text)

                .replaceAll(" ");


        search = search.replaceAll(

                "(?i)\\b(?:non[- ]?vegetarian|non[- ]?veg|vegetarian|veg|pure veg)\\b",

                " "
        );


        search = search.replaceAll(

                "(?i)\\b(?:how much|what is|what are|kitne ka|kitne ki|kya price|kya cost)\\b",

                " "
        );


        search = search.replaceAll(

                "(?i)\\b(?:show|find|give|tell|me|the|a|an|of|for|please|available|availability|food|foods|items|item|dishes|dish|menu|price|prices|cost|cheapest|cheap|some|any|is|are|do|you|have|hai|hain|ka|ki|mein|mai|mujhe|dikhao|batao|in|on|tomato|app|tc|coins)\\b",

                " "
        );


        search = search.replaceAll(

                "[^\\p{L}\\p{N}\\s-]",

                " "
        );


        search = search.replaceAll(

                "\\s+",

                " "
        ).strip();


        if (search.isBlank()) {

            return null;
        }


        return search.length() > 100

                ? search.substring(0, 100)

                : search;
    }


    private BigDecimal extractBudget(String text) {

        var matcher =
                BUDGET_PATTERN.matcher(text);


        if (!matcher.find()) {

            return null;
        }


        try {

            BigDecimal value =

                    new BigDecimal(
                            matcher.group(1)
                    );


            return value.signum() > 0

                    ? value

                    : null;


        } catch (NumberFormatException exception) {

            return null;
        }
    }


    // =========================================
    // HELPERS
    // =========================================

    private boolean contains(

            String text,

            String... values

    ) {

        for (String value : values) {

            if (text.contains(value)) {

                return true;
            }
        }

        return false;
    }


    private String formatStatus(String value) {

        if (value == null) {

            return "Unknown";
        }


        String text = value

                .replace('_', ' ')

                .toLowerCase(Locale.ROOT);


        if (text.isBlank()) {

            return "Unknown";
        }


        return Character.toUpperCase(text.charAt(0))

                + text.substring(1);
    }


    private String coins(BigDecimal value) {

        return value == null

                ? "0"

                : value.stripTrailingZeros().toPlainString();
    }


    private SmartSupportService.ChatResponse response(

            String answer,

            String topic,

            String tool

    ) {

        return new SmartSupportService.ChatResponse(

                answer,

                "LIVE_DATA",

                topic,

                null,

                null,

                null,

                List.of(tool),

                Instant.now()
        );
    }


    // =========================================
    // RESPONSE RECORDS
    // =========================================

    private record FoodResult(

            String name,

            String category,

            BigDecimal price,

            boolean vegetarian,

            String restaurantName

    ) {
    }


    private record OrderHistoryItem(

            UUID id,

            String description,

            String status,

            String paymentStatus,

            BigDecimal total,

            String restaurantName,

            Instant createdAt

    ) {
    }


    private record TransactionItem(

            String type,

            String reason,

            BigDecimal amount,

            BigDecimal balanceAfter,

            Instant createdAt

    ) {
    }
}