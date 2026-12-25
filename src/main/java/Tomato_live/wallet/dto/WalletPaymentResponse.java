package Tomato_live.wallet.dto;

import Tomato_live.order.OrderStatus;
import Tomato_live.order.PaymentStatus;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;


public record WalletPaymentResponse(

        @JsonProperty("order_id")
        UUID orderId,

        @JsonProperty("order_status")
        OrderStatus orderStatus,

        @JsonProperty("payment_status")
        PaymentStatus paymentStatus,

        BigDecimal amount,

        @JsonProperty("transaction_id")
        UUID transactionId,

        @JsonProperty("balance_after_payment")
        BigDecimal balanceAfterPayment,

        @JsonProperty("paid_at")
        Instant paidAt,

        @JsonProperty("refund_transaction_id")
        UUID refundTransactionId,

        @JsonProperty("refunded_at")
        Instant refundedAt,

        boolean replayed

) {
}