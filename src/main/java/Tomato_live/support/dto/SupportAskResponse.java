package Tomato_live.support.dto;

import Tomato_live.order.OrderStatus;
import Tomato_live.order.PaymentStatus;

import Tomato_live.support.DelayReason;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.time.Instant;
import java.util.List;
import java.util.UUID;


public record SupportAskResponse(

        String answer,

        @JsonProperty("order_id")
        UUID orderId,

        OrderStatus status,

        @JsonProperty("payment_status")
        PaymentStatus paymentStatus,

        @JsonProperty("eta_minutes")
        Integer etaMinutes,

        @JsonProperty("delay_reason")
        DelayReason delayReason,

        @JsonProperty("delay_detected")
        boolean delayDetected,

        String evidence,

        @JsonProperty("tools_used")
        List<String> toolsUsed,

        String source,

        @JsonProperty("observed_at")
        Instant observedAt

) {
}