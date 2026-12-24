package Tomato_live.notification;

import Tomato_live.notification.dto.NotificationResponse;

import Tomato_live.order.OrderAuthorizationService;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;

import org.springframework.security.access.prepost.PreAuthorize;

import org.springframework.security.core.annotation.AuthenticationPrincipal;

import org.springframework.security.oauth2.jwt.Jwt;

import org.springframework.web.bind.annotation.*;

import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.UUID;


@RestController
@RequestMapping("/api/notifications")
@PreAuthorize("hasRole('CUSTOMER')")
public class NotificationController {

    private final NotificationService notificationService;

    private final OrderAuthorizationService authorizationService;


    public NotificationController(

            NotificationService notificationService,

            OrderAuthorizationService authorizationService

    ) {

        this.notificationService = notificationService;

        this.authorizationService = authorizationService;
    }


    // =====================================================
    // GET NOTIFICATION HISTORY
    // =====================================================

    @GetMapping
    public NotificationService.NotificationPage
    getNotifications(

            @AuthenticationPrincipal Jwt jwt,

            @RequestParam(defaultValue = "0")
            int page,

            @RequestParam(defaultValue = "20")
            int size,

            @RequestParam(defaultValue = "false")
            boolean unreadOnly

    ) {

        UUID customerId =

                authorizationService.requireCustomer(jwt);


        return notificationService.getNotifications(

                customerId,

                page,

                size,

                unreadOnly
        );
    }


    // =====================================================
    // GET UNREAD COUNT
    // =====================================================

    @GetMapping("/unread-count")
    public NotificationService.UnreadCountResponse
    getUnreadCount(

            @AuthenticationPrincipal Jwt jwt

    ) {

        UUID customerId =

                authorizationService.requireCustomer(jwt);


        return notificationService.getUnreadCount(

                customerId
        );
    }


    // =====================================================
    // GET SINGLE NOTIFICATION
    // =====================================================

    @GetMapping("/{notificationId}")
    public NotificationResponse getNotification(

            @PathVariable UUID notificationId,

            @AuthenticationPrincipal Jwt jwt

    ) {

        UUID customerId =

                authorizationService.requireCustomer(jwt);


        return notificationService.getNotification(

                customerId,

                notificationId
        );
    }


    // =====================================================
    // MARK SINGLE NOTIFICATION AS READ
    // =====================================================

    @PatchMapping("/{notificationId}/read")
    public NotificationResponse markAsRead(

            @PathVariable UUID notificationId,

            @AuthenticationPrincipal Jwt jwt

    ) {

        UUID customerId =

                authorizationService.requireCustomer(jwt);


        return notificationService.markAsRead(

                customerId,

                notificationId
        );
    }


    // =====================================================
    // MARK ALL NOTIFICATIONS AS READ
    // =====================================================

    @PatchMapping("/read-all")
    public NotificationService.MarkAllReadResponse
    markAllAsRead(

            @AuthenticationPrincipal Jwt jwt

    ) {

        UUID customerId =

                authorizationService.requireCustomer(jwt);


        return notificationService.markAllAsRead(

                customerId
        );
    }


    // =====================================================
    // DELETE NOTIFICATION
    // =====================================================

    @DeleteMapping("/{notificationId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteNotification(

            @PathVariable UUID notificationId,

            @AuthenticationPrincipal Jwt jwt

    ) {

        UUID customerId =

                authorizationService.requireCustomer(jwt);


        notificationService.deleteNotification(

                customerId,

                notificationId
        );
    }


    // =====================================================
    // LIVE NOTIFICATION STREAM
    // =====================================================

    @GetMapping(

            value = "/stream",

            produces = MediaType.TEXT_EVENT_STREAM_VALUE
    )
    public SseEmitter subscribe(

            @AuthenticationPrincipal Jwt jwt

    ) {

        UUID customerId =

                authorizationService.requireCustomer(jwt);


        return notificationService.subscribe(

                customerId
        );
    }
}