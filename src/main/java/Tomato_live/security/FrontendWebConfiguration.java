package Tomato_live.security;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.web.servlet.config.annotation.ViewControllerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.util.stream.Stream;

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(
        name = "tomato.frontend.enabled",
        havingValue = "true"
)
public class FrontendWebConfiguration implements WebMvcConfigurer {

    private static final String[] FRONTEND_ROUTES = {
            "/",
            "/login",
            "/register",
            "/checkout",
            "/orders",
            "/tracking",
            "/orders/{id}/track",
            "/wallet",
            "/arena",
            "/support",
            "/workspace",
            "/admin",
            "/restaurant",
            "/rider"
    };

    private static final String[] STATIC_RESOURCES = {
            "/index.html",
            "/favicon.svg",
            "/favicon.ico",
            "/assets/**",
            "/food/**"
    };

    private static final String[] FRONTEND_PATHS =
            Stream.concat(
                    Stream.of(FRONTEND_ROUTES),
                    Stream.of(STATIC_RESOURCES)
            ).toArray(String[]::new);

    @Override
    public void addViewControllers(
            ViewControllerRegistry registry
    ) {
        for (String route : FRONTEND_ROUTES) {
            registry.addViewController(route)
                    .setViewName("forward:/index.html");
        }
    }

    @Bean
    @Order(1)
    public SecurityFilterChain frontendSecurityFilterChain(
            HttpSecurity http
    ) throws Exception {

        http
                .securityMatcher(FRONTEND_PATHS)

                .sessionManagement(session ->
                        session.sessionCreationPolicy(
                                SessionCreationPolicy.STATELESS
                        )
                )

                .formLogin(form -> form.disable())
                .httpBasic(basic -> basic.disable())
                .logout(logout -> logout.disable())
                .requestCache(cache -> cache.disable())

                .authorizeHttpRequests(auth -> auth

                        .requestMatchers(
                                HttpMethod.GET,
                                FRONTEND_PATHS
                        ).permitAll()

                        .requestMatchers(
                                HttpMethod.HEAD,
                                FRONTEND_PATHS
                        ).permitAll()

                        .anyRequest().denyAll()
                );

        return http.build();
    }
}