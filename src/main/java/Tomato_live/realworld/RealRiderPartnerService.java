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
public class RealRiderPartnerService {

    private final JdbcTemplate jdbc;
    private final RealWorldAccessService access;

    public RealRiderPartnerService(
            JdbcTemplate jdbc,
            RealWorldAccessService access) {
        this.jdbc = jdbc;
        this.access = access;
    }

    public record ApplyRequest(
            String name,
            String city,
            String vehicleType) {}

    public record ReviewRequest(
            String decision,
            String reason) {}

    public record AvailabilityRequest(Boolean available) {}

    public record Partner(
            UUID id,
            UUID applicantId,
            String name,
            String city,
            String vehicleType,
            String status,
            boolean available,
            OffsetDateTime availableUntil,
            String reviewReason,
            OffsetDateTime createdAt,
            OffsetDateTime reviewedAt) {}

    private static final String SELECT = """
            SELECT *,
                COALESCE(
                    available_until > clock_timestamp(),
                    FALSE
                ) AS currently_available
            FROM real_delivery_partners
            """;

    private static final RowMapper<Partner> MAPPER =
            (rs, row) -> new Partner(
                    rs.getObject("id", UUID.class),
                    rs.getObject("applicant_id", UUID.class),
                    rs.getString("name"),
                    rs.getString("city"),
                    rs.getString("vehicle_type"),
                    rs.getString("status"),
                    rs.getBoolean("currently_available"),
                    rs.getObject("available_until", OffsetDateTime.class),
                    rs.getString("review_reason"),
                    rs.getObject("created_at", OffsetDateTime.class),
                    rs.getObject("reviewed_at", OffsetDateTime.class)
            );

    @Transactional
    public Partner apply(Jwt jwt, ApplyRequest request) {

        UUID user = access.requireVerifiedCustomerForUpdate(jwt);

        if (request == null) {
            throw bad("Application is required");
        }

        String name = field(request.name(), 2, 100);
        String city = field(request.city(), 2, 100);

        String vehicle = request.vehicleType();

        if (vehicle == null || !List.of(
                "BICYCLE", "MOTORCYCLE", "SCOOTER"
        ).contains(vehicle)) {
            throw bad("Invalid vehicle type");
        }

        var existing = jdbc.query(SELECT + """
                WHERE applicant_id = ?
                  AND status IN ('PENDING','APPROVED')
                """, MAPPER, user).stream().findFirst();

        if (existing.isPresent()) {
            Partner current = existing.get();

            if (current.name().equals(name)
                    && current.city().equals(city)
                    && current.vehicleType().equals(vehicle)) {
                return current;
            }

            throw conflict("An active application already exists");
        }

        UUID id = UUID.randomUUID();

        jdbc.update("""
                INSERT INTO real_delivery_partners
                    (id, applicant_id, name, city, vehicle_type)
                VALUES (?, ?, ?, ?, ?)
                """, id, user, name, city, vehicle);

        return find(id, false);
    }

    @Transactional(readOnly = true)
    public List<Partner> myApplications(Jwt jwt) {

        UUID user = access.requireVerifiedCustomer(jwt);

        return jdbc.query(SELECT + """
                WHERE applicant_id = ?
                ORDER BY created_at DESC, id DESC
                LIMIT 50
                """, MAPPER, user);
    }

    @Transactional(readOnly = true)
    public List<Partner> reviewQueue(
            Jwt jwt, String status, int limit, int offset) {

        requireAdmin(jwt, false);

        if (status == null || !List.of(
                "PENDING", "APPROVED", "REJECTED"
        ).contains(status)) {
            throw bad("Invalid application status");
        }

        if (limit < 1 || limit > 50
                || offset < 0 || offset > 10000) {
            throw bad("Invalid pagination");
        }

        return jdbc.query(SELECT + """
                WHERE status = ?
                ORDER BY created_at, id
                LIMIT ? OFFSET ?
                """, MAPPER, status, limit, offset);
    }

