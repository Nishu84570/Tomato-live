package Tomato_live.security;

import jakarta.servlet.DispatcherType;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.beans.factory.annotation.Value;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;

import org.springframework.security.config.annotation.method
        .configuration.EnableMethodSecurity;

import org.springframework.security.config.annotation.web
        .builders.HttpSecurity;

import org.springframework.security.config.annotation.web
        .configuration.EnableWebSecurity;

import org.springframework.security.config.http
        .SessionCreationPolicy;

import org.springframework.security.oauth2.server.resource
        .authentication.JwtAuthenticationConverter;

import org.springframework.security.oauth2.server.resource
        .authentication.JwtGrantedAuthoritiesConverter;

import org.springframework.security.web.SecurityFilterChain;

import org.springframework.security.web.AuthenticationEntryPoint;

import org.springframework.security.web.access.AccessDeniedHandler;

import org.springframework.web.cors.CorsConfiguration;

import org.springframework.web.cors.CorsConfigurationSource;

import org.springframework.web.cors
        .UrlBasedCorsConfigurationSource;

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

    @Bean
    public SecurityFilterChain securityFilterChain(

            HttpSecurity http

    ) throws Exception {

        http

                // REST APIs use JWT instead of sessions.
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

                // Consistent authentication errors.
                .exceptionHandling(exception -> exception

                        .authenticationEntryPoint(
                                authenticationEntryPoint()
                        )

                        .accessDeniedHandler(
                                accessDeniedHandler()
                        )
                )

                .authorizeHttpRequests(auth -> {

                    // Allow internal asynchronous SSE dispatch.
                    auth.dispatcherTypeMatchers(

                            DispatcherType.ASYNC,

                            DispatcherType.ERROR

                    ).permitAll();


                    // CORS preflight requests.
                    auth.requestMatchers(

                            HttpMethod.OPTIONS,

                            "/**"

                    ).permitAll();


                    // Swagger and OpenAPI documentation.
                    auth.requestMatchers(

                            HttpMethod.GET,

                            "/docs",

                            "/docs/**",

                            "/swagger-ui.html",

                            "/swagger-ui/**",

                            "/v3/api-docs",

                            "/v3/api-docs/**"

                    ).permitAll();


                    // Health monitoring endpoints.
                    auth.requestMatchers(

                            HttpMethod.GET,

                            "/health",

                            "/api/health",

                            "/actuator/health",

                            "/actuator/health/**"

                    ).permitAll();


                    // Public authentication endpoints.
                    auth.requestMatchers(

                            HttpMethod.POST,

                            "/api/auth/register",

                            "/api/auth/login"

                    ).permitAll();


                    auth.requestMatchers(

                            HttpMethod.GET,

                            "/api/auth/me"

                    ).authenticated();


                    // Evaluation actors endpoint.
                    if (evaluationEnabled) {

                        auth.requestMatchers(

                                HttpMethod.POST,

                                "/api/eval/actors"

                        ).permitAll();

                    } else {

                        auth.requestMatchers(

                                "/api/eval/**"

                        ).denyAll();
                    }


                    // Provider authentication happens using
                    // the webhook HMAC signature.
                    auth.requestMatchers(

                            HttpMethod.POST,

                            "/api/payments/webhook"

                    ).permitAll();


                    // Public food catalogue.
                    auth.requestMatchers(

                            HttpMethod.GET,

                            "/api/catalog/food",

                            "/api/catalog/categories",

                            "/api/catalog/restaurants",

                            "/api/catalog/restaurants/*/menu"

                    ).permitAll();


                    // Customer checkout quote.
                    auth.requestMatchers(

                            HttpMethod.POST,

                            "/api/catalog/quote"

                    ).hasRole("CUSTOMER");


                    // Customer order creation.
                    auth.requestMatchers(

                            HttpMethod.POST,

                            "/api/orders"

                    ).hasRole("CUSTOMER");


                    // Customer order history.
                    auth.requestMatchers(

                            HttpMethod.GET,

                            "/api/orders/history"

                    ).hasRole("CUSTOMER");


                    // Soft deletion of order history.
                    auth.requestMatchers(

                            HttpMethod.DELETE,

                            "/api/orders/*/history"

                    ).hasRole("CUSTOMER");


                    // Order status transitions.
                    // Resource-level authorization is
                    // additionally checked by OrderService.
                    auth.requestMatchers(

                            HttpMethod.POST,

                            "/api/orders/*/status"

                    ).hasAnyRole(

                            "CUSTOMER",

                            "RESTAURANT",

                            "RIDER",

                            "ADMIN"
                    );


                    // Read order information and live tracking.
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


                    // Rider GPS location ingestion.
                    auth.requestMatchers(

                            HttpMethod.POST,

                            "/api/riders/*/location"

                    ).hasRole("RIDER");


                    // Rider offers and offer details.
                    auth.requestMatchers(

                            HttpMethod.GET,

                            "/api/riders/*/offers",

                            "/api/riders/*/offers/*"

                    ).hasRole("RIDER");


                    // Rider accepts or rejects an offer.
                    auth.requestMatchers(

                            HttpMethod.POST,

                            "/api/riders/*/offers/*/accept",

                            "/api/riders/*/offers/*/reject"

                    ).hasRole("RIDER");


                    // Upcoming customer wallet APIs.
                    auth.requestMatchers(

                            "/api/wallet/**"

                    ).hasRole("CUSTOMER");


                    // Upcoming virtual payment API.
                    auth.requestMatchers(

                            HttpMethod.POST,

                            "/api/payments/wallet",

                            "/api/payments/wallet/**"

                    ).hasRole("CUSTOMER");


                    // Upcoming rewards and quiz APIs.
                    auth.requestMatchers(

                            "/api/rewards/**"

                    ).hasRole("CUSTOMER");


                    // AI customer assistance.
                    auth.requestMatchers(

                            HttpMethod.POST,

                            "/api/support/ask"

                    ).hasRole("CUSTOMER");


                    // Restaurant management APIs.
                    auth.requestMatchers(

                            "/api/restaurants/**"

                    ).hasAnyRole(

                            "RESTAURANT",

                            "ADMIN"
                    );


                    // Rider dashboard APIs.
                    auth.requestMatchers(

                            "/api/rider-dashboard/**"

                    ).hasRole("RIDER");


                    // Admin and operations dashboard.
                    auth.requestMatchers(

                            "/api/admin/**",

                            "/api/ops/**"

                    ).hasRole("ADMIN");


                    // Everything else is explicitly denied.
                    auth.anyRequest().denyAll();
                })

                // Validate JWT for protected endpoints.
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

        return http.build();
    }


    // Convert JWT role into Spring Security authority.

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


    // Handle missing or invalid JWT.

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


    // Handle insufficient role permissions.

    @Bean
    public AccessDeniedHandler accessDeniedHandler() {

        return (request, response, exception) ->

                writeError(

                        response,

                        HttpServletResponse.SC_FORBIDDEN,

                        "FORBIDDEN",

                        "You do not have permission to access this resource"
                );
    }


    // Standard JSON error response.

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


    // Configure frontend and backend communication.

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

                        "WWW-Authenticate"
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