package Tomato_live.ratelimit;

import Tomato_live.common.ErrorResponse;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

import org.springframework.security.oauth2.server.resource
        .authentication.JwtAuthenticationToken;

import org.springframework.web.filter.OncePerRequestFilter;

import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;

public class RateLimitFilter extends OncePerRequestFilter {

    private static final Logger log =
            LoggerFactory.getLogger(RateLimitFilter.class);

    private final RedisRateLimiter rateLimiter;

    private final RateLimitPolicy policyResolver;

    private final RateLimitProperties properties;

    private final JsonMapper jsonMapper;

    public RateLimitFilter(
            RedisRateLimiter rateLimiter,
            RateLimitPolicy policyResolver,
            RateLimitProperties properties,
            JsonMapper jsonMapper
    ) {
        this.rateLimiter = rateLimiter;
        this.policyResolver = policyResolver;
        this.properties = properties;
        this.jsonMapper = jsonMapper;
    }

    // Ignore disabled and excluded endpoints.

    @Override
    protected boolean shouldNotFilter(
            HttpServletRequest request
    ) {
        return !properties.isEnabled()

                || policyResolver.resolve(request).isExcluded();
    }

    // Apply distributed rate limiting.

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain
    ) throws ServletException, IOException {

        RateLimitPolicy.Policy policy =
                policyResolver.resolve(request);

        String identity =
                resolveIdentity(
                        request,
                        policy
                );

        RedisRateLimiter.RateLimitResult result;

        try {

            result = rateLimiter.check(

                    policy.bucket(),

                    identity,

                    policy.limit(),

                    properties.getWindowSeconds()
            );

        } catch (RuntimeException exception) {

            log.warn(
                    "Rate limiter unavailable for bucket {}: {}",

                    policy.bucket(),

                    exception.getClass().getSimpleName()
            );

            // Sensitive endpoints fail closed.

            if (policy.failClosed()
                    || !properties.isFailOpen()) {

                response.setHeader(
                        "Retry-After",
                        "5"
                );

                writeError(
                        response,
                        503,
                        "RATE_LIMIT_UNAVAILABLE",
                        "Service temporarily unavailable"
                );

                return;
            }

            // Permit ordinary endpoints if fail-open is enabled.

            filterChain.doFilter(
                    request,
                    response
            );

            return;
        }

        response.setHeader(
                "X-RateLimit-Limit",
                String.valueOf(result.limit())
        );

        response.setHeader(
                "X-RateLimit-Remaining",
                String.valueOf(result.remaining())
        );

        response.setHeader(
                "X-RateLimit-Reset-After",
                String.valueOf(result.retryAfterSeconds())
        );

        if (!result.allowed()) {

            response.setHeader(
                    "Retry-After",
                    String.valueOf(result.retryAfterSeconds())
            );

            writeError(
                    response,
                    429,
                    "RATE_LIMIT_EXCEEDED",
                    "Too many requests. Please try again later."
            );

            return;
        }

        filterChain.doFilter(
                request,
                response
        );
    }

    // Use authenticated actor identity where possible.

    private String resolveIdentity(
            HttpServletRequest request,
            RateLimitPolicy.Policy policy
    ) {

        if (policy.ipBased()) {

            return "IP:" + request.getRemoteAddr();
        }

        Authentication authentication =
                SecurityContextHolder.getContext()
                        .getAuthentication();

        if (authentication instanceof JwtAuthenticationToken jwt

                && jwt.isAuthenticated()

                && jwt.getToken().getSubject() != null) {

            return "USER:" + jwt.getToken().getSubject();
        }

        return "IP:" + request.getRemoteAddr();
    }

    // Consistent error format

    private void writeError(
            HttpServletResponse response,
            int status,
            String code,
            String message
    ) throws IOException {

        if (response.isCommitted()) {
            return;
        }

        response.setStatus(status);

        response.setContentType("application/json");

        response.setCharacterEncoding("UTF-8");

        jsonMapper.writeValue(
                response.getOutputStream(),
                ErrorResponse.of(code, message)
        );
    }
}