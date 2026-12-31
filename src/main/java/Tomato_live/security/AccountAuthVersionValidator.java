package Tomato_live.security;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;

import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jwt.Jwt;

import org.springframework.stereotype.Component;

import java.util.UUID;

@Component
public class AccountAuthVersionValidator
        implements OAuth2TokenValidator<Jwt> {

    private final JdbcTemplate jdbc;

    private final boolean passwordRecoveryEnabled;

    private final boolean allRolesEnabled;

    public AccountAuthVersionValidator(
            JdbcTemplate jdbc,

            @Value("${tomato.email.password-reset-enabled:false}")
            boolean passwordRecoveryEnabled,

            @Value("${tomato.auth.version-check-enabled:false}")
            boolean allRolesEnabled
    ) {

        this.jdbc = jdbc;
        this.passwordRecoveryEnabled = passwordRecoveryEnabled;
        this.allRolesEnabled = allRolesEnabled;
    }

    @Override
    public OAuth2TokenValidatorResult validate(Jwt jwt) {

        try {

            String role = jwt.getClaimAsString("role");

            if (!allRolesEnabled
                    && (!passwordRecoveryEnabled
                        || !"CUSTOMER".equals(role))) {

                return OAuth2TokenValidatorResult.success();
            }

            UUID userId = UUID.fromString(jwt.getSubject());

            Object claim = jwt.getClaims().get("av");

            if (!(claim instanceof Number version)
                    || version.longValue() < 0) {

                return invalid();
            }

            Long currentVersion = jdbc.query("""
                    SELECT auth_version
                    FROM users
                    WHERE id = ?
                      AND enabled = TRUE
                      AND role = ?
                    """,
                    (rs, row) -> rs.getLong("auth_version"),
                    userId,
                    role
            ).stream().findFirst().orElse(null);

            if (currentVersion == null
                    || currentVersion.longValue()
                        != version.longValue()) {

                return invalid();
            }

            return OAuth2TokenValidatorResult.success();

        } catch (RuntimeException exception) {

            // Never accept an unverified session during DB failure.
            return invalid();
        }
    }

    private OAuth2TokenValidatorResult invalid() {

        return OAuth2TokenValidatorResult.failure(
                new OAuth2Error(
                        "invalid_token",
                        "Account session is invalid or expired",
                        null
                )
        );
    }
}