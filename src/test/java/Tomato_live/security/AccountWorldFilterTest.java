package Tomato_live.security;

import Tomato_live.user.AccountWorld;
import Tomato_live.user.Role;
import Tomato_live.user.User;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

import javax.crypto.spec.SecretKeySpec;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class AccountWorldFilterTest {

    private final AccountWorldFilter filter =
            new AccountWorldFilter();

    @AfterEach
    void cleanup() {
        SecurityContextHolder.clearContext();
    }

    private void authenticate(String world) {

        var builder = Jwt.withTokenValue("test-token")
                .header("alg", "HS256")
                .subject(UUID.randomUUID().toString())
                .claim("role", "CUSTOMER");

        if (world != null) {
            builder.claim("world", world);
        }

        JwtAuthenticationToken authentication =
                new JwtAuthenticationToken(
                        builder.build(),
                        List.of(
                                new SimpleGrantedAuthority(
                                        "ROLE_CUSTOMER"
                                )
                        )
                );

        SecurityContextHolder.getContext()
                .setAuthentication(authentication);
    }

    private void check(
            String method,
            String path,
            boolean allowed
    ) throws Exception {

        MockHttpServletRequest request =
                new MockHttpServletRequest(method, path);

        MockHttpServletResponse response =
                new MockHttpServletResponse();

        MockFilterChain chain = new MockFilterChain();

        filter.doFilter(request, response, chain);

        if (allowed) {

            assertNotNull(chain.getRequest());

        } else {

            assertNull(chain.getRequest());
            assertEquals(403, response.getStatus());

            assertTrue(response.getContentAsString()
                    .contains("WORLD_ACCESS_DENIED"));
        }
    }

    @Test
    void virtualWorldPreservesExistingOrders()
            throws Exception {

        authenticate("VIRTUAL");

        check("POST", "/api/orders", true);
    }

    @Test
    void legacyTokenRemainsCompatible()
            throws Exception {

        authenticate(null);

        check("GET", "/api/wallet/balance", true);
    }

    @Test
    void legacyRealTokensCanOnlyRecoverTheirSession()
            throws Exception {

        authenticate("REAL");

        check("GET", "/api/auth/me", false);
        check("POST", "/api/auth/refresh", true);
        check("POST", "/api/auth/logout", true);
    }

    @Test
    void realWorldCanManageSession()
            throws Exception {

        authenticate("REAL");

        check("POST", "/api/auth/login", true);
    }

    @Test
    void realWorldCannotCreateDemoOrders()
            throws Exception {

        authenticate("REAL");

        check("POST", "/api/orders", false);
    }

    @Test
    void realWorldCannotAccessVirtualFeatures()
            throws Exception {

        authenticate("REAL");

        for (String path : List.of(
                "/api/wallet/balance",
                "/api/payments/wallet/checkout",
                "/api/rewards/quiz",
                "/api/orders/history",
                "/api/orders/example/tracking",
                "/api/catalog/restaurants"
        )) {

            check("GET", path, false);
        }
    }

    @Test
    void unknownRealWorldEndpointIsDenied()
            throws Exception {

        authenticate("REAL");

        check("POST", "/api/real/payments", false);
    }

    @Test
    void invalidWorldClaimIsDenied()
            throws Exception {

        authenticate("UNKNOWN");

        check("GET", "/api/auth/me", false);
    }

    @Test
    void anonymousRequestsRemainWithExistingSecurity()
            throws Exception {

        check("GET", "/api/catalog/food", true);
    }

    @Test
    void signedJwtAlwaysContainsVirtualWorld() {

        var key = new SecretKeySpec(
                new byte[32],
                "HmacSHA256"
        );

        var encoder = NimbusJwtEncoder
                .withSecretKey(key)
                .algorithm(MacAlgorithm.HS256)
                .build();

        var decoder = NimbusJwtDecoder
                .withSecretKey(key)
                .macAlgorithm(MacAlgorithm.HS256)
                .build();

        JwtService service = new JwtService(encoder);

        User user = new User();

        user.setId(UUID.randomUUID());
        user.setRole(Role.CUSTOMER);
        user.setName("World Test");
        user.setEmail("world-test@example.com");

        user.setAccountWorld(AccountWorld.REAL);

        assertEquals(
                "VIRTUAL",
                decoder.decode(
                        service.generateToken(user)
                ).getClaimAsString("world")
        );

        user.setAccountWorld(AccountWorld.VIRTUAL);

        assertEquals(
                "VIRTUAL",
                decoder.decode(
                        service.generateToken(user)
                ).getClaimAsString("world")
        );
    }

    @Test
    void virtualWorldCannotAccessEmailVerification()
            throws Exception {

        authenticate("VIRTUAL");

        check("GET", "/api/auth/email/status", false);
        check("POST", "/api/auth/email/request", false);
        check("POST", "/api/auth/email/verify", false);
    }

    @Test
    void retiredRegistrationVerificationEndpointsAreDenied()
            throws Exception {

        authenticate("REAL");

        check("GET", "/api/auth/email/status", false);
        check("POST", "/api/auth/email/request", false);
        check("POST", "/api/auth/email/verify", false);

        authenticate("VIRTUAL");

        check("GET", "/api/auth/email/status", false);
        check("POST", "/api/auth/email/request", false);
        check("POST", "/api/auth/email/verify", false);
    }
}
