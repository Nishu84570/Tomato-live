package Tomato_live.ai;

import org.springframework.boot.context.properties
        .EnableConfigurationProperties;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.net.http.HttpClient;

import java.time.Duration;


@Configuration
@EnableConfigurationProperties(AiProperties.class)
public class AiConfiguration {

    @Bean("tomatoAiHttpClient")
    public HttpClient tomatoAiHttpClient() {

        return HttpClient.newBuilder()

                .connectTimeout(

                        Duration.ofSeconds(4)
                )

                .followRedirects(

                        HttpClient.Redirect.NEVER
                )

                .version(

                        HttpClient.Version.HTTP_2
                )

                .build();
    }
}