package Tomato_live.realworld;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

@Service
public class RealRestaurantPartnerService {

    private final JdbcTemplate jdbc;
    private final RealWorldAccessService access;

    public RealRestaurantPartnerService(
            JdbcTemplate jdbc,
            RealWorldAccessService access
    ) {
        this.jdbc = jdbc;
        this.access = access;
    }

    public record ApplyRequest(
            String name,
            String city,
            String description
    ) {}

    public record ReviewRequest(
            String decision,
            String reason
    ) {}

    public record MenuRequest(
            String name,
            String description,
            long pricePaise
    ) {}

    public record PublishRequest(Boolean active) {}

    public record Application(
            UUID id,
            UUID applicantId,
            String name,
            String city,
            String description,
            String status,
            UUID restaurantId,
            String reviewReason,
            OffsetDateTime createdAt,
            OffsetDateTime reviewedAt
    ) {}

    public record PartnerRestaurant(
            UUID id,
            String name,
            String city,
            String description,
            boolean active,
            String memberRole
    ) {}

    public record PartnerMenuItem(
            UUID id,
            String name,
            String description,
            long pricePaise,
            boolean available
    ) {}

    private static final RowMapper<Application> APPLICATION =
            (rs, row) -> new Application(
                rs.getObject("id", UUID.class),
                rs.getObject("applicant_id", UUID.class),
                rs.getString("name"),
                rs.getString("city"),
                rs.getString("description"),
                rs.getString("status"),
                rs.getObject("restaurant_id", UUID.class),
                rs.getString("review_reason"),
                rs.getObject("created_at", OffsetDateTime.class),
                rs.getObject("reviewed_at", OffsetDateTime.class)
            );

    private static final RowMapper<PartnerRestaurant> RESTAURANT =
            (rs, row) -> new PartnerRestaurant(
                rs.getObject("id", UUID.class),
                rs.getString("name"),
                rs.getString("city"),
                rs.getString("description"),
                rs.getBoolean("active"),
                rs.getString("member_role")
            );

    private static final RowMapper<PartnerMenuItem> MENU =
            (rs, row) -> new PartnerMenuItem(
                rs.getObject("id", UUID.class),
                rs.getString("name"),
                rs.getString("description"),
                rs.getLong("price_paise"),
                rs.getBoolean("available")
            );

    // ==========================================
    // PARTNER APPLICATION
    // ==========================================

    @Transactional
    public Application apply(Jwt jwt, ApplyRequest request) {

        UUID applicant = access.requireVerifiedCustomerForUpdate(jwt);

        if (request == null) {
            throw bad("Application is required");
        }

        String name = field(request.name(), 2, 150);
        String city = field(request.city(), 2, 100);
        String description = optional(request.description(), 500);

        var existing = jdbc.query("""
                SELECT *
                FROM real_restaurant_applications
                WHERE applicant_id = ?
                  AND status IN ('PENDING', 'APPROVED')
                """,
                APPLICATION,
                applicant
        ).stream().findFirst();

        if (existing.isPresent()) {

            Application a = existing.get();

            if (a.name().equals(name)
                    && a.city().equals(city)
                    && a.description().equals(description)) {
                return a;
            }

            throw conflict("An active application already exists");
        }

        UUID id = UUID.randomUUID();

        jdbc.update("""
                INSERT INTO real_restaurant_applications (
                    id, applicant_id, name, city, description
                )
                VALUES (?, ?, ?, ?, ?)
                """,
                id, applicant, name, city, description
        );

        return application(id, false);
    }

    @Transactional(readOnly = true)
    public List<Application> myApplications(Jwt jwt) {

        UUID applicant = access.requireVerifiedCustomer(jwt);

        return jdbc.query("""
                SELECT *
                FROM real_restaurant_applications
                WHERE applicant_id = ?
                ORDER BY created_at DESC, id DESC
                LIMIT 50
                """,
                APPLICATION,
                applicant
        );
    }

    // ==========================================
    // ADMIN REVIEW
    // ==========================================

    @Transactional(readOnly = true)
    public List<Application> reviewQueue(
            Jwt jwt,
            String status,
            int limit,
            int offset
    ) {
        requireAdmin(jwt, false);

        pages(limit, offset);

        if (status == null || !List.of(
                "PENDING", "APPROVED", "REJECTED"
        ).contains(status)) {
            throw bad("Invalid application status");
        }

        return jdbc.query("""
                SELECT *
                FROM real_restaurant_applications
                WHERE status = ?
                ORDER BY created_at, id
                LIMIT ? OFFSET ?
                """,
                APPLICATION,
                status, limit, offset
        );
    }

