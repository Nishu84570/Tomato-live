package Tomato_live.tracking;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.listener.ChannelTopic;
import org.springframework.data.redis.listener.RedisMessageListenerContainer;

@Configuration
public class RedisTrackingConfig {

    public static final String RIDER_LOCATION_CHANNEL =
            "tomato:riders:location_events";

    @Bean
    public RedisMessageListenerContainer
    trackingMessageListenerContainer(
            RedisConnectionFactory connectionFactory,
            TrackingBroadcastService broadcastService
    ) {

        RedisMessageListenerContainer container =
                new RedisMessageListenerContainer();

        container.setConnectionFactory(
                connectionFactory
        );

        container.addMessageListener(

                (message, pattern) -> {

                    broadcastService.onLocationEvent(
                            message.getBody()
                    );
                },

                new ChannelTopic(
                        RIDER_LOCATION_CHANNEL
                )
        );

        return container;
    }
}