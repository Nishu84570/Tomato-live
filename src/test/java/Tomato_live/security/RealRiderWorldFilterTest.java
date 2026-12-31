package Tomato_live.security;

import org.junit.jupiter.api.Test;

import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class RealRiderWorldFilterTest {

    private boolean permitted(
            String world, String method, String path) throws Exception {

        Jwt jwt = Jwt.withTokenValue("test")
                .header("alg", "HS256")
                .subject(UUID.randomUUID().toString())
                .claim("world", world)
                .claim("role", "CUSTOMER")
                .claim("av", 0L)
                .build();

        var authentication = new JwtAuthenticationToken(
                jwt,
                List.of(new SimpleGrantedAuthority("ROLE_CUSTOMER")));

        SecurityContextHolder.getContext()
                .setAuthentication(authentication);

        try {
            var request = new MockHttpServletRequest(method, path);
            var response = new MockHttpServletResponse();
            var chain = new MockFilterChain();

            new AccountWorldFilter().doFilter(
                    request, response, chain);

            if (chain.getRequest() != null) return true;

            assertEquals(403, response.getStatus());
            return false;

        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    @Test
    void retiredRiderEndpointsAreDenied() throws Exception {

        assertFalse(permitted("REAL", "GET",
                "/api/real/rider/applications"));

        assertFalse(permitted("REAL", "POST",
                "/api/real/rider/applications"));

        assertFalse(permitted("REAL", "POST",
                "/api/real/rider/availability"));

        assertFalse(permitted("VIRTUAL", "GET",
                "/api/real/rider/applications"));
    }

    @Test
    void virtualAndUnknownRiderEndpointsRemainDenied() throws Exception {

        assertFalse(permitted("VIRTUAL", "POST",
                "/api/real/rider/applications"));

        assertFalse(permitted("REAL", "DELETE",
                "/api/real/rider/applications"));

        assertFalse(permitted("REAL", "POST",
                "/api/real/rider/unknown"));

        assertFalse(permitted("REAL", "GET",
                "/api/admin/real-riders/applications"));
    }
}