    @Transactional
    public Application review(
            Jwt jwt,
            UUID id,
            ReviewRequest request
    ) {

        UUID admin = requireAdmin(jwt, true);

        if (request == null
                || request.decision() == null
                || !List.of("APPROVE", "REJECT")
                    .contains(request.decision())) {
            throw bad("Choose APPROVE or REJECT");
        }

        boolean approve = "APPROVE".equals(request.decision());

        String reason = approve
                ? optional(request.reason(), 300)
                : field(request.reason(), 3, 300);

        Application application = application(id, true);

        String target = approve ? "APPROVED" : "REJECTED";

        if (target.equals(application.status())) {
            return application;
        }

        if (!"PENDING".equals(application.status())) {
            throw conflict("Application already reviewed");
        }

        UUID restaurant = null;

        if (approve) {

            boolean eligible = !jdbc.query("""
                    SELECT id
                    FROM users
                    WHERE id = ?
                      AND enabled = TRUE
                      AND role = 'CUSTOMER'
                      AND email_verified_at IS NOT NULL
                      AND (
                          account_world = 'REAL'
                          OR real_world_enrolled_at IS NOT NULL
                      )
                    FOR SHARE
                    """,
                    (rs, row) -> rs.getObject("id", UUID.class),
                    application.applicantId()
            ).isEmpty();

            if (!eligible) {
                throw conflict("Applicant is not eligible");
            }

            restaurant = UUID.randomUUID();

            jdbc.update("""
                    INSERT INTO real_restaurants (
                        id, name, city, description,
                        environment, active
                    )
                    VALUES (?, ?, ?, ?, 'TEST', FALSE)
                    """,
                    restaurant,
                    application.name(),
                    application.city(),
                    application.description()
            );

            jdbc.update("""
                    INSERT INTO real_restaurant_members (
                        restaurant_id, user_id, member_role
                    )
                    VALUES (?, ?, 'OWNER')
                    """,
                    restaurant,
                    application.applicantId()
            );
        }

        int updated = jdbc.update("""
                UPDATE real_restaurant_applications
                SET status = ?,
                    restaurant_id = ?,
                    reviewed_by = ?,
                    reviewed_at = clock_timestamp(),
                    review_reason = ?
                WHERE id = ?
                  AND status = 'PENDING'
                """,
                target,
                restaurant,
                admin,
                reason,
                id
        );

        if (updated != 1) {
            throw conflict("Application state changed");
        }

        return application(id, false);
    }

    // ==========================================
    // PARTNER RESTAURANTS
    // ==========================================

    @Transactional(readOnly = true)
    public List<PartnerRestaurant> restaurants(Jwt jwt) {

        UUID user = access.requireVerifiedCustomer(jwt);

        return jdbc.query("""
                SELECT r.id, r.name, r.city, r.description,
                       r.active, m.member_role
                FROM real_restaurant_members m
                JOIN real_restaurants r
                  ON r.id = m.restaurant_id
                WHERE m.user_id = ?
                  AND m.active = TRUE
                  AND r.environment = 'TEST'
                ORDER BY r.name, r.id
                LIMIT 50
                """,
                RESTAURANT,
                user
        );
    }

    @Transactional(readOnly = true)
    public List<PartnerMenuItem> menu(
            Jwt jwt,
            UUID restaurant,
            int limit,
            int offset
    ) {

        UUID user = access.requireVerifiedCustomer(jwt);

        requireMembership(user, restaurant, false);

        pages(limit, offset);

        return jdbc.query("""
                SELECT id, name, description, price_paise, available
                FROM real_menu_items
                WHERE restaurant_id = ?
                ORDER BY name, id
                LIMIT ? OFFSET ?
                """,
                MENU,
                restaurant,
                limit,
                offset
        );
    }

    @Transactional
    public PartnerMenuItem addMenu(
            Jwt jwt,
            UUID restaurant,
            MenuRequest request
    ) {

        UUID user = access.requireVerifiedCustomerForUpdate(jwt);

        requireMembership(user, restaurant, true);

        if (request == null
                || request.pricePaise() < 100
                || request.pricePaise() > 1000000) {
            throw bad("Invalid test price");
        }

        String name = field(request.name(), 2, 150);

        String description = optional(request.description(), 500);

        var existing = jdbc.query("""
                SELECT id, name, description, price_paise, available
                FROM real_menu_items
                WHERE restaurant_id = ?
                  AND lower(name) = lower(?)
                ORDER BY id
                LIMIT 2
                """,
                MENU,
                restaurant,
                name
        );

        if (!existing.isEmpty()) {

            PartnerMenuItem item = existing.getFirst();

            if (existing.size() == 1
                    && item.description().equals(description)
                    && item.pricePaise() == request.pricePaise()) {
                return item;
            }

            throw conflict("Menu item name is already used");
        }

        UUID id = UUID.randomUUID();

        jdbc.update("""
                INSERT INTO real_menu_items (
                    id, restaurant_id, name,
                    description, price_paise, available
                )
                VALUES (?, ?, ?, ?, ?, TRUE)
                """,
                id,
                restaurant,
                name,
                description,
                request.pricePaise()
        );

        return new PartnerMenuItem(
            id, name, description,
            request.pricePaise(), true
        );
    }