    @Transactional
    public Partner review(
            Jwt jwt, UUID id, ReviewRequest request) {

        UUID admin = requireAdmin(jwt, true);

        if (request == null || request.decision() == null
                || !List.of("APPROVE", "REJECT")
                        .contains(request.decision())) {
            throw bad("Invalid review decision");
        }

        boolean approve = "APPROVE".equals(request.decision());

        String reason = approve
                ? field(request.reason() == null
                        ? "" : request.reason(), 0, 300)
                : field(request.reason(), 3, 300);

        Partner initial = find(id, false);

        // Lock the applicant before locking their application,
        // matching the lock order used by registration.
        jdbc.query("""
                SELECT id FROM users WHERE id = ? FOR UPDATE
                """,
                (rs, row) -> rs.getObject("id", UUID.class),
                initial.applicantId());

        Partner current = find(id, true);

        String target = approve ? "APPROVED" : "REJECTED";

        if (target.equals(current.status())) {
            return current;
        }

        if (!"PENDING".equals(current.status())) {
            throw conflict("Application already reviewed");
        }

        if (approve) {
            Boolean eligible = jdbc.queryForObject("""
                    SELECT EXISTS (
                        SELECT 1 FROM users
                        WHERE id = ?
                          AND enabled = TRUE
                          AND role = 'CUSTOMER'
                          AND email_verified_at IS NOT NULL
                          AND (
                              account_world = 'REAL'
                              OR real_world_enrolled_at IS NOT NULL
                          )
                    )
                    """, Boolean.class, current.applicantId());

            if (!Boolean.TRUE.equals(eligible)) {
                throw conflict("Applicant is no longer eligible");
            }
        }

        jdbc.update("""
                UPDATE real_delivery_partners
                SET status = ?,
                    reviewed_by = ?,
                    review_reason = ?,
                    reviewed_at = clock_timestamp(),
                    updated_at = clock_timestamp(),
                    available_until = NULL
                WHERE id = ?
                """, target, admin, reason, id);

        return find(id, false);
    }

    @Transactional
    public Partner availability(
            Jwt jwt, AvailabilityRequest request) {

        UUID user = access.requireVerifiedCustomerForUpdate(jwt);

        if (request == null || request.available() == null) {
            throw bad("Availability flag is required");
        }

        Partner partner = jdbc.query(SELECT + """
                WHERE applicant_id = ?
                  AND status = 'APPROVED'
                FOR UPDATE
                """, MAPPER, user).stream().findFirst()
                .orElseThrow(RealRiderPartnerService::forbidden);

        jdbc.update("""
                UPDATE real_delivery_partners
                SET available_until = CASE
                        WHEN ? THEN clock_timestamp()
                            + INTERVAL '15 minutes'
                        ELSE NULL
                    END,
                    updated_at = clock_timestamp()
                WHERE id = ?
                """, request.available(), partner.id());

        return find(partner.id(), false);
    }

    private Partner find(UUID id, boolean lock) {

        return jdbc.query(
                SELECT + " WHERE id = ?" +
                        (lock ? " FOR UPDATE" : ""),
                MAPPER,
                id
        ).stream().findFirst().orElseThrow(() ->
                new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Delivery partner not found"
                ));
    }

    private UUID requireAdmin(Jwt jwt, boolean lock) {

        if (jwt == null
                || !"ADMIN".equals(jwt.getClaimAsString("role"))
                || !"VIRTUAL".equals(jwt.getClaimAsString("world"))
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
                id, version.longValue()
        ).stream().findFirst()
                .orElseThrow(RealRiderPartnerService::forbidden);
    }

    private static String field(String text, int min, int max) {

        if (text == null) throw bad("Required field missing");

        String value = text.strip();

        if (value.length() < min
                || value.length() > max
                || value.codePoints().anyMatch(Character::isISOControl)) {
            throw bad("Invalid field");
        }

        return value;
    }

    private static ResponseStatusException bad(String message) {
        return new ResponseStatusException(
                HttpStatus.BAD_REQUEST, message);
    }

    private static ResponseStatusException conflict(String message) {
        return new ResponseStatusException(
                HttpStatus.CONFLICT, message);
    }

    private static ResponseStatusException forbidden() {
        return new ResponseStatusException(
                HttpStatus.FORBIDDEN,
                "Authorized delivery partner access required");
    }
}