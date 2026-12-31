package Tomato_live.security;

import jakarta.servlet.DispatcherType;
import jakarta.servlet.http.HttpServletResponse;

import Tomato_live.ratelimit.RateLimitFilter;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.server.resource.web.authentication.BearerTokenAuthenticationFilter;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.authentication.JwtGrantedAuthoritiesConverter;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;

@Configuration
@EnableWebSecurity
@EnableMethodSecurity
public class SecurityConfig {

    @Value("${tomato.evaluation.enabled:false}")
    private boolean evaluationEnabled;

    @Value("${tomato.cors.allowed-origins:http://localhost:5173,http://localhost:3000}")
    private String allowedOrigins;

    // =====================================================
    // SECURITY FILTER CHAIN
    // =====================================================

    @Bean
    public SecurityFilterChain securityFilterChain(
            HttpSecurity http,
            RateLimitFilter rateLimitFilter
    ) throws Exception {

        http
                .csrf(csrf -> csrf.disable())

                .cors(cors ->
                        cors.configurationSource(
                                corsConfigurationSource()
                        )
                )

                .sessionManagement(session ->
                        session.sessionCreationPolicy(
                                SessionCreationPolicy.STATELESS
                        )
                )

                .formLogin(form -> form.disable())

                .httpBasic(basic -> basic.disable())

                .logout(logout -> logout.disable())

                .requestCache(cache -> cache.disable())

                .exceptionHandling(exception -> exception
                        .authenticationEntryPoint(
                                authenticationEntryPoint()
                        )
                        .accessDeniedHandler(
                                accessDeniedHandler()
                        )
                )

                .authorizeHttpRequests(auth -> {

                    // Real World delivery partner APIs
                    auth.requestMatchers(
                            HttpMethod.GET,
                            "/api/real/rider/applications"
                    ).hasRole("CUSTOMER");

                    auth.requestMatchers(
                            HttpMethod.POST,
                            "/api/real/rider/applications",
                            "/api/real/rider/availability"
                    ).hasRole("CUSTOMER");


                    auth.requestMatchers(
                        HttpMethod.GET,
                        "/api/real/partner/restaurants/*/orders"
                    ).hasRole("CUSTOMER");

                    auth.requestMatchers(
                        HttpMethod.POST,
                        "/api/real/partner/restaurants/*/orders/*/action"
                    ).hasRole("CUSTOMER");


                    // Real World restaurant partner endpoints.
                    auth.requestMatchers(
                        HttpMethod.GET,
                        "/api/real/partner/applications",
                        "/api/real/partner/restaurants",
                        "/api/real/partner/restaurants/*/menu"
                    ).hasRole("CUSTOMER");

                    auth.requestMatchers(
                        HttpMethod.POST,
                        "/api/real/partner/applications",
                        "/api/real/partner/restaurants/*/menu",
                        "/api/real/partner/restaurants/*/publish"
                    ).hasRole("CUSTOMER");

                    auth.requestMatchers(
                        HttpMethod.GET,
                        "/api/admin/real-partners/applications"
                    ).hasRole("ADMIN");

                    auth.requestMatchers(
                        HttpMethod.POST,
                        "/api/admin/real-partners/applications/*/review"
                    ).hasRole("ADMIN");


                    // ASYNC AND ERROR DISPATCH

                    auth.dispatcherTypeMatchers(
                            DispatcherType.ASYNC,
                            DispatcherType.ERROR
                    ).permitAll();

                    // CORS PREFLIGHT

                    auth.requestMatchers(
                            HttpMethod.OPTIONS,
                            "/**"
                    ).permitAll();

                    // SWAGGER AND OPENAPI

                    auth.requestMatchers(
                            HttpMethod.GET,
                            "/docs",
                            "/docs/**",
                            "/swagger-ui.html",
                            "/swagger-ui/**",
                            "/v3/api-docs",
                            "/v3/api-docs/**"
                    ).permitAll();

                    // HEALTH MONITORING

                    auth.requestMatchers(
                            HttpMethod.GET,
                            "/health",
                            "/api/health",
                            "/actuator/health",
                            "/actuator/health/**"
                    ).permitAll();

                    // PASSWORD RECOVERY

                    auth.requestMatchers(
                            HttpMethod.GET,
                            "/api/auth/password-reset/status"
                    ).permitAll();

                    auth.requestMatchers(
                            HttpMethod.POST,
                            "/api/auth/password-reset/request",
                            "/api/auth/password-reset/verify",
                            "/api/auth/password-reset/confirm"
                    ).permitAll();

                    // AUTHENTICATION

                    auth.requestMatchers(
                            HttpMethod.POST,
                            "/api/auth/register",
                            "/api/auth/login"
                    ).permitAll();

                    auth.requestMatchers(
                            HttpMethod.GET,
                            "/api/auth/me"
                    ).authenticated();

                    auth.requestMatchers(
                            "/api/auth/email/**"
                    ).hasRole("CUSTOMER");

                    // EVALUATION ACTORS

                    if (evaluationEnabled) {

                        auth.requestMatchers(
                                HttpMethod.POST,
                                "/api/eval/actors"
                        ).permitAll();
                    }

                    auth.requestMatchers(
                            "/api/eval/**"
                    ).denyAll();

                    // PAYMENT WEBHOOK

                    auth.requestMatchers(
                            HttpMethod.POST,
                            "/api/payments/webhook"
                    ).permitAll();

                    // PUBLIC FOOD CATALOGUE

                    auth.requestMatchers(
                            HttpMethod.GET,
                            "/api/catalog/food",
                            "/api/catalog/categories",
                            "/api/catalog/restaurants",
                            "/api/catalog/restaurants/*/menu"
                    ).permitAll();

                    // CUSTOMER CATALOGUE QUOTE

                    auth.requestMatchers(
                            HttpMethod.POST,
                            "/api/catalog/quote"
                    ).hasRole("CUSTOMER");

                    // ORDER CREATION

                    auth.requestMatchers(
                            HttpMethod.POST,
                            "/api/orders"
                    ).hasRole("CUSTOMER");

                    // ORDER HISTORY

                    auth.requestMatchers(
                            HttpMethod.GET,
                            "/api/orders/history"
                    ).hasRole("CUSTOMER");

                    auth.requestMatchers(
                            HttpMethod.DELETE,
                            "/api/orders/*/history"
                    ).hasRole("CUSTOMER");

                    // CUSTOMER DELIVERY CONFIRMATION

                    auth.requestMatchers(
                            HttpMethod.GET,
                            "/api/orders/*/delivery-confirmation"
                    ).hasRole("CUSTOMER");

                    // CUSTOMER OTP VERIFICATION

                    auth.requestMatchers(
                            HttpMethod.POST,
                            "/api/orders/*/delivery-confirmation/verify"
                    ).hasRole("CUSTOMER");

                    // ORDER STATUS TRANSITIONS

                    auth.requestMatchers(
                            HttpMethod.POST,
                            "/api/orders/*/status"
                    ).hasAnyRole(
                            "CUSTOMER",
                            "RESTAURANT",
                            "RIDER",
                            "ADMIN"
                    );

                    // ORDER DETAILS AND LIVE TRACKING

                    auth.requestMatchers(
                            HttpMethod.GET,
                            "/api/orders/*",
                            "/api/orders/*/track",
                            "/api/orders/*/tracking"
                    ).hasAnyRole(
                            "CUSTOMER",
                            "RESTAURANT",
                            "RIDER",
                            "ADMIN"
                    );

                    // RIDER GPS LOCATION

                    auth.requestMatchers(
                            HttpMethod.POST,
                            "/api/riders/*/location"
                    ).hasRole("RIDER");

                    // RIDER OFFERS

                    auth.requestMatchers(
                            HttpMethod.GET,
                            "/api/riders/*/offers",
                            "/api/riders/*/offers/*"
                    ).hasRole("RIDER");

                    auth.requestMatchers(
                            HttpMethod.POST,
                            "/api/riders/*/offers/*/accept",
                            "/api/riders/*/offers/*/reject"
                    ).hasRole("RIDER");

                    // CUSTOMER WALLET

                    auth.requestMatchers(
                            "/api/wallet/**"
                    ).hasRole("CUSTOMER");

                    // WALLET PAYMENTS

                    auth.requestMatchers(
                            "/api/payments/wallet",
                            "/api/payments/wallet/**"
                    ).hasRole("CUSTOMER");

                    // AI QUIZ AND REWARDS

                    auth.requestMatchers(
                            "/api/rewards/**"
                    ).hasRole("CUSTOMER");

                    // CUSTOMER NOTIFICATIONS

                    auth.requestMatchers(
                            "/api/notifications",
                            "/api/notifications/**"
                    ).hasRole("CUSTOMER");

                    // AI CUSTOMER SUPPORT

                    auth.requestMatchers(
                            HttpMethod.POST,
                            "/api/support/ask"
                    ).hasRole("CUSTOMER");

                    // RESTAURANT DASHBOARD

                    auth.requestMatchers(
                            "/api/restaurants/**"
                    ).hasAnyRole(
                            "RESTAURANT",
                            "ADMIN"
                    );

                    // RIDER DASHBOARD

                    auth.requestMatchers(
                            "/api/rider-dashboard/**"
                    ).hasRole("RIDER");

                    // ADMIN OPERATIONS

                    auth.requestMatchers(
                            "/api/admin/**",
                            "/api/ops/**"
                    ).hasRole("ADMIN");

                    // DENY ALL UNKNOWN ENDPOINTS

                    auth.requestMatchers(
                            HttpMethod.GET,
                            "/api/real/catalog/restaurants",
                            "/api/real/catalog/restaurants/*/menu",
                            "/api/real/orders"
                    ).hasRole("CUSTOMER");

                    auth.requestMatchers(
                            HttpMethod.POST,
                            "/api/real/orders"
                    ).hasRole("CUSTOMER");

                    auth.requestMatchers(
                            HttpMethod.POST,
                            "/api/real/payments/razorpay/orders/*/checkout",
                            "/api/real/payments/razorpay/orders/*/verify"
                    ).hasRole("CUSTOMER");

                    auth.anyRequest().denyAll();

                })

                // JWT RESOURCE SERVER

                .oauth2ResourceServer(oauth -> oauth

                        .jwt(jwt -> jwt
                                .jwtAuthenticationConverter(
                                        jwtAuthenticationConverter()
                                )
                        )

                        .authenticationEntryPoint(
                                authenticationEntryPoint()
                        )

                        .accessDeniedHandler(
                                accessDeniedHandler()
                        )
                );

        // DISTRIBUTED RATE LIMITING

        http.addFilterAfter(
                rateLimitFilter,
                BearerTokenAuthenticationFilter.class
        );

        http.addFilterBefore(
                new AccountWorldFilter(),
                org.springframework.security.web.access.intercept
                        .AuthorizationFilter.class
        );

        return http.build();
    }