    // ==========================================
    // PUBLISH OR UNPUBLISH RESTAURANT
    // ==========================================

    @Transactional
    public PartnerRestaurant publish(
            Jwt jwt,
            UUID restaurant,
            PublishRequest request
    ) {

        UUID user = access.requireVerifiedCustomerForUpdate(jwt);

        PartnerRestaurant current =
                requireMembership(user, restaurant, true);

        if (!"OWNER".equals(current.memberRole())) {
            throw forbidden();
        }

        if (request == null || request.active() == null) {
            throw bad("Active flag is required");
        }

        if (request.active()
                && !Boolean.TRUE.equals(jdbc.queryForObject("""
                    SELECT EXISTS (
                        SELECT 1 FROM real_menu_items
                        WHERE restaurant_id = ?
                          AND available = TRUE
                    )
                    """, Boolean.class, restaurant))) {

            throw conflict("Add an available menu item first");
        }

        jdbc.update("""
                UPDATE real_restaurants
                SET active = ?
                WHERE id = ?
                """,
                request.active(),
                restaurant
        );

        return new PartnerRestaurant(
            current.id(),
            current.name(),
            current.city(),
            current.description(),
            request.active(),
            current.memberRole()
        );
    }

    // ==========================================
    // AUTHORIZATION HELPERS
    // ==========================================

    private PartnerRestaurant requireMembership(
            UUID user,
            UUID restaurant,
            boolean lock
    ) {
        return jdbc.query("""
                SELECT r.id, r.name, r.city, r.description,
                       r.active, m.member_role
                FROM real_restaurant_members m
                JOIN real_restaurants r
                  ON r.id = m.restaurant_id
                WHERE m.user_id = ?
                  AND m.restaurant_id = ?
                  AND m.active = TRUE
                  AND r.environment = 'TEST'
                """ + (lock ? " FOR UPDATE OF r, m" : ""),
                RESTAURANT,
                user,
                restaurant
        ).stream().findFirst().orElseThrow(this::forbidden);
    }

    private Application application(UUID id, boolean lock) {

        return jdbc.query(
            "SELECT * FROM real_restaurant_applications WHERE id = ?"
                + (lock ? " FOR UPDATE" : ""),
            APPLICATION,
            id
        ).stream().findFirst().orElseThrow(() ->
            new ResponseStatusException(
                HttpStatus.NOT_FOUND,
                "Application not found"
            )
        );
    }

    private UUID requireAdmin(Jwt jwt, boolean lock) {

        if (jwt == null
                || !"ADMIN".equals(jwt.getClaimAsString("role"))
                || "REAL".equals(jwt.getClaimAsString("world"))
                || !(jwt.getClaims().get("av") instanceof Number version)) {
            throw forbidden();
        }

        UUID id;

        try {
            id = UUID.fromString(jwt.getSubject());
        } catch (RuntimeException ex) {
            throw forbidden();
        }

        return jdbc.query("""
                SELECT id FROM users
                WHERE id = ?
                  AND auth_version = ?
                  AND role = 'ADMIN'
                  AND enabled = TRUE
                """ + (lock ? " FOR UPDATE" : ""),
                (rs, row) -> rs.getObject("id", UUID.class),
                id,
                version.longValue()
        ).stream().findFirst().orElseThrow(this::forbidden);
    }

    private static void pages(int limit, int offset) {

        if (limit < 1 || limit > 50
                || offset < 0 || offset > 10000) {
            throw bad("Invalid pagination");
        }
    }

    private static String optional(String value, int max) {
        return value == null ? "" : field(value, 0, max);
    }

    private static String field(String value, int min, int max) {

        if (value == null) {
            throw bad("Required field missing");
        }

        String cleaned = value.strip();

        if (cleaned.length() < min
                || cleaned.length() > max
                || cleaned.codePoints().anyMatch(Character::isISOControl)) {
            throw bad("Invalid field");
        }

        return cleaned;
    }

    private static ResponseStatusException bad(String message) {
        return new ResponseStatusException(
            HttpStatus.BAD_REQUEST, message
        );
    }

    private static ResponseStatusException conflict(String message) {
        return new ResponseStatusException(
            HttpStatus.CONFLICT, message
        );
    }

    private ResponseStatusException forbidden() {
        return new ResponseStatusException(
            HttpStatus.FORBIDDEN, "Partner access denied"
        );
    }
}
