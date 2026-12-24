package Tomato_live.notification;

import Tomato_live.notification.dto.NotificationResponse;

import org.springframework.http.HttpStatus;

import org.springframework.scheduling.annotation.Scheduled;

import org.springframework.stereotype.Service;

import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import org.springframework.web.server.ResponseStatusException;

import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;

import java.time.Instant;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;


@Service
public class NotificationService {

    private static final long STREAM_TIMEOUT_MILLIS =
            30 * 60 * 1000L;

    private static final int MAX_CONNECTIONS_PER_USER = 5;

    private static final int MAX_LOCAL_CONNECTIONS = 1000;


    private final NotificationRepository repository;


    private final Map<UUID, CopyOnWriteArrayList<SseEmitter>>
            connections = new ConcurrentHashMap<>();


    private final Object connectionLock = new Object();


    public NotificationService(

            NotificationRepository repository

    ) {

        this.repository = repository;
    }


    // =====================================================
    // CREATE NOTIFICATION
    // =====================================================

    @Transactional
    public Optional<NotificationResponse> createNotification(

            UUID recipientId,

            NotificationType type,

            String title,

            String message,

            UUID orderId,

            String eventKey

    ) {

        validateNotification(

                recipientId,

                type,

                title,

                message,

                eventKey
        );


        Optional<NotificationResponse> notification =

                repository.insert(

                        recipientId,

                        type,

                        title,

                        message,

                        orderId,

                        eventKey
                );


        notification.ifPresent(

                value -> publishAfterCommit(

                        recipientId,

                        "notification",

                        value
                )
        );


        return notification;
    }


    // =====================================================
    // NOTIFICATION HISTORY
    // =====================================================

    @Transactional(

            readOnly = true,

            isolation = Isolation.REPEATABLE_READ
    )
    public NotificationPage getNotifications(

            UUID recipientId,

            int page,

            int size,

            boolean unreadOnly

    ) {

        if (page < 0

                || size < 1

                || size > 100

                || page > 10000) {

            throw new ResponseStatusException(

                    HttpStatus.BAD_REQUEST,

                    "Invalid pagination parameters"
            );
        }


        long offset = (long) page * size;


        List<NotificationResponse> notifications =

                repository.findByRecipient(

                        recipientId,

                        size,

                        offset,

                        unreadOnly
                );


        long total = repository.countByRecipient(

                recipientId,

                unreadOnly
        );


        long unreadCount = repository.countByRecipient(

                recipientId,

                true
        );


        long totalPages =

                total / size

                + (total % size == 0 ? 0 : 1);


        return new NotificationPage(

                notifications,

                page,

                size,

                total,

                totalPages,

                unreadCount,

                offset + notifications.size() < total
        );
    }


    // =====================================================
    // GET UNREAD COUNT
    // =====================================================

    @Transactional(readOnly = true)
    public UnreadCountResponse getUnreadCount(

            UUID recipientId

    ) {

        return new UnreadCountResponse(

                repository.countByRecipient(

                        recipientId,

                        true
                )
        );
    }


    // =====================================================
    // GET SINGLE NOTIFICATION
    // =====================================================

    @Transactional(readOnly = true)
    public NotificationResponse getNotification(

            UUID recipientId,

            UUID notificationId

    ) {

        return repository.findById(

                notificationId,

                recipientId

        ).orElseThrow(

                () -> new ResponseStatusException(

                        HttpStatus.NOT_FOUND,

                        "Notification not found"
                )
        );
    }


    // =====================================================
    // MARK SINGLE NOTIFICATION AS READ
    // =====================================================

    @Transactional
    public NotificationResponse markAsRead(

            UUID recipientId,

            UUID notificationId

    ) {

        NotificationResponse notification =

                repository.markAsRead(

                        notificationId,

                        recipientId

                ).orElseThrow(

                        () -> new ResponseStatusException(

                                HttpStatus.NOT_FOUND,

                                "Notification not found"
                        )
                );


        publishAfterCommit(

                recipientId,

                "notification-read",

                notification
        );


        return notification;
    }


    // =====================================================
    // MARK ALL NOTIFICATIONS AS READ
    // =====================================================

    @Transactional
    public MarkAllReadResponse markAllAsRead(

            UUID recipientId

    ) {

        int updated = repository.markAllAsRead(

                recipientId
        );


        MarkAllReadResponse response =

                new MarkAllReadResponse(updated);


        publishAfterCommit(

                recipientId,

                "notifications-read-all",

                response
        );


        return response;
    }


    // =====================================================
    // DELETE NOTIFICATION
    // =====================================================

    @Transactional
    public void deleteNotification(

            UUID recipientId,

            UUID notificationId

    ) {

        boolean deleted = repository.delete(

                notificationId,

                recipientId
        );


        if (!deleted) {

            throw new ResponseStatusException(

                    HttpStatus.NOT_FOUND,

                    "Notification not found"
            );
        }


        publishAfterCommit(

                recipientId,

                "notification-deleted",

                Map.of(

                        "notificationId",

                        notificationId
                )
        );
    }