    // =====================================================
    // JWT ROLE CONVERTER
    // =====================================================

    @Bean
    public JwtAuthenticationConverter
    jwtAuthenticationConverter() {

        JwtGrantedAuthoritiesConverter authoritiesConverter =
                new JwtGrantedAuthoritiesConverter();

        authoritiesConverter.setAuthoritiesClaimName(
                "role"
        );

        authoritiesConverter.setAuthorityPrefix(
                "ROLE_"
        );

        JwtAuthenticationConverter converter =
                new JwtAuthenticationConverter();

        converter.setJwtGrantedAuthoritiesConverter(
                authoritiesConverter
        );

        return converter;
    }

    // =====================================================
    // UNAUTHORIZED RESPONSE
    // =====================================================

    @Bean
    public AuthenticationEntryPoint
    authenticationEntryPoint() {

        return (request, response, exception) -> {

            response.setHeader(
                    "WWW-Authenticate",
                    "Bearer"
            );

            writeError(
                    response,
                    HttpServletResponse.SC_UNAUTHORIZED,
                    "UNAUTHORIZED",
                    "Authentication required or invalid token"
            );
        };
    }

    // =====================================================
    // ACCESS DENIED RESPONSE
    // =====================================================

    @Bean
    public AccessDeniedHandler
    accessDeniedHandler() {

        return (request, response, exception) ->

                writeError(
                        response,
                        HttpServletResponse.SC_FORBIDDEN,
                        "FORBIDDEN",
                        "You do not have permission to access this resource"
                );
    }

