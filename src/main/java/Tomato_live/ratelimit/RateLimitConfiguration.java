package Tomato_live.ratelimit;

import org.springframework.boot.context.properties.EnableConfigurationProperties;

import org.springframework.boot.web.servlet.FilterRegistrationBean;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import tools.jackson.databind.json.JsonMapper;

@Configuration
@EnableConfigurationProperties(RateLimitProperties.class)
public class RateLimitConfiguration {


    @Bean
    public RateLimitFilter rateLimitFilter(

            RedisRateLimiter rateLimiter,

            RateLimitPolicy policy,

            RateLimitProperties properties,

            JsonMapper jsonMapper

    ) {

        return new RateLimitFilter(

                rateLimiter,

                policy,

                properties,

                jsonMapper
        );
    }


    // Prevent automatic servlet filter registration.
    // Spring Security will manage the filter position.

    @Bean
    public FilterRegistrationBean<RateLimitFilter>
    rateLimitFilterRegistration(

            RateLimitFilter filter

    ) {

        FilterRegistrationBean<RateLimitFilter> registration =

                new FilterRegistrationBean<>(filter);


        registration.setEnabled(false);


        return registration;
    }
}