    // =====================================================
    // CREATE SSE CONNECTION
    // =====================================================

    public SseEmitter subscribe(UUID recipientId) {

        SseEmitter emitter =

                new SseEmitter(STREAM_TIMEOUT_MILLIS);


        emitter.onCompletion(

                () -> removeConnection(

                        recipientId,

                        emitter
                )
        );


        emitter.onTimeout(

                () -> {

                    removeConnection(

                            recipientId,

                            emitter
                    );

                    emitter.complete();
                }
        );


        emitter.onError(

                error -> removeConnection(

                        recipientId,

                        emitter
                )
        );


        synchronized (connectionLock) {

            int totalConnections = connections.values()

                    .stream()

                    .mapToInt(List::size)

                    .sum();


            if (totalConnections >= MAX_LOCAL_CONNECTIONS) {

                throw new ResponseStatusException(

                        HttpStatus.SERVICE_UNAVAILABLE,

                        "Notification stream capacity reached"
                );
            }


            var userConnections = connections.computeIfAbsent(

                    recipientId,

                    id -> new CopyOnWriteArrayList<>()
            );


            if (userConnections.size()

                    >= MAX_CONNECTIONS_PER_USER) {

                throw new ResponseStatusException(

                        HttpStatus.TOO_MANY_REQUESTS,

                        "Too many notification connections"
                );
            }


            userConnections.add(emitter);
        }


        try {

            emitter.send(

                    SseEmitter.event()

                            .name("connected")

                            .data(

                                    Map.of(

                                            "connected", true,

                                            "timestamp",

                                            Instant.now().toString()
                                    )
                            )
            );

        } catch (IOException | IllegalStateException exception) {

            removeConnection(

                    recipientId,

                    emitter
            );

            emitter.completeWithError(exception);
        }


        return emitter;
    }


    // =====================================================
    // PUBLISH ONLY AFTER DATABASE COMMIT
    // =====================================================

    private void publishAfterCommit(

            UUID recipientId,

            String eventName,

            Object payload

    ) {

        if (!TransactionSynchronizationManager

                .isSynchronizationActive()) {

            publish(

                    recipientId,

                    eventName,

                    payload
            );

            return;
        }


        TransactionSynchronizationManager

                .registerSynchronization(

                        new TransactionSynchronization() {

                            @Override
                            public void afterCommit() {

                                publish(

                                        recipientId,

                                        eventName,

                                        payload
                                );
                            }
                        }
                );
    }


    // =====================================================
    // PUBLISH SSE EVENT
    // =====================================================

    private void publish(

            UUID recipientId,

            String eventName,

            Object payload

    ) {

        var emitters = connections.get(recipientId);


        if (emitters == null) {

            return;
        }


        for (SseEmitter emitter : emitters) {

            try {

                emitter.send(

                        SseEmitter.event()

                                .name(eventName)

                                .data(payload)
                );

            } catch (IOException | IllegalStateException exception) {

                removeConnection(

                        recipientId,

                        emitter
                );

                emitter.completeWithError(exception);
            }
        }
    }


    // =====================================================
    // HEARTBEAT
    // =====================================================

    @Scheduled(fixedDelay = 15000)
    public void sendHeartbeat() {

        connections.forEach(

                (recipientId, emitters) -> {

                    for (SseEmitter emitter : emitters) {

                        try {

                            emitter.send(

                                    SseEmitter.event()

                                            .comment("heartbeat")
                            );

                        } catch (

                                IOException

                                | IllegalStateException exception

                        ) {

                            removeConnection(

                                    recipientId,

                                    emitter
                            );

                            emitter.completeWithError(exception);
                        }
                    }
                }
        );
    }


    // =====================================================
    // REMOVE SSE CONNECTION
    // =====================================================

    private void removeConnection(

            UUID recipientId,

            SseEmitter emitter

    ) {

        synchronized (connectionLock) {

            connections.computeIfPresent(

                    recipientId,

                    (id, emitters) -> {

                        emitters.remove(emitter);

                        return emitters.isEmpty()

                                ? null

                                : emitters;
                    }
            );
        }
    }


    // =====================================================
    // VALIDATE NOTIFICATION
    // =====================================================

    private void validateNotification(

            UUID recipientId,

            NotificationType type,

            String title,

            String message,

            String eventKey

    ) {

        if (recipientId == null

                || type == null

                || title == null

                || title.isBlank()

                || title.length() > 150

                || message == null

                || message.isBlank()

                || message.length() > 1000

                || eventKey == null

                || eventKey.isBlank()

                || eventKey.length() > 200) {

            throw new IllegalArgumentException(

                    "Invalid notification data"
            );
        }
    }


    // =====================================================
    // RESPONSE RECORDS
    // =====================================================

    public record NotificationPage(

            List<NotificationResponse> notifications,

            int page,

            int size,

            long totalElements,

            long totalPages,

            long unreadCount,

            boolean hasNext

    ) {
    }


    public record UnreadCountResponse(

            long unreadCount

    ) {
    }


    public record MarkAllReadResponse(

            int updatedNotifications

    ) {
    }
}