    // =====================================================
    // STANDARD JSON ERROR RESPONSE
    // =====================================================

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

        response.setContentType(
                MediaType.APPLICATION_JSON_VALUE
        );

        response.setCharacterEncoding(
                StandardCharsets.UTF_8.name()
        );

        String body = """
                {
                    "error": {
                        "code": "%s",
                        "message": "%s"
                    }
                }
                """.formatted(code, message);

        response.getWriter().write(body);
    }

    // =====================================================
    // CORS CONFIGURATION
    // =====================================================

    @Bean
    public CorsConfigurationSource
    corsConfigurationSource() {

        CorsConfiguration config =
                new CorsConfiguration();

        List<String> origins =
                Arrays.stream(
                                allowedOrigins.split(",")
                        )
                        .map(String::trim)
                        .filter(origin -> !origin.isBlank())
                        .toList();

        config.setAllowedOrigins(origins);

        config.setAllowedMethods(
                List.of(
                        "GET",
                        "POST",
                        "PUT",
                        "PATCH",
                        "DELETE",
                        "OPTIONS"
                )
        );

        config.setAllowedHeaders(
                List.of(
                        "Authorization",
                        "Content-Type",
                        "Accept",
                        "Idempotency-Key",
                        "X-Signature",
                        "Last-Event-ID"
                )
        );

        config.setExposedHeaders(
                List.of(
                        "Location",
                        "WWW-Authenticate",
                        "Retry-After",
                        "X-RateLimit-Limit",
                        "X-RateLimit-Remaining",
                        "X-RateLimit-Reset-After"
                )
        );

        config.setAllowCredentials(false);

        config.setMaxAge(3600L);

        UrlBasedCorsConfigurationSource source =
                new UrlBasedCorsConfigurationSource();

        source.registerCorsConfiguration(
                "/**",
                config
        );

        return source;
    }
}
