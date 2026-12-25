package Tomato_live.ai;

import org.springframework.boot.context.properties
        .ConfigurationProperties;


@ConfigurationProperties(prefix = "tomato.ai")
public record AiProperties(

        boolean enabled,

        String apiKey,

        String model,

        int timeoutSeconds,

        int maxConcurrentRequests

) {

    public boolean isAvailable() {

        return enabled

                && apiKey != null

                && !apiKey.isBlank();
    }


    @Override
    public String toString() {

        return "AiProperties[enabled="

                + enabled

                + ", model="

                + model

                + ", apiKey=REDACTED]";
    }
}