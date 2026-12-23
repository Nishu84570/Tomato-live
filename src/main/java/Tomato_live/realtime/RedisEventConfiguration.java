package Tomato_live.realtime;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;

import org.springframework.boot.autoconfigure.condition
        .ConditionalOnProperty;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import org.springframework.data.redis.connection
        .RedisConnectionFactory;

import org.springframework.data.redis.listener.ChannelTopic;

import org.springframework.data.redis.listener
        .RedisMessageListenerContainer;

import org.springframework.scheduling.concurrent
        .ThreadPoolTaskExecutor;

import java.util.concurrent.ThreadPoolExecutor;


@Configuration
@ConditionalOnProperty(

        prefix = "tomato.realtime",

        name = "enabled",

        havingValue = "true",

        matchIfMissing = true
)
public class RedisEventConfiguration {

    private static final Logger log =

            LoggerFactory.getLogger(
                    RedisEventConfiguration.class
            );


    // =====================================================
    // EVENT PROCESSING THREAD POOL
    // =====================================================

    @Bean("realtimeEventExecutor")
    public ThreadPoolTaskExecutor realtimeEventExecutor() {

        ThreadPoolTaskExecutor executor =

                new ThreadPoolTaskExecutor();


        executor.setCorePoolSize(4);

        executor.setMaxPoolSize(8);

        executor.setQueueCapacity(1000);

        executor.setThreadNamePrefix(
                "tomato-realtime-"
        );


        executor.setRejectedExecutionHandler(

                new ThreadPoolExecutor.AbortPolicy()
        );


        executor.setWaitForTasksToCompleteOnShutdown(
                true
        );

        executor.setAwaitTerminationSeconds(10);


        return executor;
    }


    // =====================================================
    // REDIS SUBSCRIPTION EXECUTOR
    // =====================================================

    @Bean("realtimeSubscriptionExecutor")
    public ThreadPoolTaskExecutor subscriptionExecutor() {

        ThreadPoolTaskExecutor executor =

                new ThreadPoolTaskExecutor();


        executor.setCorePoolSize(1);

        executor.setMaxPoolSize(2);

        executor.setQueueCapacity(10);

        executor.setThreadNamePrefix(
                "tomato-redis-subscription-"
        );


        return executor;
    }


    // =====================================================
    // REDIS EVENT CHANNEL
    // =====================================================

    @Bean("tomatoRealtimeTopic")
    public ChannelTopic realtimeTopic(

            @Value("${tomato.realtime.channel:tomato:events:v1}")
            String channel

    ) {

        return new ChannelTopic(channel);
    }


    // =====================================================
    // REDIS MESSAGE LISTENER CONTAINER
    // =====================================================

    @Bean("tomatoRealtimeListenerContainer")
    public RedisMessageListenerContainer
    realtimeListenerContainer(

            RedisConnectionFactory connectionFactory,

            RedisEventSubscriber subscriber,

            @Qualifier("tomatoRealtimeTopic")
            ChannelTopic topic,

            @Qualifier("realtimeEventExecutor")
            ThreadPoolTaskExecutor eventExecutor,

            @Qualifier("realtimeSubscriptionExecutor")
            ThreadPoolTaskExecutor subscriptionExecutor

    ) {

        RedisMessageListenerContainer container =

                new RedisMessageListenerContainer();


        container.setConnectionFactory(
                connectionFactory
        );


        container.setTaskExecutor(
                eventExecutor
        );


        container.setSubscriptionExecutor(
                subscriptionExecutor
        );


        container.setRecoveryInterval(5000);


        container.setErrorHandler(

                throwable -> log.warn(

                        "Redis realtime listener error: {}",

                        throwable.getClass().getSimpleName()
                )
        );


        container.addMessageListener(

                subscriber,

                topic
        );


        return container;
    }
}