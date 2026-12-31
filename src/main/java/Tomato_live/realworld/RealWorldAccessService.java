package Tomato_live.realworld;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.UUID;

@Service
public class RealWorldAccessService {

    private final JdbcTemplate jdbc;

    public RealWorldAccessService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public UUID requireVerifiedCustomer(Jwt jwt) {

        UUID id = requireRealIdentity(jwt);
        long version = requireAuthVersion(jwt);

        Boolean permitted = jdbc.queryForObject("""
                SELECT EXISTS (
                    SELECT 1
                    FROM users
                    WHERE id = ?
                      AND auth_version = ?
                      AND enabled = TRUE
                      AND role = 'CUSTOMER'
                      AND email_verified_at IS NOT NULL
                      AND (
                          account_world = 'REAL'
                          OR real_world_enrolled_at IS NOT NULL
                      )
                )
                """,
                Boolean.class,
                id,
                version
        );

        if (!Boolean.TRUE.equals(permitted)) {
            throw forbidden();
        }

        return id;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public UUID requireVerifiedCustomerForUpdate(Jwt jwt) {

        UUID id = requireRealIdentity(jwt);
        long version = requireAuthVersion(jwt);

        return jdbc.query("""
                SELECT id
                FROM users
                WHERE id = ?
                  AND auth_version = ?
                  AND enabled = TRUE
                  AND role = 'CUSTOMER'
                  AND email_verified_at IS NOT NULL
                  AND (
                      account_world = 'REAL'
                      OR real_world_enrolled_at IS NOT NULL
                  )
                FOR UPDATE
                """,
                (rs, row) -> rs.getObject("id", UUID.class),
                id,
                version
        ).stream()
                .findFirst()
                .orElseThrow(this::forbidden);
    }

    private UUID requireRealIdentity(Jwt jwt) {

        if (jwt == null
                || !"REAL".equals(jwt.getClaimAsString("world"))
                || !"CUSTOMER".equals(jwt.getClaimAsString("role"))) {

            throw forbidden();
        }

        try {
            return UUID.fromString(jwt.getSubject());
        } catch (IllegalArgumentException exception) {
            throw forbidden();
        }
    }

    private long requireAuthVersion(Jwt jwt) {

        Object version = jwt.getClaims().get("av");

        if (!(version instanceof Number number)) {
            throw forbidden();
        }

        return number.longValue();
    }

    private ResponseStatusException forbidden() {

        return new ResponseStatusException(
                HttpStatus.FORBIDDEN,
                "Verified Real World account required"
        );
    }
}
