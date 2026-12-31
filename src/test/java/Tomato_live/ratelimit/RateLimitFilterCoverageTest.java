package Tomato_live.ratelimit;

import jakarta.servlet.FilterChain;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;

import org.springframework.security.oauth2.server.resource
        .authentication.JwtAuthenticationToken;

import tools.jackson.databind.json.JsonMapper;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class RateLimitFilterCoverageTest {

    @Mock
    private RedisRateLimiter limiter;

    @Mock
    private FilterChain chain;

    private RateLimitProperties properties;

    private RateLimitPolicy policy;

    private RateLimitFilter filter;

    private MockHttpServletResponse response;

    @BeforeEach
    void setUp() {

        SecurityContextHolder.clearContext();

        properties = new RateLimitProperties();

        policy = new RateLimitPolicy(properties);

        filter = new RateLimitFilter(
                limiter,
                policy,
                properties,
                JsonMapper.builder().build()
        );

        response = new MockHttpServletResponse();
    }

    @AfterEach
    void cleanUp() {

        SecurityContextHolder.clearContext();
    }

    @Test
    void shouldBypassRateLimiterWhenDisabled()
            throws Exception {

        properties.setEnabled(false);

        var request = request(
                "POST",
                "/api/orders"
        );

        filter.doFilter(request, response, chain);

        verify(chain).doFilter(request, response);

        verifyNoInteractions(limiter);
    }

    @Test
    void shouldExcludeHealthEndpoint()
            throws Exception {

        var request = request(
                "GET",
                "/actuator/health"
        );

        filter.doFilter(request, response, chain);

        verify(chain).doFilter(request, response);

        verifyNoInteractions(limiter);
    }

    @Test
    void shouldExcludePaymentWebhook()
            throws Exception {

        var request = request(
                "POST",
                "/api/payments/webhook"
        );

        filter.doFilter(request, response, chain);

        verify(chain).doFilter(request, response);

        verifyNoInteractions(limiter);
    }

    @Test
    void shouldExcludeEvaluationEndpoint()
            throws Exception {

        var request = request(
                "POST",
                "/api/eval/actors"
        );

        filter.doFilter(request, response, chain);

        verify(chain).doFilter(request, response);

        verifyNoInteractions(limiter);
    }

    @Test
    void shouldExcludeCorsPreflight()
            throws Exception {

        var request = request(
                "OPTIONS",
                "/api/orders"
        );

        filter.doFilter(request, response, chain);

        verify(chain).doFilter(request, response);

        verifyNoInteractions(limiter);
    }

    @Test
    void shouldAllowRequestWithinRateLimit()
            throws Exception {

        var request = request(
                "POST",
                "/api/orders"
        );

        when(limiter.check(
                "ORDER_CREATE",
                "IP:127.0.0.1",
                30,
                60
        )).thenReturn(
                new RedisRateLimiter.RateLimitResult(
                        true,
                        30,
                        29,
                        60
                )
        );

        filter.doFilter(request, response, chain);

        verify(chain).doFilter(request, response);

        assertEquals(
                "30",
                response.getHeader("X-RateLimit-Limit")
        );

        assertEquals(
                "29",
                response.getHeader("X-RateLimit-Remaining")
        );

        assertEquals(
                "60",
                response.getHeader("X-RateLimit-Reset-After")
        );
    }

    @Test
    void shouldRejectRequestWhenRateLimitExceeded()
            throws Exception {

        var request = request(
                "POST",
                "/api/orders"
        );

        when(limiter.check(
                "ORDER_CREATE",
                "IP:127.0.0.1",
                30,
                60
        )).thenReturn(
                new RedisRateLimiter.RateLimitResult(
                        false,
                        30,
                        0,
                        25
                )
        );

        filter.doFilter(request, response, chain);

        assertEquals(429, response.getStatus());

        assertEquals(
                "25",
                response.getHeader("Retry-After")
        );

        assertTrue(
                response.getContentAsString()
                        .contains("RATE_LIMIT_EXCEEDED")
        );

        verifyNoInteractions(chain);
    }

    @Test
    void shouldFailOpenForOrdinaryEndpoint()
            throws Exception {

        properties.setFailOpen(true);

        var request = request(
                "GET",
                "/api/orders/history"
        );

        when(limiter.check(
                "GENERAL",
                "IP:127.0.0.1",
                300,
                60
        )).thenThrow(
                new IllegalStateException(
                        "Redis unavailable"
                )
        );

        filter.doFilter(request, response, chain);

        verify(chain).doFilter(request, response);
    }

    @Test
    void shouldFailClosedForAiSupport()
            throws Exception {

        var request = request(
                "POST",
                "/api/support/ask"
        );

        when(limiter.check(
                "AI_SUPPORT",
                "IP:127.0.0.1",
                10,
                60
        )).thenThrow(
                new IllegalStateException(
                        "Redis unavailable"
                )
        );

        filter.doFilter(request, response, chain);

        assertEquals(503, response.getStatus());

        assertEquals(
                "5",
                response.getHeader("Retry-After")
        );

        assertTrue(
                response.getContentAsString()
                        .contains("RATE_LIMIT_UNAVAILABLE")
        );

        verifyNoInteractions(chain);
    }

    @Test
    void shouldFailClosedWhenFailOpenIsDisabled()
            throws Exception {

        properties.setFailOpen(false);

        var request = request(
                "GET",
                "/api/orders/history"
        );

        when(limiter.check(
                "GENERAL",
                "IP:127.0.0.1",
                300,
                60
        )).thenThrow(
                new IllegalStateException(
                        "Redis unavailable"
                )
        );

        filter.doFilter(request, response, chain);

        assertEquals(503, response.getStatus());

        verifyNoInteractions(chain);
    }

    @Test
    void shouldUseAuthenticatedCustomerIdentity()
            throws Exception {

        Jwt jwt = Jwt.withTokenValue("test-token")
                .header("alg", "HS256")
                .subject("customer-123")
                .build();

        var authentication =
                new JwtAuthenticationToken(
                        jwt,
                        java.util.List.of()
                );

        SecurityContextHolder.getContext()
                .setAuthentication(authentication);

        var request = request(
                "POST",
                "/api/orders"
        );

        when(limiter.check(
                "ORDER_CREATE",
                "USER:customer-123",
                30,
                60
        )).thenReturn(
                new RedisRateLimiter.RateLimitResult(
                        true,
                        30,
                        29,
                        60
                )
        );

        filter.doFilter(request, response, chain);

        verify(limiter).check(
                "ORDER_CREATE",
                "USER:customer-123",
                30,
                60
        );

        verify(chain).doFilter(request, response);
    }

    @Test
    void shouldUseIpForAuthenticationRequests()
            throws Exception {

        var request = request(
                "POST",
                "/api/auth/login"
        );

        when(limiter.check(
                "AUTH",
                "IP:127.0.0.1",
                10,
                60
        )).thenReturn(
                new RedisRateLimiter.RateLimitResult(
                        true,
                        10,
                        9,
                        60
                )
        );

        filter.doFilter(request, response, chain);

        verify(chain).doFilter(request, response);
    }

    @Test
    void shouldResolveDedicatedRiderLocationPolicy() {

        var request = request(
                "POST",
                "/api/riders/rider-123/location"
        );

        var result = policy.resolve(request);

        assertEquals(
                "RIDER_LOCATION",
                result.bucket()
        );

        assertEquals(60, result.limit());

        assertFalse(result.failClosed());
    }

    @Test
    void shouldResolveDedicatedAiQuizPolicy() {

        var request = request(
                "POST",
                "/api/rewards/quiz/start"
        );

        var result = policy.resolve(request);

        assertEquals(
                "AI_QUIZ",
                result.bucket()
        );

        assertEquals(10, result.limit());

        assertTrue(result.failClosed());
    }

    @Test
    void shouldResolveWalletRewardPolicy() {

        var request = request(
                "GET",
                "/api/wallet"
        );

        var result = policy.resolve(request);

        assertEquals(
                "WALLET_REWARDS",
                result.bucket()
        );

        assertEquals(60, result.limit());
    }

    private MockHttpServletRequest request(
            String method,
            String path
    ) {

        MockHttpServletRequest request =
                new MockHttpServletRequest(
                        method,
                        path
                );

        request.setServletPath(path);

        request.setRemoteAddr("127.0.0.1");

        return request;
    }

    @Test
    void shouldSeparateAiHistoryFromChat() {

        var history = request("POST", "/api/support/ask");
        history.setParameter("mode", "history");

        assertEquals("AI_HISTORY", policy.resolve(history).bucket());
        assertEquals(60, policy.resolve(history).limit());
        assertTrue(policy.resolve(history).failClosed());

        var chat = request("POST", "/api/support/ask");
        chat.setParameter("mode", "chat");

        assertEquals("AI_SUPPORT", policy.resolve(chat).bucket());
        assertEquals(10, policy.resolve(chat).limit());

        var legacy = request("POST", "/api/support/ask");

        assertEquals("AI_SUPPORT", policy.resolve(legacy).bucket());

        var ambiguous = request("POST", "/api/support/ask");
        ambiguous.setParameter("mode", "history", "chat");

        assertEquals("AI_SUPPORT", policy.resolve(ambiguous).bucket());
    }
}