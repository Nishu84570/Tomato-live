package Tomato_live.wallet.dto;

import com.fasterxml.jackson.annotation.JsonAlias;

import jakarta.validation.constraints.NotNull;

import java.util.UUID;


public record WalletPaymentRequest(

        @NotNull
        @JsonAlias("order_id")
        UUID orderId

) {
}