package Tomato_live.realtime;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.beans.factory.annotation.Value;

import org.springframework.data.redis.core.StringRedisTemplate;

import org.springframework.stereotype.Service;

import org.springframework.transaction.support
        .TransactionSynchronization;

import org.springframework.transaction.support
        .TransactionSynchronizationManager;

import tools.jackson.databind.json.JsonMapper;

import java.nio.charset.StandardCharsets;
import java.util.Objects;


@Service
public class RedisEventPublisher
        implements RealtimeEventPublisher {

    private static final Logger log =

            LoggerFactory.getLogger(
                    RedisEventPublisher.class
            );


    private static final int MAX_EVENT_BYTES =
            64 * 1024;


    private final StringRedisTemplate redisTemplate;

    private final JsonMapper jsonMapper;

    private final String channel;

    private final boolean enabled;


    public RedisEventPublisher(

            StringRedisTemplate redisTemplate,

            JsonMapper jsonMapper,

            @Value("${tomato.realtime.channel:tomato:events:v1}")
            String channel,

            @Value("${tomato.realtime.enabled:true}")
            boolean enabled

    ) {

        this.redisTemplate = redisTemplate;

        this.jsonMapper = jsonMapper;

        this.channel = channel;

        this.enabled = enabled;
    }


    // =====================================================
    // PUBLISH EVENT
    // =====================================================

    @Override
    public void publish(RealtimeEvent event) {

        Objects.requireNonNull(
                event,
                "Realtime event is required"
        );


        if (!enabled) {

            return;
        }


        try {

            String message =

                    jsonMapper.writeValueAsString(event);


            int messageSize = message.getBytes(

                    StandardCharsets.UTF_8

            ).length;


            if (messageSize > MAX_EVENT_BYTES) {

                log.warn(

                        "Realtime event exceeds size limit: {}",

                        event.eventId()
                );

                return;
            }


            Long subscribers =

                    redisTemplate.convertAndSend(

                            channel,

                            message
                    );


            log.debug(

                    "Realtime event published: id={}, type={}, subscribers={}",

                    event.eventId(),

                    event.type(),

                    subscribers
            );


        } catch (Exception exception) {

            // Realtime event failure must not invalidate
            // an already committed business transaction.

            log.warn(

                    "Realtime event publishing failed: id={}, type={}, error={}",

                    event.eventId(),

                    event.type(),

                    exception.getClass().getSimpleName()
            );
        }
    }


    // =====================================================
    // PUBLISH AFTER TRANSACTION COMMIT
    // =====================================================

    @Override
    public void publishAfterCommit(
            RealtimeEvent event
    ) {

        Objects.requireNonNull(
                event,
                "Realtime event is required"
        );


        if (!enabled) {

            return;
        }


        boolean transactionActive =

                TransactionSynchronizationManager

                        .isActualTransactionActive();


        boolean synchronizationActive =

                TransactionSynchronizationManager

                        .isSynchronizationActive();


        if (!transactionActive) {

            publish(event);

            return;
        }


        if (!synchronizationActive) {

            log.warn(

                    "Event skipped because transaction synchronization is unavailable: {}",

                    event.eventId()
            );

            return;
        }


        TransactionSynchronizationManager

                .registerSynchronization(

                        new TransactionSynchronization() {

                            @Override
                            public void afterCommit() {

                                publish(event);
                            }
                        }
                );
    }
}