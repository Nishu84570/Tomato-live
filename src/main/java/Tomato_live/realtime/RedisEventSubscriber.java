package Tomato_live.realtime;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.context.ApplicationEventPublisher;

import org.springframework.data.redis.connection.Message;
import org.springframework.data.redis.connection.MessageListener;

import org.springframework.scheduling.annotation.Scheduled;

import org.springframework.stereotype.Component;

import tools.jackson.databind.json.JsonMapper;

import java.time.Duration;
import java.time.Instant;

import java.util.UUID;

import java.util.concurrent.ConcurrentHashMap;


@Component
public class RedisEventSubscriber
        implements MessageListener {

    private static final Logger log =

            LoggerFactory.getLogger(
                    RedisEventSubscriber.class
            );


    private static final int MAX_EVENT_BYTES =
            64 * 1024;


    private static final int MAX_TRACKED_EVENTS =
            50000;


    private static final Duration EVENT_RETENTION =

            Duration.ofMinutes(5);


    private final JsonMapper jsonMapper;

    private final ApplicationEventPublisher eventPublisher;


    private final ConcurrentHashMap<UUID, Instant>
            processedEvents = new ConcurrentHashMap<>();


    private final Object deduplicationLock = new Object();


    public RedisEventSubscriber(

            JsonMapper jsonMapper,

            ApplicationEventPublisher eventPublisher

    ) {

        this.jsonMapper = jsonMapper;

        this.eventPublisher = eventPublisher;
    }


    // =====================================================
    // RECEIVE REDIS MESSAGE
    // =====================================================

    @Override
    public void onMessage(

            Message message,

            byte[] pattern

    ) {

        RealtimeEvent event = null;


        try {

            byte[] body = message.getBody();


            if (body == null

                    || body.length == 0

                    || body.length > MAX_EVENT_BYTES) {

                log.warn(
                        "Invalid realtime event message size"
                );

                return;
            }


            event = jsonMapper.readValue(

                    body,

                    RealtimeEvent.class
            );


            if (event == null) {

                return;
            }


            if (!registerEvent(event.eventId())) {

                log.debug(

                        "Duplicate realtime event ignored: {}",

                        event.eventId()
                );

                return;
            }


            eventPublisher.publishEvent(

                    new ReceivedRealtimeEvent(event)
            );


            log.debug(

                    "Realtime event received: id={}, type={}",

                    event.eventId(),

                    event.type()
            );


        } catch (Exception exception) {

            log.warn(

                    "Realtime event processing failed: id={}, error={}",

                    event == null

                            ? "UNKNOWN"

                            : event.eventId(),

                    exception.getClass().getSimpleName()
            );
        }
    }


    // =====================================================
    // LOCAL EVENT DEDUPLICATION
    // =====================================================

    private boolean registerEvent(UUID eventId) {

        synchronized (deduplicationLock) {

            Instant now = Instant.now();

            Instant previous = processedEvents.get(eventId);


            if (previous != null

                    && previous.isAfter(

                            now.minus(EVENT_RETENTION)
                    )) {

                return false;
            }


            if (processedEvents.size()

                    >= MAX_TRACKED_EVENTS) {

                removeExpiredEvents();


                if (processedEvents.size()

                        >= MAX_TRACKED_EVENTS) {

                    // Continue delivering events instead
                    // of allowing unbounded memory growth.

                    return true;
                }
            }


            processedEvents.put(

                    eventId,

                    now
            );


            return true;
        }
    }


    // =====================================================
    // PERIODIC MEMORY CLEANUP
    // =====================================================

    @Scheduled(fixedDelay = 60000)
    public void removeExpiredEvents() {

        Instant cutoff = Instant.now()

                .minus(EVENT_RETENTION);


        processedEvents.entrySet().removeIf(

                entry -> !entry.getValue().isAfter(cutoff)
        );
    }


    // =====================================================
    // LOCAL SPRING APPLICATION EVENT
    // =====================================================

    public record ReceivedRealtimeEvent(

            RealtimeEvent event

    ) {
    }
}